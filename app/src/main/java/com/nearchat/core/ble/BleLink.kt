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

    private val queue = ArrayDeque<ByteArray>()
    private var sending = false
    private var retries = 0
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override var onBytes: ((ByteArray) -> Unit)? = null
    override var onClosed: (() -> Unit)? = null

    fun updateMtu(value: Int) {
        if (value > 0) mtu = value
    }

    override fun send(frame: Frame) {
        val writeSize = (mtu - 3).coerceIn(20, BleUuids.MAX_CHUNK)
        Frames.encodeSegments(frame).forEach { encoded ->
            encoded.toList().chunked(writeSize).forEach { queue.add(it.toByteArray()) }
        }
        pump()
    }

    /** Notifications must be serialized: Android drops them when the stack is still busy. */
    private fun pump() {
        if (sending) return
        val bytes = queue.removeFirstOrNull() ?: return
        val ok: Boolean
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val code = server.notifyCharacteristicChanged(device, tx, false, bytes)
            ok = code == android.bluetooth.BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION")
            tx.value = bytes
            @Suppress("DEPRECATION")
            ok = server.notifyCharacteristicChanged(device, tx, false)
        }
        if (!ok) {
            // Stack busy: put the chunk back and retry shortly.
            if (retries < 20) {
                retries++
                queue.addFirst(bytes)
                handler.postDelayed({ pump() }, 40)
            } else {
                retries = 0
            }
            return
        }
        retries = 0
        sending = true
        // If onNotificationSent never arrives, keep the stream moving anyway.
        handler.postDelayed({
            if (sending) {
                sending = false
                pump()
            }
        }, 600)
    }

    fun onNotificationSent() {
        sending = false
        retries = 0
        pump()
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

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val queue = ArrayDeque<ByteArray>()
    private var writing = false
    private var pending: ByteArray? = null
    private var failures = 0

    fun updateMtu(value: Int) {
        if (value > 0) mtu = value
    }

    override fun send(frame: Frame) {
        val writeSize = (mtu - 3).coerceIn(20, BleUuids.MAX_CHUNK)
        synchronized(queue) {
            Frames.encodeSegments(frame).forEach { encoded ->
                encoded.toList().chunked(writeSize).forEach { queue.add(it.toByteArray()) }
            }
        }
        drain()
    }

    private fun write(bytes: ByteArray): Boolean = if (android.os.Build.VERSION.SDK_INT >= 33) {
        gatt.writeCharacteristic(
            rx,
            bytes,
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT,
        ) == android.bluetooth.BluetoothStatusCodes.SUCCESS
    } else {
        @Suppress("DEPRECATION")
        rx.value = bytes
        rx.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        @Suppress("DEPRECATION")
        gatt.writeCharacteristic(rx)
    }

    private fun drain() {
        if (writing) return
        val next = pending ?: synchronized(queue) { queue.removeFirstOrNull() } ?: return
        pending = next
        writing = true
        val ok = runCatching { write(next) }.getOrDefault(false)
        if (!ok) {
            // The stack is busy (MTU exchange, descriptor write, previous write):
            // keep the frame and retry instead of dropping it.
            writing = false
            failures++
            if (failures > 40) {
                pending = null
                failures = 0
                drain()
                return
            }
            handler.postDelayed({ drain() }, 120)
            return
        }
        failures = 0
        handler.postDelayed({
            // Some stacks never deliver the completion callback; unblock the queue.
            if (writing && pending === next) {
                writing = false
                pending = null
                drain()
            }
        }, 1_500)
    }

    /** Called from the GATT callback once a write completes. */
    fun onWriteFinished() {
        writing = false
        pending = null
        drain()
    }

    override fun close() {
        runCatching { gatt.disconnect() }
        runCatching { gatt.close() }
        onClosed?.invoke()
    }
}
