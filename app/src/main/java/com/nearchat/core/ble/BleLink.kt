package com.nearchat.core.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattServer
import com.nearchat.net.Frame
import com.nearchat.net.Frames
import java.util.UUID

object BleUuids {
    val SERVICE: UUID = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
    val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
    val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val COMPANY_ID = 0x4E43
    const val DEFAULT_MTU = 23
    const val PREFERRED_MTU = 247
    const val MAX_CHUNK = 180
    const val MAX_FRAGMENTS = 255
}

interface BleLink {
    var peerId: Int

    /** Encodes and sends one logical frame, fragmenting when needed. */
    fun send(frame: Frame)

    fun close()

    var onBytes: ((ByteArray) -> Unit)?
    var onClosed: (() -> Unit)?
}

/** Host side: notifications to one connected device. */
class ServerLink(
    private val server: BluetoothGattServer,
    private val tx: BluetoothGattCharacteristic,
    private val device: BluetoothDevice,
) : BleLink {

    override var peerId: Int = 0
    private var mtu: Int = BleUuids.DEFAULT_MTU

    override var onBytes: ((ByteArray) -> Unit)? = null
    override var onClosed: (() -> Unit)? = null

    fun updateMtu(value: Int) {
        if (value > 0) mtu = value
    }

    override fun send(frame: Frame) {
        val chunk = (mtu - 3).coerceIn(20, BleUuids.MAX_CHUNK)
        Frames.split(frame, chunk).forEach { bytes ->
            if (android.os.Build.VERSION.SDK_INT >= 33) {
                server.notifyCharacteristicChanged(device, tx, false, bytes)
            } else {
                tx.value = bytes
                server.notifyCharacteristicChanged(device, tx, false)
            }
        }
    }

    override fun close() {
        runCatching { server.cancelConnection(device) }
        onClosed?.invoke()
    }

    val address: String get() = device.address
}

/** Guest side: writes to the host's RX characteristic, one write at a time. */
class ClientLink(
    private val gatt: BluetoothGatt,
    private val rx: BluetoothGattCharacteristic,
) : BleLink {

    override var peerId: Int = 0
    var mtu: Int = BleUuids.DEFAULT_MTU
        private set

    override var onBytes: ((ByteArray) -> Unit)? = null
    override var onClosed: (() -> Unit)? = null

    private val queue = ArrayDeque<ByteArray>()
    private var writing = false

    fun updateMtu(value: Int) {
        if (value > 0) mtu = value
    }

    override fun send(frame: Frame) {
        val chunk = (mtu - 3).coerceIn(20, BleUuids.MAX_CHUNK)
        synchronized(queue) { queue.addAll(Frames.split(frame, chunk)) }
        drain()
    }

    private fun drain() {
        if (writing) return
        val next = synchronized(queue) { queue.removeFirstOrNull() } ?: return
        writing = true
        val ok: Boolean = if (android.os.Build.VERSION.SDK_INT >= 33) {
            gatt.writeCharacteristic(
                rx,
                next,
                BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
            ) == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            rx.value = next
            rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            gatt.writeCharacteristic(rx)
        }
        if (!ok) {
            writing = false
        }
    }

    /** Called from the GATT callback once a write completes. */
    fun onWriteFinished() {
        writing = false
        drain()
    }

    override fun close() {
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
        onClosed?.invoke()
    }
}
