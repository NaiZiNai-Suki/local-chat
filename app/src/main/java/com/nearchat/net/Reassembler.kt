package com.nearchat.net

/**
 * Collects fragments of one logical message. Frames can arrive out of order; a
 * partial message is dropped once it is older than [timeoutMs].
 */
class Reassembler(private val timeoutMs: Long = 10_000L) {

    private data class Key(val src: Int, val msgId: Int)

    private class Partial(val total: Int, val createdAt: Long) {
        val chunks = arrayOfNulls<ByteArray>(total)
        var received = 0
        var updatedAt: Long = createdAt
    }

    private val partials = HashMap<Key, Partial>()

    /** Returns the full payload when the message is complete, otherwise null. */
    fun add(frame: Frame, now: Long = System.currentTimeMillis()): ByteArray? {
        prune(now)
        val key = Key(frame.src, frame.msgId)
        val partial = partials[key]
        if (partial == null) {
            if (frame.total <= 0 || frame.seq >= frame.total) return null
            val created = Partial(frame.total, now)
            created.chunks[frame.seq] = frame.payload
            created.received = 1
            partials[key] = created
            return if (created.received == created.total) finish(key, created) else null
        }
        if (partial.total != frame.total) {
            partials.remove(key)
            return null
        }
        if (partial.chunks[frame.seq] == null) {
            partial.chunks[frame.seq] = frame.payload
            partial.received++
            partial.updatedAt = now
        }
        return if (partial.received == partial.total) finish(key, partial) else null
    }

    fun pendingCount(): Int = partials.size

    fun prune(now: Long = System.currentTimeMillis()) {
        val iterator = partials.entries.iterator()
        while (iterator.hasNext()) {
            if (now - iterator.next().value.updatedAt > timeoutMs) iterator.remove()
        }
    }

    private fun finish(key: Key, partial: Partial): ByteArray {
        partials.remove(key)
        val size = partial.chunks.sumOf { it?.size ?: 0 }
        val out = ByteArray(size)
        var offset = 0
        partial.chunks.forEach { chunk ->
            if (chunk != null) {
                System.arraycopy(chunk, 0, out, offset, chunk.size)
                offset += chunk.size
            }
        }
        return out
    }
}
