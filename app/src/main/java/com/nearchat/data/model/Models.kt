package com.nearchat.data.model

enum class RoomMode { DIRECT, RELAY }

enum class MessageKind { TEXT, SYSTEM }

enum class MessageStatus { PENDING, SENT, DELIVERED, FAILED }

const val CONVERSATION_GROUP_PREFIX = "g:"
const val CONVERSATION_PRIVATE_PREFIX = "d:"

fun groupConversationId(roomId: String): String = CONVERSATION_GROUP_PREFIX + roomId

fun privateConversationId(roomId: String, peerId: String): String =
    CONVERSATION_PRIVATE_PREFIX + roomId + ":" + peerId
