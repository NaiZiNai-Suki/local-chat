package com.nearchat.net

import kotlin.math.min

/** Splits a logical frame into BLE-sized fragments, respecting UTF-8 bytes. */
object Frames {

    fun split(frame: Frame, chunkSize: Int): List<ByteArray> {
        require(chunkSize > 0) { "chunkSize must be positive" }
        if (frame.payload.size <= chunkSize) {
            return listOf(FrameCodec.encode(frame))
        }
        val total = (frame.payload.size + chunkSize - 1) / chunkSize
        require(total <= 255) { "too many fragments: $total" }
        return (0 until total).map { index ->
            val from = index * chunkSize
            val to = min(from + chunkSize, frame.payload.size)
            FrameCodec.encode(
                Frame(
                    type = frame.type,
                    src = frame.src,
                    dst = frame.dst,
                    msgId = frame.msgId,
                    seq = index,
                    total = total,
                    payload = frame.payload.copyOfRange(from, to),
                )
            )
        }
    }

    /** Rebuilds a single-frame view of a reassembled payload. */
    fun single(type: Int, src: Int, dst: Int, msgId: Int, payload: ByteArray): Frame =
        Frame(type, src, dst, msgId, 0, 1, payload)

    /**
     * Encodes a logical frame into one or more complete frame segments (payload split at
     * [maxPayload]) ready to be streamed over BLE. Callers slice these bytes to the link MTU,
     * so no extra per-write header is paid on the wire.
     */
    fun encodeSegments(frame: Frame, maxPayload: Int = FrameCodec.MAX_PAYLOAD): List<ByteArray> {
        val size = maxPayload.coerceAtLeast(1)
        if (frame.payload.size <= size) return listOf(FrameCodec.encode(frame))
        val total = (frame.payload.size + size - 1) / size
        require(total <= 255) { "too many fragments: $total" }
        return (0 until total).map { index ->
            val from = index * size
            val to = minOf(from + size, frame.payload.size)
            FrameCodec.encode(
                Frame(
                    type = frame.type,
                    src = frame.src,
                    dst = frame.dst,
                    msgId = frame.msgId,
                    seq = index,
                    total = total,
                    payload = frame.payload.copyOfRange(from, to),
                )
            )
        }
    }
}
