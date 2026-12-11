package com.nearchat

import android.app.Application
import android.content.Context
import com.nearchat.data.db.NearChatDb
import com.nearchat.data.prefs.SettingsStore
import com.nearchat.data.repo.ChatRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Hand-rolled dependency container; the app is small enough to avoid DI frameworks. */
class AppContainer(context: Context) {

    val prefs = SettingsStore(context)
    val db: NearChatDb = NearChatDb.build(context)
    val chatRepository = ChatRepository(db, prefs)
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val roomManager = com.nearchat.core.ble.RoomManager(context, chatRepository, prefs, appScope)
}

class NearChatApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as NearChatApp).container
