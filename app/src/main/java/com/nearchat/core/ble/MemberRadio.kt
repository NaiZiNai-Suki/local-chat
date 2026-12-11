package com.nearchat.core.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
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
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nearchat.net.AdvertCodec
import com.nearchat.net.Frame
import com.nearchat.net.FrameCodec
import com.nearchat.net.MsgType
import com.nearchat.net.ProtocolCodec
import com.nearchat.net.Reassembler
import com.nearchat.session.MeshSession

/**
 * Guest side of a direct (mesh) room: every member advertises a short presence record,
 * dials the peers it discovers and relays frames between its links. No host is required
 * for routing, so the room survives the host leaving.
 */
class MemberRadio(
    context: Context,
    private val selfId: Int,
    private val selfName: String,
    private val selfAvatar: Int,
    private val roomKey: Int,
    private val passHash: Int,
    private val capacity: Int = 6,
) {

    interface Listener {
        fun onMembers(members: List<ProtocolCodec.MemberInfo>)
        fun onText(from: Int, text: String, msgId: Int)
        fun onPrivate(from: Int, text: String, msgId: Int)
        fun onPrivateAck(msgId: Int, code: Int)
        fun onError(message: String)
        fun onLinksChanged(count: Int)
    }

    var listener: Listener? = null

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val session = MeshSession(
        self = ProtocolCodec.MemberInfo(selfId, selfName, selfAvatar, false, true),
        roomId = roomKey,
        passHash = passHash,
        capacity = capacity,
    )

    private var server: BluetoothGattServer? = null
    private var txChar: BluetoothGattCharacteristic? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertiseCallback: AdvertiseCallback? = null
    private var scanner: BluetoothLeScanner? = null
    private var scanning = false
    private var started = false

    private val links = HashMap<String, BleLink>()
    private val byPeer = HashMap<Int, BleLink>()
    private val buffers = HashMap<String, ByteArray>()
    private val reassemblers = HashMap<Int, Reassembler>()
    private val clients = HashMap<String, BluetoothGatt>()
    private val connecting = HashSet<String>()
    private var msgSeq = 1_000

    private val selfHandle = selfId and 0xFFFF

    fun start() {
        if (started) return
        started = true
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            fail("蓝牙未开启，已退回经房主中转")
            return
        }
        startServer(manager)
        startAdvertising(adapter)
        startScanning(adapter)
        listener?.onMembers(session.members())
    }

    fun stop() {
        started = false
        stopAdvertising()
        stopScanning()
        clients.values.toList().forEach { runCatching { it.disconnect() }; runCatching { it.close() } }
        clients.clear()
        connecting.clear()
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

    fun members(): List<ProtocolCodec.MemberInfo> = session.members()

    val connectedCount: Int get() = links.size

    fun sendGroupText(text: String, msgId: Int): Boolean {
        val payload = text.toByteArray(Charsets.UTF_8)
        if (payload.size > 255 * BleUuids.MAX_CHUNK) return false
        if (links.isEmpty()) return false
        val frame = Frame(MsgType.TEXT, selfId, 0, msgId, 0, 1, payload)
        links.values.toList().forEach { it.send(frame) }
        return true
    }

    fun sendPrivate(text: String, dstId: Int, msgId: Int): Int {
        links.values.toList().forEach {
            it.send(Frame(MsgType.PRIVATE, selfId, dstId, msgId, 0, 1, text.toByteArray(Charsets.UTF_8)))
        }
        return msgId
    }

    fun resendPrivate(msgId: Int, dstId: Int, text: String) {
        links.values.toList().forEach {
            it.send(Frame(MsgType.PRIVATE, selfId, dstId, msgId, 0, 1, text.toByteArray(Charsets.UTF_8)))
        }
    }

    private fun fail(message: String) {
        main.post { listener?.onError(message) }
    }

    // ---- server side ----

    private fun startServer(manager: BluetoothManager) {
        val gattServer = runCatching { manager.openGattServer(appContext, serverCallback) }.getOrNull()
            ?: return
        val service = BluetoothGattService(BleUuids.SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY)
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
        if (!runCatching { gattServer.addService(service) }.getOrDefault(false)) {
            runCatching { gattServer.close() }
            return
        }
        server = gattServer
        txChar = tx
    }

    private val serverCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post { lostLink(device.address) }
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
            if (responseNeeded) {
                runCatching {
                    server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, value)
                }
            }
            if (characteristic.uuid == BleUuids.RX && !preparedWrite) {
                main.post { onBytes(device.address, value) }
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
            main.post { (links[device.address] as? ServerLink)?.updateMtu(mtu) }
        }
    }

    private fun serverLink(device: BluetoothDevice): ServerLink? {
        links[device.address]?.let { return it as? ServerLink }
        val tx = txChar ?: return null
        val srv = server ?: return null
        val link = ServerLink(srv, tx, device)
        links[device.address] = link
        return link
    }

    // ---- client side ----

    private fun startScanning(adapter: android.bluetooth.BluetoothAdapter) {
        val leScanner = adapter.bluetoothLeScanner ?: return
        scanner = leScanner
        scanning = true
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_POWER)
            .build()
        runCatching { leScanner.startScan(null, settings, scanCallback) }
    }

    private fun stopScanning() {
        val s = scanner
        if (scanning && s != null) runCatching { s.stopScan(scanCallback) }
        scanning = false
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            main.post { onScan(result) }
        }

        override fun onScanFailed(errorCode: Int) {
            main.post { fail("附近搜索失败（$errorCode）") }
        }
    }

    private fun onScan(result: ScanResult) {
        if (!started) return
        val data = result.scanRecord?.getManufacturerSpecificData(BleUuids.COMPANY_ID) ?: return
        val advert = AdvertCodec.decodeMember(data) ?: return
        if (advert.roomId != roomKey) return
        if (advert.handle == selfHandle) return
        val address = result.device.address
        if (address in links || address in clients || address in connecting) return
        if (links.size + connecting.size >= capacity - 1) return
        // Deterministic tie-break: only the smaller handle dials, so two peers never dial each other.
        if (selfHandle > advert.handle) return
        connecting.add(address)
        val gatt = runCatching {
            result.device.connectGatt(appContext, false, clientCallback, BluetoothDevice.TRANSPORT_LE)
        }.getOrNull()
        if (gatt == null) {
            connecting.remove(address)
            return
        }
        clients[address] = gatt
    }

    private val clientCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                runCatching { gatt.requestMtu(BleUuids.PREFERRED_MTU) }
                runCatching { gatt.discoverServices() }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post { lostLink(gatt.device.address) }
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            val tx = runCatching { gatt.getService(BleUuids.SERVICE)?.getCharacteristic(BleUuids.TX) }
                .getOrNull()
            val rx = runCatching { gatt.getService(BleUuids.SERVICE)?.getCharacteristic(BleUuids.RX) }
                .getOrNull()
            if (tx == null || rx == null) {
                runCatching { gatt.disconnect() }
                return
            }
            gatt.setCharacteristicNotification(tx, true)
            val cccd = tx.getDescriptor(BleUuids.CCCD)
            if (cccd != null) {
                @Suppress("DEPRECATION")
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                runCatching { gatt.writeDescriptor(cccd) }
            }
            main.post {
                val link = ClientLink(gatt, rx)
                links[gatt.device.address] = link
                connecting.remove(gatt.device.address)
                link.send(session.helloFrame())
                listener?.onLinksChanged(links.size)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            main.post { (links[gatt.device.address] as? ClientLink)?.updateMtu(mtu) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            val value = characteristic.value ?: return
            main.post { onBytes(gatt.device.address, value) }
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray,
        ) {
            main.post { onBytes(gatt.device.address, value) }
        }
    }

    // ---- framing ----

    private fun onBytes(address: String, bytes: ByteArray) {
        if (!started) return
        val link = links[address]
            ?: (addressToDevice(address)?.let { device -> serverLink(device) })
            ?: return
        var buffer = (buffers[address] ?: ByteArray(0)) + bytes
        while (true) {
            when (val decoded = FrameCodec.decode(buffer)) {
                is FrameCodec.Decoded.Ok -> {
                    buffer = buffer.copyOfRange(decoded.consumed, buffer.size)
                    handle(link, address, decoded.frame)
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

    private fun addressToDevice(address: String): BluetoothDevice? = runCatching {
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager)
            .adapter.getRemoteDevice(address)
    }.getOrNull()

    private fun handle(link: BleLink, address: String, frame: Frame) {
        if (link.peerId == 0) {
            if (frame.type != MsgType.HELLO) return
            val hello = runCatching { ProtocolCodec.Hello.decode(frame.payload) }.getOrNull()
                ?: return
            link.peerId = hello.deviceId
            byPeer[hello.deviceId] = link
            reassemblers.putIfAbsent(hello.deviceId, Reassembler())
        }
        val peer = link.peerId
        val logical = if (frame.total > 1) {
            val payload = reassemblers.getOrPut(peer) { Reassembler() }.add(frame) ?: return
            Frame(frame.type, frame.src, frame.dst, frame.msgId, 0, 1, payload)
        } else {
            frame
        }
        val out = session.onFrame(peer, logical)
        out.forEach { sendExcept(it, peer) }
        session.drainEvents().forEach { event ->
            when (event) {
                is MeshSession.Event.Roster -> listener?.onMembers(event.members)
                is MeshSession.Event.Text ->
                    listener?.onText(event.from, event.text, event.msgId)
                is MeshSession.Event.Private ->
                    listener?.onPrivate(event.from, event.text, event.msgId)
                is MeshSession.Event.Ack -> listener?.onPrivateAck(event.msgId, event.code)
                MeshSession.Event.Closed -> stop()
            }
        }
    }

    private fun sendExcept(frame: Frame, except: Int) {
        byPeer.forEach { (peer, link) ->
            if (peer != except) link.send(frame)
        }
    }

    private fun lostLink(address: String) {
        val link = links.remove(address) ?: return
        buffers.remove(address)
        clients.remove(address)?.let { runCatching { it.close() } }
        connecting.remove(address)
        val peer = link.peerId
        if (peer != 0) {
            byPeer.remove(peer)
            reassemblers.remove(peer)
            session.onPeerDown(peer)
        }
        listener?.onLinksChanged(links.size)
    }

    private fun startAdvertising(adapter: android.bluetooth.BluetoothAdapter) {
        val leAdvertiser = adapter.bluetoothLeAdvertiser ?: return
        advertiser = leAdvertiser
        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_POWER)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .addManufacturerData(
                BleUuids.COMPANY_ID,
                AdvertCodec.encodeMember(
                    AdvertCodec.MemberAdvert(
                        roomId = roomKey,
                        handle = selfHandle,
                        host = false,
                        memberCount = session.members().size,
                    )
                ),
            )
            .build()
        val callback = object : AdvertiseCallback() {
            override fun onStartFailure(errorCode: Int) {
                fail("直连广播失败（$errorCode），已退回经房主中转")
            }
        }
        advertiseCallback = callback
        runCatching { leAdvertiser.startAdvertising(settings, data, callback) }
    }

    private fun stopAdvertising() {
        val adv = advertiser
        val cb = advertiseCallback
        if (adv != null && cb != null) runCatching { adv.stopAdvertising(cb) }
        advertiser = null
        advertiseCallback = null
    }
}
