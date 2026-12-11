package com.nearchat.data.repo

import androidx.room.withTransaction
import com.nearchat.data.db.MemberEntity
import com.nearchat.data.db.MessageEntity
import com.nearchat.data.db.NearChatDb
import com.nearchat.data.db.PhraseEntity
import com.nearchat.data.db.RoomEntity
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.MessageStatus
import com.nearchat.data.model.RoomMode
import com.nearchat.data.model.groupConversationId
import com.nearchat.data.model.privateConversationId
import com.nearchat.data.prefs.SettingsStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

/**
 * Single entry point for room, member, message, phrase and draft storage.
 * Networking layers write through this repository so the UI only observes Room.
 */
class ChatRepository(
    private val db: NearChatDb,
    private val prefs: SettingsStore,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {

    fun observeActiveRoom(): Flow<RoomEntity?> = db.roomDao().observeActive()

    suspend fun activeRoom(): RoomEntity? = db.roomDao().active()

    suspend fun room(id: String): RoomEntity? = db.roomDao().byId(id)

    fun observeMembers(roomId: String): Flow<List<MemberEntity>> =
        db.memberDao().observeMembers(roomId)

    suspend fun members(roomId: String): List<MemberEntity> = db.memberDao().members(roomId)

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> =
        db.messageDao().observeLatest(conversationId).map { it.asReversed() }

    fun observeLastMessage(roomId: String): Flow<MessageEntity?> =
        db.messageDao().observeLatestForRoom(roomId)

    suspend fun messages(conversationId: String): List<MessageEntity> =
        db.messageDao().loadLatest(conversationId)

    fun observePhrases(): Flow<List<PhraseEntity>> = db.phraseDao().observeAll()

    suspend fun createRoom(name: String, mode: RoomMode, passcode: String?): RoomEntity {
        val now = clock()
        val roomId = newId("r")
        val room = RoomEntity(
            id = roomId,
            name = name,
            mode = mode.name,
            passcode = passcode,
            hostId = prefs.deviceId,
            createdAt = now,
            lastActiveAt = now
        )
        db.withTransaction {
            db.roomDao().upsert(room)
            db.memberDao().upsert(
                MemberEntity(
                    roomId = roomId,
                    deviceId = prefs.deviceId,
                    name = prefs.nickname,
                    avatarColor = prefs.avatarColor,
                    isHost = true,
                    online = true,
                    lastSeenAt = now
                )
            )
            db.messageDao().insert(
                MessageEntity(
                    id = newId("m"),
                    roomId = roomId,
                    conversationId = groupConversationId(roomId),
                    kind = MessageKind.SYSTEM.name,
                    senderId = prefs.deviceId,
                    senderName = prefs.nickname,
                    text = "房间已创建",
                    createdAt = now,
                    outgoing = false,
                    status = MessageStatus.SENT.name
                )
            )
        }
        prefs.lastSeenRoomId = roomId
        return room
    }

    suspend fun addMember(roomId: String, deviceId: String, name: String, avatarColor: Int) {
        val now = clock()
        db.memberDao().upsert(
            MemberEntity(
                roomId = roomId,
                deviceId = deviceId,
                name = name,
                avatarColor = avatarColor,
                isHost = false,
                online = true,
                lastSeenAt = now
            )
        )
        addSystemMessage(roomId, "$name 加入了房间")
    }

    suspend fun removeMember(roomId: String, deviceId: String) {
        val member = db.memberDao().member(roomId, deviceId) ?: return
        db.memberDao().delete(roomId, deviceId)
        addSystemMessage(roomId, "${member.name} 离开了房间")
    }

    suspend fun setMemberOnline(roomId: String, deviceId: String, online: Boolean) {
        db.memberDao().setOnline(roomId, deviceId, online, clock())
    }

    suspend fun sendText(
        roomId: String,
        conversationId: String,
        text: String,
        outgoing: Boolean = true,
        status: MessageStatus = MessageStatus.SENT
    ): MessageEntity {
        val now = clock()
        val message = MessageEntity(
            id = newId("m"),
            roomId = roomId,
            conversationId = conversationId,
            kind = MessageKind.TEXT.name,
            senderId = prefs.deviceId,
            senderName = prefs.nickname,
            text = text,
            createdAt = now,
            outgoing = outgoing,
            status = status.name
        )
        db.messageDao().insert(message)
        db.roomDao().touch(roomId, now)
        return message
    }

    suspend fun addIncomingText(
        roomId: String,
        senderId: String,
        senderName: String,
        text: String,
        conversationId: String = groupConversationId(roomId),
    ): MessageEntity {
        val now = clock()
        val message = MessageEntity(
            id = newId("m"),
            roomId = roomId,
            conversationId = conversationId,
            kind = MessageKind.TEXT.name,
            senderId = senderId,
            senderName = senderName,
            text = text,
            createdAt = now,
            outgoing = false,
            status = MessageStatus.SENT.name
        )
        db.messageDao().insert(message)
        db.roomDao().touch(roomId, now)
        return message
    }

    suspend fun addSystemMessage(roomId: String, text: String) {
        val now = clock()
        db.messageDao().insert(
            MessageEntity(
                id = newId("m"),
                roomId = roomId,
                conversationId = groupConversationId(roomId),
                kind = MessageKind.SYSTEM.name,
                senderId = "",
                senderName = "",
                text = text,
                createdAt = now,
                outgoing = false,
                status = MessageStatus.SENT.name
            )
        )
    }

    suspend fun updateMessageStatus(messageId: String, status: MessageStatus) {
        db.messageDao().updateStatus(messageId, status.name)
    }

    suspend fun deleteMessage(messageId: String) {
        db.messageDao().delete(messageId)
    }

    suspend fun clearHistory(roomId: String) {
        db.messageDao().deleteByRoom(roomId)
    }

    /** Settings "清空聊天记录": drops every message but keeps the current room. */
    suspend fun clearAllHistory() {
        db.messageDao().deleteAll()
    }

    suspend fun phrases(): List<PhraseEntity> = db.phraseDao().all()

    suspend fun leaveRoom(roomId: String) {
        db.withTransaction {
            db.messageDao().deleteByRoom(roomId)
            db.memberDao().deleteByRoom(roomId)
            db.roomDao().delete(roomId)
        }
        if (prefs.lastSeenRoomId == roomId) prefs.lastSeenRoomId = null
    }

    suspend fun markGroupRead(roomId: String) {
        db.roomDao().clearUnread(roomId)
    }

    suspend fun markPrivateRead(roomId: String, peerId: String) {
        db.memberDao().clearUnread(roomId, peerId)
        db.roomDao().clearUnread(roomId)
    }

    suspend fun bumpMemberUnread(roomId: String, deviceId: String) {
        db.memberDao().incrementUnread(roomId, deviceId)
        db.roomDao().incrementUnread(roomId)
    }

    suspend fun markMemberOffline(roomId: String, deviceId: String) {
        db.memberDao().setOnline(roomId, deviceId, false, clock())
    }

    /**
     * Merges a peer-to-peer roster (which never contains the host) into the stored room:
     * upserts the listed members and marks everyone else offline instead of deleting them.
     */
    suspend fun mergeMeshMembers(
        roomId: String,
        rows: List<com.nearchat.data.db.MemberEntity>,
        keepDeviceIds: Set<String>,
    ) {
        db.withTransaction {
            db.memberDao().upsertAll(rows)
            val listed = rows.map { it.deviceId }.toSet()
            db.memberDao().members(roomId)
                .filter { it.deviceId !in listed && it.deviceId !in keepDeviceIds && it.online }
                .forEach { db.memberDao().setOnline(roomId, it.deviceId, false, clock()) }
        }
    }

    suspend fun saveDraft(conversationId: String, text: String) {
        if (text.isBlank()) {
            db.draftDao().delete(conversationId)
        } else {
            db.draftDao().upsert(
                com.nearchat.data.db.DraftEntity(conversationId, text, clock())
            )
        }
    }

    suspend fun loadDraft(conversationId: String): String =
        db.draftDao().get(conversationId)?.text ?: ""

    suspend fun saveProfile(name: String, avatarColor: Int) {
        prefs.nickname = name
        prefs.avatarColor = avatarColor
        val room = db.roomDao().active() ?: return
        val self = db.memberDao().member(room.id, prefs.deviceId) ?: return
        db.memberDao().upsert(self.copy(name = name, avatarColor = avatarColor))
    }

    suspend fun savePhrases(texts: List<String>) {
        val existing = db.phraseDao().all()
        db.withTransaction {
            texts.forEachIndexed { index, text ->
                val row = existing.getOrNull(index)
                if (row == null) {
                    db.phraseDao().insert(PhraseEntity(text = text, sortOrder = index))
                } else {
                    db.phraseDao().updateText(row.id, text)
                }
            }
        }
    }

    suspend fun setPhrase(id: Long, text: String) {
        db.phraseDao().updateText(id, text)
    }

    suspend fun deletePhrase(id: Long) {
        db.phraseDao().delete(id)
    }

    suspend fun addPhrase(text: String) {
        val all = db.phraseDao().all()
        db.phraseDao().insert(PhraseEntity(text = text, sortOrder = all.size))
    }

    fun conversationForGroup(roomId: String): String = groupConversationId(roomId)

    fun conversationForPrivate(roomId: String, peerId: String): String =
        privateConversationId(roomId, peerId)

    /** Creates the room row for a guest, or refreshes name/mode for an existing one. */
    suspend fun ensureRoom(id: String, name: String, mode: RoomMode, hostId: String) {
        val now = clock()
        val existing = db.roomDao().byId(id)
        if (existing == null) {
            db.roomDao().upsert(
                RoomEntity(
                    id = id,
                    name = name,
                    mode = mode.name,
                    passcode = null,
                    hostId = hostId,
                    createdAt = now,
                    lastActiveAt = now,
                )
            )
        } else {
            db.roomDao().upsert(existing.copy(name = name, mode = mode.name, lastActiveAt = now))
        }
        if (db.memberDao().member(id, prefs.deviceId) == null) {
            db.memberDao().upsert(
                MemberEntity(
                    roomId = id,
                    deviceId = prefs.deviceId,
                    name = prefs.nickname,
                    avatarColor = prefs.avatarColor,
                    isHost = false,
                    online = true,
                    lastSeenAt = now,
                )
            )
        }
        prefs.lastSeenRoomId = id
    }

    /** Replaces the stored roster with what the host just broadcast. */
    suspend fun syncRoster(roomId: String, incoming: List<MemberEntity>) {
        val existing = db.memberDao().members(roomId).associateBy { it.deviceId }
        db.withTransaction {
            incoming.forEach { row -> db.memberDao().upsert(row) }
            existing.keys
                .filter { key -> incoming.none { it.deviceId == key } }
                .forEach { key -> db.memberDao().delete(roomId, key) }
        }
    }

    private fun newId(prefix: String): String =
        prefix + UUID.randomUUID().toString().replace("-", "").take(14)
}
