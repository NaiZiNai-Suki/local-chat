package com.nearchat.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface RoomDao {

    @Query("SELECT * FROM rooms ORDER BY lastActiveAt DESC LIMIT 1")
    fun observeActive(): Flow<RoomEntity?>

    @Query("SELECT * FROM rooms ORDER BY lastActiveAt DESC LIMIT 1")
    suspend fun active(): RoomEntity?

    @Query("SELECT * FROM rooms WHERE id = :roomId")
    suspend fun byId(roomId: String): RoomEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(room: RoomEntity)

    @Query("UPDATE rooms SET lastActiveAt = :at WHERE id = :roomId")
    suspend fun touch(roomId: String, at: Long)

    @Query("UPDATE rooms SET unreadCount = 0 WHERE id = :roomId")
    suspend fun clearUnread(roomId: String)

    @Query("UPDATE rooms SET unreadCount = unreadCount + 1 WHERE id = :roomId")
    suspend fun incrementUnread(roomId: String)

    @Query("DELETE FROM rooms WHERE id = :roomId")
    suspend fun delete(roomId: String)

    @Query("DELETE FROM rooms")
    suspend fun clear()
}

@Dao
interface MemberDao {

    @Query("SELECT * FROM members WHERE roomId = :roomId ORDER BY isHost DESC, name ASC")
    fun observeMembers(roomId: String): Flow<List<MemberEntity>>

    @Query("SELECT * FROM members WHERE roomId = :roomId ORDER BY isHost DESC, name ASC")
    suspend fun members(roomId: String): List<MemberEntity>

    @Query("SELECT * FROM members WHERE roomId = :roomId AND deviceId = :deviceId")
    suspend fun member(roomId: String, deviceId: String): MemberEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(member: MemberEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(members: List<MemberEntity>)

    @Query("UPDATE members SET online = :online, lastSeenAt = :at WHERE roomId = :roomId AND deviceId = :deviceId")
    suspend fun setOnline(roomId: String, deviceId: String, online: Boolean, at: Long)

    @Query("UPDATE members SET unreadCount = unreadCount + 1 WHERE roomId = :roomId AND deviceId = :deviceId")
    suspend fun incrementUnread(roomId: String, deviceId: String)

    @Query("UPDATE members SET unreadCount = 0 WHERE roomId = :roomId AND deviceId = :deviceId")
    suspend fun clearUnread(roomId: String, deviceId: String)

    @Query("DELETE FROM members WHERE roomId = :roomId AND deviceId = :deviceId")
    suspend fun delete(roomId: String, deviceId: String)

    @Query("DELETE FROM members WHERE roomId = :roomId")
    suspend fun deleteByRoom(roomId: String)
}

@Dao
interface MessageDao {

    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt DESC LIMIT :limit"
    )
    fun observeLatest(conversationId: String, limit: Int = 200): Flow<List<MessageEntity>>

    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId " +
            "ORDER BY createdAt ASC LIMIT :limit"
    )
    suspend fun loadLatest(conversationId: String, limit: Int = 200): List<MessageEntity>

    @Query("SELECT * FROM messages WHERE roomId = :roomId ORDER BY createdAt DESC LIMIT 1")
    suspend fun latestForRoom(roomId: String): MessageEntity?

    @Query("SELECT * FROM messages WHERE roomId = :roomId ORDER BY createdAt DESC LIMIT 1")
    fun observeLatestForRoom(roomId: String): Flow<MessageEntity?>

    @Query("SELECT * FROM messages WHERE id = :id")
    suspend fun byId(id: String): MessageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: MessageEntity)

    @Query("UPDATE messages SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: String, status: String)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: String)

    @Query("DELETE FROM messages WHERE roomId = :roomId")
    suspend fun deleteByRoom(roomId: String)

    @Query("DELETE FROM messages")
    suspend fun deleteAll()
}

@Dao
interface DraftDao {

    @Query("SELECT * FROM drafts WHERE conversationId = :conversationId")
    suspend fun get(conversationId: String): DraftEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(draft: DraftEntity)

    @Query("DELETE FROM drafts WHERE conversationId = :conversationId")
    suspend fun delete(conversationId: String)
}

@Dao
interface PhraseDao {

    @Query("SELECT * FROM phrases ORDER BY sortOrder ASC")
    fun observeAll(): Flow<List<PhraseEntity>>

    @Query("SELECT * FROM phrases ORDER BY sortOrder ASC")
    suspend fun all(): List<PhraseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(phrase: PhraseEntity): Long

    @Query("UPDATE phrases SET text = :text WHERE id = :id")
    suspend fun updateText(id: Long, text: String)

    @Query("DELETE FROM phrases WHERE id = :id")
    suspend fun delete(id: Long)
}
