package com.nearchat.core.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.nearchat.core.permissions.Permissions
import com.nearchat.net.AckCode
import com.nearchat.net.Frame
import com.nearchat.net.FrameCodec
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import com.nearchat.net.Reassembler
import com.nearchat.session.GuestSession

/**
 * Guest side: connects to the host GATT server, performs the HELLO handshake and
 * keeps a single write queue. Callbacks are marshalled onto the main thread.
 */
class JoinRadio(
    context: Context,
    private val device: BluetoothDevice,
    private val hello: ProtocolCodec.Hello,
) {

    interface Listener {
        fun onAccepted(ack: ProtocolCodec.HelloAck, members: List<ProtocolCodec.MemberInfo>)
        fun onRejected(code: Int)
        fun onMembers(members: List<ProtocolCodec.MemberInfo>)
        fun onError(message: String)
        fun onClosed()
        fun onStage(stage: String) {}
        fun onRoomClosed() {}
        fun onText(from: Int, text: String, msgId: Int) {}
        fun onPrivate(from: Int, text: String, msgId: Int) {}
        fun onPrivateAck(msgId: Int, code: Int) {}
        /** The link is up and HELLO was sent; let the user in without waiting for the host. */
        fun onProvisional() {}
    }

    var listener: Listener? = null

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val guest = GuestSession(hello)
    private val reassembler = Reassembler()

    private var gatt: BluetoothGatt? = null
    private var link: ClientLink? = null
    private var buffer = ByteArray(0)
    private var notified = false
    private var closed = false
    private var roomEndedNotice = false
    private var helloAttempts = 0
    private var subscribed = false
    private var cccdTries = 0
    private var cccd: BluetoothGattDescriptor? = null
    private var provisionalSent = false

    private val provisional = Runnable {
        if (!notified && !closed) {
            provisionalSent = true
            listener?.onProvisional()
        }
    }

    private val timeout = object : Runnable {
        override fun run() {
            if (notified || closed) return
            if (provisionalSent) {
                listener?.onStage("已进入房间，正在同步名册…")
                main.postDelayed(this, 15_000)
            } else {
                listener?.onError("连接超时，请确认对方房间仍在，并靠近后重试")
                close()
            }
        }
    }

    fun connect() {
        if (!Permissions.hasConnect(appContext)) {
            listener?.onError("缺少蓝牙权限，请回到权限页开启")
            return
        }
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            listener?.onError("请先开启蓝牙")
            return
        }
        main.postDelayed(timeout, 20_000)
        listener?.onStage("正在连接…")
        val connection = runCatching {
            device.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (connection == null) {
            listener?.onError("连接失败，请重试")
            close()
            return
        }
        gatt = connection
    }

    fun close() {
        if (closed) return
        closed = true
        main.removeCallbacks(timeout)
        link?.onClosed = null
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        link = null
        listener?.onClosed()
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            main.post {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    listener?.onStage("已连接，正在发现服务…")
                    discoverServices(gatt)
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    if (!notified && !closed) {
                        closed = true
                        main.removeCallbacks(timeout)
                        listener?.onError("连接断开，请靠近对方后重试")
                        runCatching { gatt.close() }
                    } else if (!closed) {
                        closed = true
                        main.removeCallbacks(timeout)
                        listener?.onClosed()
                        runCatching { gatt.close() }
                    }
                }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            main.post {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    listener?.onError("连接失败，请重试")
                    close()
                    return@post
                }
                val service = gatt.getService(BleUuids.SERVICE)
                val rx = service?.getCharacteristic(BleUuids.RX)
                val tx = service?.getCharacteristic(BleUuids.TX)
                if (rx == null || tx == null) {
                    listener?.onError("对方不是 Local Chat 房间")
                    close()
                    return@post
                }
                runCatching { gatt.setCharacteristicNotification(tx, true) }
                cccd = tx.getDescriptor(BleUuids.CCCD)
                writeCccd()
                val clientLink = ClientLink(gatt, rx)
                clientLink.peerId = hello.deviceId
                link = clientLink
                listener?.onStage("已发现服务，正在握手…")
                // Do not race the descriptor write: send HELLO on its callback,
                // and keep a timed fallback plus periodic retries.
                main.postDelayed({
                    if (!subscribed) writeCccd()
                    sendHello()
                }, 1_200)
            }
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int,
        ) {
            main.post {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    subscribed = true
                    sendHello()
                } else if (cccdTries < 6) {
                    cccdTries++
                    main.postDelayed({ writeCccd() }, 400)
                }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val value = characteristic.value ?: return
            main.post { onBytes(value) }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            main.post { onBytes(value) }
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int,
        ) {
            main.post { link?.onWriteFinished() }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            main.post { link?.updateMtu(mtu) }
        }
    }

    private var discoveryTries = 0

    private fun discoverServices(gatt: BluetoothGatt) {
        val ok = runCatching { gatt.discoverServices() }.getOrDefault(false)
        if (!ok && discoveryTries < 3) {
            discoveryTries++
            main.postDelayed({ discoverServices(gatt) }, 400)
        }
    }

    /** Enables notifications (CCCD) and retries when the stack reports GATT busy. */
    private fun writeCccd() {
        if (closed || subscribed) return
        val g = gatt ?: return
        val descriptor = cccd ?: return
        val ok = if (android.os.Build.VERSION.SDK_INT >= 33) {
            runCatching {
                g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            }.getOrDefault(-1) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            runCatching { g.writeDescriptor(descriptor) }.getOrDefault(false)
        }
        if (!ok && cccdTries < 6) {
            cccdTries++
            main.postDelayed({ writeCccd() }, 400)
        }
    }

    /** Sends HELLO and retries until accepted; the host treats a duplicate HELLO as a rejoin. */
    private fun sendHello() {
        if (closed || notified) return
        val active = link ?: return
        if (helloAttempts == 0) {
            listener?.onStage("已连接，正在同步房间…")
            main.postDelayed(provisional, 3_000)
        }
        active.send(guest.helloFrame())
        helloAttempts++
        if (helloAttempts in 1..7) {
            main.postDelayed({ sendHello() }, 2_000)
        }
    }

    private fun onBytes(bytes: ByteArray) {
        var pending = buffer + bytes
        while (true) {
            when (val decoded = FrameCodec.decode(pending)) {
                is FrameCodec.Decoded.Ok -> {
                    pending = pending.copyOfRange(decoded.consumed, pending.size)
                    handle(decoded.frame)
                }
                FrameCodec.Decoded.NeedMore -> break
                is FrameCodec.Decoded.Bad -> {
                    pending = ByteArray(0)
                    break
                }
            }
        }
        buffer = pending
    }

    private fun handle(frame: com.nearchat.net.Frame) {
        val logical = if (frame.total > 1) {
            val payload = reassembler.add(frame) ?: return
            com.nearchat.net.Frame(frame.type, frame.src, frame.dst, frame.msgId, 0, 1, payload)
        } else {
            frame
        }
        val out = guest.onFrame(logical)
        out.forEach { link?.send(it) }
        guest.drainIncoming().forEach { incoming ->
            val text = String(incoming.payload, Charsets.UTF_8)
            if (incoming.type == MsgType.PRIVATE) {
                listener?.onPrivate(incoming.src, text, incoming.msgId)
            } else {
                listener?.onText(incoming.src, text, incoming.msgId)
            }
        }
        guest.drainAcks().forEach { (msgId, code) -> listener?.onPrivateAck(msgId, code) }

        val ack = guest.ack
        if (ack != null) {
            if (ack.code == AckCode.OK) {
                if (!notified) {
                    notified = true
                    main.removeCallbacks(timeout)
                    listener?.onAccepted(ack, guest.members)
                    main.postDelayed({
                        runCatching { gatt?.requestMtu(BleUuids.PREFERRED_MTU) }
                    }, 300)
                } else {
                    listener?.onMembers(guest.members)
                }
            } else {
                if (!notified) {
                    notified = true
                    main.removeCallbacks(timeout)
                    listener?.onRejected(ack.code)
                    main.postDelayed({ close() }, 400)
                }
            }
        } else if (guest.members.isNotEmpty()) {
            listener?.onMembers(guest.members)
        }
        if (guest.roomClosed && !roomEndedNotice) {
            roomEndedNotice = true
            listener?.onRoomClosed()
        }
        if (guest.closed && !closed) {
            main.postDelayed({ close() }, 200)
        }
    }

    fun send(frame: com.nearchat.net.Frame) {
        link?.send(frame)
    }

    fun resendPrivate(msgId: Int, dstId: Int, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        link?.send(com.nearchat.net.Frame(MsgType.PRIVATE, hello.deviceId, dstId, msgId, 0, 1, payload))
    }

    val connected: Boolean get() = link != null

    private var textSeq = 1_000

    /** Sends one group text frame to the host, which relays it to the room. */
    fun sendGroupText(text: String, msgId: Int): Boolean {
        val payload = text.toByteArray(Charsets.UTF_8)
        if (payload.size > 255 * BleUuids.MAX_CHUNK) return false
        val active = link ?: return false
        active.send(com.nearchat.net.Frame(MsgType.TEXT, hello.deviceId, 0, msgId, 0, 1, payload))
        return true
    }

    fun sendPrivate(text: String, dstId: Int, msgId: Int): Int {
        link?.send(Frame(MsgType.PRIVATE, hello.deviceId, dstId, msgId, 0, 1, text.toByteArray(Charsets.UTF_8)))
        return msgId
    }
}
