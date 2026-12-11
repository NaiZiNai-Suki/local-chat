package com.nearchat

import androidx.room.Room
import com.nearchat.data.db.NearChatDb
import com.nearchat.data.model.MessageKind
import com.nearchat.data.model.RoomMode
import com.nearchat.data.model.groupConversationId
import com.nearchat.data.prefs.SettingsStore
import com.nearchat.data.repo.ChatRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RepositoryTest {

    private lateinit var db: NearChatDb
    private lateinit var repo: ChatRepository
    private lateinit var prefs: SettingsStore

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, NearChatDb::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = SettingsStore(context)
        repo = ChatRepository(db, prefs)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun createRoom_seedsHostAndSystemMessage() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)

        val members = repo.members(room.id)
        assertEquals(1, members.size)
        assertTrue(members.single().isHost)
        assertEquals(prefs.deviceId, members.single().deviceId)

        val messages = repo.messages(groupConversationId(room.id))
        assertTrue(messages.any { it.kind == MessageKind.SYSTEM.name && it.text == "房间已创建" })
        assertNotNull(repo.activeRoom())
    }

    @Test
    fun sendText_persistsMessageForConversation() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)

        val message = repo.sendText(
            roomId = room.id,
            conversationId = groupConversationId(room.id),
            text = "马上到",
            outgoing = true
        )

        val stored = repo.messages(groupConversationId(room.id)).first { it.id == message.id }
        assertEquals("马上到", stored.text)
        assertTrue(stored.outgoing)
    }

    @Test
    fun clearAllHistory_keepsRoomButRemovesMessages() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)
        repo.sendText(room.id, groupConversationId(room.id), "你好")

        repo.clearAllHistory()

        assertEquals(0, repo.messages(groupConversationId(room.id)).size)
        assertNotNull(repo.activeRoom())
    }

    @Test
    fun leaveRoom_removesRoomMembersAndMessages() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)

        repo.leaveRoom(room.id)

        assertNull(repo.activeRoom())
        assertEquals(0, repo.members(room.id).size)
        assertEquals(0, repo.messages(groupConversationId(room.id)).size)
    }

    @Test
    fun savePhrases_updatesTheSixSeededRows() = runBlocking {
        val texts = listOf("一", "二", "三", "四", "五", "六")

        repo.savePhrases(texts)

        assertEquals(texts, repo.phrases().map { it.text })
    }

    @Test
    fun addIncomingText_storesPeerMessageAsNotOutgoing() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)

        repo.addIncomingText(room.id, "p42", "小雨", "你们到哪了")

        val stored = repo.messages(groupConversationId(room.id))
            .first { it.text == "你们到哪了" }
        assertEquals("p42", stored.senderId)
        assertEquals("小雨", stored.senderName)
        assertTrue(!stored.outgoing)
        assertEquals(com.nearchat.data.model.MessageStatus.SENT.name, stored.status)
    }

    @Test
    fun bumpAndClearMemberUnread() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)
        repo.addMember(room.id, "p7", "小雨", 1)

        repo.bumpMemberUnread(room.id, "p7")
        val afterBump = repo.members(room.id).first { it.deviceId == "p7" }
        assertEquals(1, afterBump.unreadCount)

        repo.markPrivateRead(room.id, "p7")
        val afterRead = repo.members(room.id).first { it.deviceId == "p7" }
        assertEquals(0, afterRead.unreadCount)
    }

    @Test
    fun mergeMeshMembersKeepsHostAndMarksMissingGuestsOffline() = runBlocking {
        val room = repo.createRoom("周末爬山", RoomMode.DIRECT, null)
        val hostId = repo.members(room.id).first { it.isHost }.deviceId
        repo.addMember(room.id, "p7", "小雨", 1)
        repo.addMember(room.id, "p8", "老王", 2)

        repo.mergeMeshMembers(
            roomId = room.id,
            rows = listOf(
                com.nearchat.data.db.MemberEntity(
                    roomId = room.id,
                    deviceId = "p7",
                    name = "小雨",
                    avatarColor = 1,
                    isHost = false,
                    online = true,
                    lastSeenAt = 1L,
                )
            ),
            keepDeviceIds = setOf(hostId),
        )

        val members = repo.members(room.id).associateBy { it.deviceId }
        assertTrue(members.getValue(hostId).online)
        assertTrue(members.getValue("p7").online)
        assertTrue(!members.getValue("p8").online)
    }
}
