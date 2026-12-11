package com.nearchat.core.ble

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nearchat.core.permissions.Permissions
import com.nearchat.data.model.RoomMode
import com.nearchat.net.AdvertCodec
import com.nearchat.net.Frame
import com.nearchat.net.FrameCodec
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import com.nearchat.net.Reassembler
import com.nearchat.net.RoomAdvert
import com.nearchat.session.HostConfig
import com.nearchat.session.HostSession
import com.nearchat.session.SessionEvent

/**
 * Host side: advertises the room and runs a GATT server. All radio callbacks are
 * marshalled onto the main thread so [HostSession] stays single-threaded.
 */
class HostRadio(
    context: Context,
    private val roomId: String,
    private val roomName: String,
    private val mode: RoomMode,
    private val passHash: Int,
    private val selfId: Int,
    private val selfName: String,
    private val selfAvatar: Int,
) {

    interface Listener {
        fun onMembers(members: List<ProtocolCodec.MemberInfo>)
        fun onError(message: String)
        fun onText(from: Int, text: String, msgId: Int) {}
        fun onPrivate(from: Int, text: String, msgId: Int) {}
        fun onPrivateAck(msgId: Int, code: Int) {}
    }

    var listener: Listener? = null

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val session = HostSession(
        HostConfig(
            roomId = roomId,
            roomName = roomName,
            mode = mode,
            passHash = passHash,
            host = ProtocolCodec.MemberInfo(selfId, selfName, selfAvatar, true, true),
        )
    )

    private var server: BluetoothGattServer? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var started = false

    private val links = HashMap<String, ServerLink>()
    private val byPeer = HashMap<Int, ServerLink>()
    private val buffers = HashMap<String, ByteArray>()
    private val reassemblers = HashMap<Int, Reassembler>()
    private var msgSeq = 1

    fun start() {
        if (started) return
        started = true
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            fail("这台设备不支持蓝牙")
            return
        }
        if (!adapter.isEnabled) {
            fail("请先开启蓝牙")
            return
        }
        if (!Permissions.hasBlePermissions(appContext)) {
            fail("缺少蓝牙权限，请回到权限页开启")
            return
        }
        val gattServer = try {
            manager.openGattServer(appContext, serverCallback)
        } catch (error: SecurityException) {
            null
        }
        if (gattServer == null) {
            fail("初始化蓝牙服务失败，请重试")
            return
        }
        val service = BluetoothGattService(
            BleUuids.SERVICE,
            BluetoothGattService.SERVICE_TYPE_PRIMARY,
        )
        val rx = BluetoothGattCharacteristic(
            BleUuids.RX,
            BluetoothGattCharacteristic.PROPERTY_WRITE or
                BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val tx = BluetoothGattCharacteristic(
            BleUuids.TX,
            BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        tx.addDescriptor(
            BluetoothGattDescriptor(
                BleUuids.CCCD,
                BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
            )
        )
        service.addCharacteristic(rx)
        service.addCharacteristic(tx)
        if (!gattServer.addService(service)) {
            fail("初始化蓝牙服务失败，请重试")
            return
        }
        server = gattServer
        txChar = tx
        startAdvertising(adapter)
        listener?.onMembers(session.members())
    }

    fun stop() {
        started = false
        stopAdvertising()
        links.values.toList().forEach { it.close() }
        links.clear()
        byPeer.clear()
        buffers.clear()
        reassemblers.clear()
        runCatching { server?.clearServices() }
        runCatching { server?.close() }
        server = null
        txChar = null
    }

    val memberList: List<ProtocolCodec.MemberInfo> get() = session.members()

    private fun fail(message: String) {
        main.post { listener?.onError(message) }
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post { onDisconnected(device) }
            }
        }

        @Suppress("DEPRECATION")
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (characteristic.uuid == BleUuids.RX) {
                if (responseNeeded) {
                    runCatching {
                        server?.sendResponse(
                            device,
                            requestId,
                            BluetoothGatt.GATT_SUCCESS,
                            offset,
                            value,
                        )
                    }
                }
                if (!preparedWrite) main.post { onBytes(device, value) }
                return
            }
            if (responseNeeded) {
                runCatching {
                    server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                }
            }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray,
        ) {
            if (responseNeeded) {
                runCatching {
                    server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            main.post { links[device.address]?.updateMtu(mtu) }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            main.post { links[device.address]?.onNotificationSent() }
        }
    }

    private fun linkFor(device: BluetoothDevice): ServerLink? {
        links[device.address]?.let { return it }
        val tx = txChar ?: return null
        val srv = server ?: return null
        val link = ServerLink(srv, tx, device)
        links[device.address] = link
        return link
    }

    private fun onBytes(device: BluetoothDevice, bytes: ByteArray) {
        val link = linkFor(device) ?: return
        val address = device.address
        var buffer = (buffers[address] ?: ByteArray(0)) + bytes
        while (true) {
            when (val decoded = FrameCodec.decode(buffer)) {
                is FrameCodec.Decoded.Ok -> {
                    buffer = buffer.copyOfRange(decoded.consumed, buffer.size)
                    handle(link, decoded.frame)
                }
                FrameCodec.Decoded.NeedMore -> break
                is FrameCodec.Decoded.Bad -> {
                    buffer = ByteArray(0)
                    break
                }
            }
        }
        buffers[address] = buffer
    }

    private fun handle(link: ServerLink, frame: Frame) {
        // Reassemble first: HELLO is larger than one 20-byte chunk on default MTU,
        // so the peer is still unknown when its first fragment arrives.
        val logical = if (frame.total > 1) {
            val key = if (link.peerId != 0) link.peerId else frame.src
            val payload = reassemblers.getOrPut(key) { Reassembler() }.add(frame) ?: return
            Frame(frame.type, frame.src, frame.dst, frame.msgId, 0, 1, payload)
        } else {
            frame
        }

        if (link.peerId == 0) {
            if (logical.type != MsgType.HELLO) return
            val hello = runCatching { ProtocolCodec.Hello.decode(logical.payload) }.getOrNull()
                ?: return
            link.peerId = hello.deviceId
            byPeer[hello.deviceId] = link
            reassemblers.putIfAbsent(hello.deviceId, Reassembler())
        }
        val peer = link.peerId

        val out = session.onFrame(peer, logical)
        out.forEach { route(it) }
        session.drainEvents().forEach { event ->
            when (event) {
                is SessionEvent.Joined -> {
                    restartAdvertising()
                    listener?.onMembers(session.members())
                }
                is SessionEvent.Left -> {
                    restartAdvertising()
                    listener?.onMembers(session.members())
                }
                is SessionEvent.Rejected -> {
                    val rejected = byPeer[event.peer] ?: link
                    main.postDelayed({
                        rejected.close()
                        links.remove(rejected.address)
                        byPeer.remove(event.peer)
                    }, 300)
                }
                is SessionEvent.Text -> {
                    listener?.onText(event.from, String(event.payload, Charsets.UTF_8), event.msgId)
                }
                is SessionEvent.Private -> {
                    listener?.onPrivate(
                        event.from,
                        String(event.payload, Charsets.UTF_8),
                        event.msgId,
                    )
                }
                is SessionEvent.PrivateAck -> {
                    listener?.onPrivateAck(event.msgId, event.code)
                }
            }
        }
    }

    private fun route(frame: Frame) {
        if (frame.dst == selfId) return
        byPeer[frame.dst]?.send(frame)
    }

    private fun onDisconnected(device: BluetoothDevice) {
        val link = links.remove(device.address) ?: return
        buffers.remove(device.address)
        val peer = link.peerId
        if (peer == 0) return
        byPeer.remove(peer)
        reassemblers.remove(peer)
        session.onDisconnected(peer)
        // Push the updated roster to whoever is left.
        val payload = ProtocolCodec.MemberList.encode(session.members())
        byPeer.forEach { (id, target) ->
            target.send(Frame(MsgType.MEMBER_LIST, selfId, id, msgSeq++, 0, 1, payload))
        }
        restartAdvertising()
        listener?.onMembers(session.members())
    }

    private fun startAdvertising(adapter: BluetoothAdapter) {
        val leAdvertiser = adapter.bluetoothLeAdvertiser
        if (leAdvertiser == null) {
            fail("这台设备不支持创建房间，请改用加入")
            return
        }
        advertiser = leAdvertiser
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val name = roomName.take(4)
        val payload = AdvertCodec.encode(
            RoomAdvert(
                roomId = roomId.hashCode(),
                name = name,
                relay = mode == RoomMode.RELAY,
                hasPasscode = passHash != 0,
                memberCount = session.memberCount,
                version = 1,
            )
        )
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(BleUuids.COMPANY_ID, payload)
            .build()
        val callback = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                if (errorCode == AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED) return
                fail(advertiseError(errorCode))
            }
        }
        advertiseCallback = callback
        try {
            leAdvertiser.startAdvertising(settings, data, callback)
        } catch (error: SecurityException) {
            fail("缺少广播权限，请回到权限页开启")
        } catch (error: Exception) {
            fail("广播失败：${error.message ?: "未知错误"}")
        }
    }

    private fun advertiseError(code: Int): String = when (code) {
        AdvertiseCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "广播数据过长，部分机型不支持，请改用加入"
        AdvertiseCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "已有其他应用正在使用蓝牙广播，请稍后再试"
        AdvertiseCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "蓝牙广播已在运行，请重试"
        AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "蓝牙广播失败，请关闭蓝牙再打开后重试"
        AdvertiseCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "这台设备不支持创建房间，请改用加入"
        else -> "广播失败（错误码 $code），请关闭蓝牙再试"
    }

    private fun stopAdvertising() {
        val adv = advertiser
        val callback = advertiseCallback
        if (adv != null && callback != null) {
            runCatching { adv.stopAdvertising(callback) }
        }
        advertiser = null
        advertiseCallback = null
    }

    private fun restartAdvertising() {
        stopAdvertising()
        val adapter = (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter ?: return
        startAdvertising(adapter)
    }

    fun broadcastRosterNow() {
        val payload = ProtocolCodec.MemberList.encode(session.members())
        byPeer.forEach { (id, target) ->
            target.send(Frame(MsgType.MEMBER_LIST, selfId, id, msgSeq++, 0, 1, payload))
        }
        listener?.onMembers(session.members())
    }

    /** Sends one private frame to [dstId]; returns its message id. */
    fun sendPrivate(text: String, dstId: Int, msgId: Int): Int {
        val payload = text.toByteArray(Charsets.UTF_8)
        byPeer[dstId]?.send(Frame(MsgType.PRIVATE, selfId, dstId, msgId, 0, 1, payload))
        return msgId
    }

    fun resendPrivate(msgId: Int, dstId: Int, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        byPeer[dstId]?.send(Frame(MsgType.PRIVATE, selfId, dstId, msgId, 0, 1, payload))
    }

    val connectedCount: Int get() = byPeer.size

    /** Tells every member that the room is over, then closes the server. */
    fun dissolve() {
        val frame = Frame(MsgType.ROOM_CLOSE, selfId, 0, msgSeq++, 0, 1, ByteArray(0))
        byPeer.values.toList().forEach { it.send(frame) }
        main.postDelayed({ stop() }, 300)
    }

    /** Sends one group text frame to every connected member. */
    fun sendGroupText(text: String, msgId: Int): Boolean {
        val payload = text.toByteArray(Charsets.UTF_8)
        if (payload.size > 255 * BleUuids.MAX_CHUNK) return false
        val frame = Frame(MsgType.TEXT, selfId, 0, msgId, 0, 1, payload)
        byPeer.values.toList().forEach { it.send(frame) }
        return true
    }
}
