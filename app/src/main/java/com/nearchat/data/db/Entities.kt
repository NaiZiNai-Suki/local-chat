package com.nearchat.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "rooms")
data class RoomEntity(
    @PrimaryKey val id: String,
    val name: String,
    val mode: String,
    val passcode: String?,
    val hostId: String,
    val createdAt: Long,
    val lastActiveAt: Long,
    val unreadCount: Int = 0
)

@Entity(
    tableName = "members",
    primaryKeys = ["roomId", "deviceId"],
    indices = [Index("roomId")]
)
data class MemberEntity(
    val roomId: String,
    val deviceId: String,
    val name: String,
    val avatarColor: Int,
    val isHost: Boolean,
    val online: Boolean,
    val lastSeenAt: Long,
    val unreadCount: Int = 0
)

@Entity(
    tableName = "messages",
    indices = [Index(value = ["roomId", "conversationId", "createdAt"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val roomId: String,
    val conversationId: String,
    val kind: String,
    val senderId: String,
    val senderName: String,
    val text: String,
    val createdAt: Long,
    val outgoing: Boolean,
    val status: String
)

@Entity(tableName = "drafts")
data class DraftEntity(
    @PrimaryKey val conversationId: String,
    val text: String,
    val updatedAt: Long
)

@Entity(tableName = "phrases")
data class PhraseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val sortOrder: Int
)
