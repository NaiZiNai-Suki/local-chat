package com.nearchat.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        RoomEntity::class,
        MemberEntity::class,
        MessageEntity::class,
        DraftEntity::class,
        PhraseEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class NearChatDb : RoomDatabase() {

    abstract fun roomDao(): RoomDao
    abstract fun memberDao(): MemberDao
    abstract fun messageDao(): MessageDao
    abstract fun draftDao(): DraftDao
    abstract fun phraseDao(): PhraseDao

    companion object {
        private val DEFAULT_PHRASES = listOf(
            "在吗", "好的", "马上到", "收到", "晚点说", "先走了"
        )

        fun build(context: Context): NearChatDb =
            Room.databaseBuilder(context, NearChatDb::class.java, "nearchat.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        super.onCreate(db)
                        DEFAULT_PHRASES.forEachIndexed { index, text ->
                            db.execSQL(
                                "INSERT INTO phrases (text, sortOrder) VALUES (?, ?)",
                                arrayOf(text, index)
                            )
                        }
                    }
                })
                .build()
    }
}
