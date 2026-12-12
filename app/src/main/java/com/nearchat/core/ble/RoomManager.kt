package com.nearchat.core.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nearchat.core.permissions.Permissions
import com.nearchat.data.db.MemberEntity
import com.nearchat.data.db.RoomEntity
import com.nearchat.data.model.RoomMode
import com.nearchat.data.model.MessageStatus
import com.nearchat.data.model.privateConversationId
import com.nearchat.data.prefs.SettingsStore
import com.nearchat.data.repo.ChatRepository
import com.nearchat.net.AdvertCodec
import com.nearchat.net.ProtocolCodec
import com.nearchat.core.AppVisibility
import com.nearchat.core.service.RoomService
import com.nearchat.net.RoomAdvert
import com.nearchat.notify.Notifications
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Glue between the BLE radios and the app: scanning, hosting, joining, and
 * persisting the resulting roster. UI reads rooms/members from Room.
 */
class RoomManager(
    context: Context,
    private val repo: ChatRepository,
    private val prefs: SettingsStore,
    private val scope: CoroutineScope,
) {

    data class FoundRoom(
        val device: BluetoothDevice,
        val advert: RoomAdvert,
        val rssi: Int,
    )

    sealed interface JoinState {
        data object Idle : JoinState
        data class Connecting(val name: String) : JoinState
        data class Joined(val roomId: String, val relay: Boolean) : JoinState
        data class Failed(val message: String) : JoinState
    }

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())

    val scanning = MutableStateFlow(false)

    /** Number of BLE advertisements seen by the last scan, including non-NearChat ones. */
    val rawScanCount = MutableStateFlow(0)
    val results = MutableStateFlow<List<FoundRoom>>(emptyList())
    val scanError = MutableStateFlow<String?>(null)
    val joinState = MutableStateFlow<JoinState>(JoinState.Idle)

    /** Human-readable stage of the in-progress join, e.g. "已连接，正在发现服务…". */
    val joinStage = MutableStateFlow<String?>(null)
    val hosting = MutableStateFlow(false)
    val hostError = MutableStateFlow<String?>(null)
    val linkLost = MutableStateFlow(false)

    /** Set when the host dissolved the room; the chat screen returns home. */
    val roomEnded = MutableStateFlow(false)

    private var lastJoin: Pair<FoundRoom, String>? = null
    private var reconnectAttempt = 0
    private var reconnectRunnable: Runnable? = null
    private var intentionalStop = false

    var pending: FoundRoom? = null
        private set

    private val found = LinkedHashMap<String, FoundRoom>()
    private var hostRadio: HostRadio? = null
    private var joinRadio: JoinRadio? = null
    private var memberRadio: MemberRadio? = null
    private var guestRosterInit = false
    private var joinedRoomKey: Int = 0
    private val seenIncoming = LinkedHashSet<String>()
    private var localMsgSeq = 1
    private var hostedRoom: RoomEntity? = null
    private var joinedRoomId: String? = null
    private var joinedHostProto: Int = 0
    private var scannerCallback: ScanCallback? = null

    private class PendingPrivate(
        val dstId: Int,
        val text: String,
        @Volatile var messageId: String? = null,
        // null = waiting, true = delivered, false = failed
        @Volatile var acked: Boolean? = null,
        var attempts: Int = 0,
        var timeout: Runnable? = null,
    )

    private val pendingPrivate = HashMap<Int, PendingPrivate>()

    private val stopScanRunnable = Runnable { stopScan() }

    fun select(foundRoom: FoundRoom) {
        pending = foundRoom
    }

    fun localRoomId(roomKey: Int): String = "n" + Integer.toHexString(roomKey)

    // ---------------------------------------------------------------- scanning

    fun startScan() {
        stopScan()
        val blocker = Permissions.scanBlocker(appContext)
        if (blocker != null) {
            scanError.value = blocker
            return
        }
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = manager?.adapter
        if (adapter == null) {
            scanError.value = "这台设备不支持蓝牙"
            return
        }
        val scanner = adapter.bluetoothLeScanner
        if (scanner == null) {
            scanError.value = "无法扫描，请检查蓝牙权限"
            return
        }
        found.clear()
        results.value = emptyList()
        rawScanCount.value = 0
        scanError.value = null
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                rawScanCount.value = rawScanCount.value + 1
                onScan(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach(::onScan)
            }

            override fun onScanFailed(errorCode: Int) {
                main.post {
                    scanning.value = false
                    scanError.value = "扫描失败（错误码 $errorCode）"
                }
            }
        }
        scannerCallback = callback
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setReportDelay(0)
            .build()
        val started = try {
            scanner.startScan(null, settings, callback)
            true
        } catch (error: SecurityException) {
            false
        }
        if (!started) {
            scanError.value = "无法开始扫描，请检查蓝牙权限与定位服务"
            scannerCallback = null
            return
        }
        scanning.value = true
        main.postDelayed(stopScanRunnable, SCAN_WINDOW_MS)
    }

    private fun onScan(result: ScanResult) {
        val data = result.scanRecord?.getManufacturerSpecificData(AdvertCodec.COMPANY_ID)
            ?: return
        val advert = AdvertCodec.decode(data) ?: return
        if (advert.roomId == 0) return
        val address = result.device.address
        found[address] = FoundRoom(result.device, advert, result.rssi)
        results.value = found.values.sortedByDescending { it.rssi }
    }

    fun stopScan() {
        main.removeCallbacks(stopScanRunnable)
        val manager = appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val scanner = manager?.adapter?.bluetoothLeScanner
        val callback = scannerCallback
        if (scanner != null && callback != null) {
            runCatching { scanner.stopScan(callback) }
        }
        scannerCallback = null
        scanning.value = false
    }

    // ----------------------------------------------------------------- hosting

    fun hostRoom(room: RoomEntity, passHash: Int) {
        stop()
        hostError.value = null
        hostedRoom = room
        hosting.value = true
        val radio = HostRadio(
            context = appContext,
            roomId = room.id,
            roomName = room.name,
            mode = if (room.mode == RoomMode.RELAY.name) RoomMode.RELAY else RoomMode.DIRECT,
            passHash = passHash,
            selfId = prefs.deviceId.hashCode(),
            selfName = prefs.nickname,
            selfAvatar = prefs.avatarColor,
        )
        hostRadio = radio
        radio.listener = object : HostRadio.Listener {
            override fun onMembers(members: List<ProtocolCodec.MemberInfo>) {
                scope.launch(Dispatchers.IO) {
                    syncRoster(room.id, members, announce = true)
                }
            }

            override fun onError(message: String) {
                hosting.value = false
                hostError.value = message
                scanError.value = message
            }

            override fun onText(from: Int, text: String, msgId: Int) {
                onIncomingText(hostedRoom?.id, from, text, msgId)
            }

            override fun onPrivate(from: Int, text: String, msgId: Int) {
                onIncomingPrivate(hostedRoom?.id, from, text, msgId)
            }

            override fun onPrivateAck(msgId: Int, code: Int) {
                handlePrivateAck(msgId, code)
            }
        }
        radio.start()
        RoomService.start(appContext, room.name)
    }

    // ----------------------------------------------------------------- joining

    fun join(foundRoom: FoundRoom, passcode: String) {
        stopScan()
        intentionalStop = false
        guestRosterInit = false
        lastJoin = foundRoom to passcode
        reconnectAttempt = 0
        val passHash = if (passcode.isEmpty()) 0 else passcode.hashCode()
        joinState.value = JoinState.Connecting(foundRoom.advert.name)
        joinStage.value = "正在连接…"
        val hello = ProtocolCodec.Hello(
            version = 1,
            deviceId = prefs.deviceId.hashCode(),
            avatar = prefs.avatarColor,
            name = prefs.nickname,
            passHash = passHash,
            roomId = foundRoom.advert.roomId,
        )
        val radio = JoinRadio(appContext, foundRoom.device, hello)
        joinRadio = radio
        radio.listener = object : JoinRadio.Listener {
            override fun onAccepted(
                ack: ProtocolCodec.HelloAck,
                members: List<ProtocolCodec.MemberInfo>,
            ) {
                val roomId = localRoomId(foundRoom.advert.roomId)
                joinedRoomKey = foundRoom.advert.roomId
                joinedHostProto = ack.hostId
                scope.launch(Dispatchers.IO) {
                    repo.ensureRoom(
                        id = roomId,
                        name = ack.roomName.ifBlank { foundRoom.advert.name },
                        mode = if (ack.mode == 1) RoomMode.RELAY else RoomMode.DIRECT,
                        hostId = "p" + ack.hostId,
                    )
                    syncRoster(roomId, members, announce = false)
                    guestRosterInit = true
                    withContext(Dispatchers.Main) {
                        val first = joinedRoomId == null
                        joinedRoomId = roomId
                        linkLost.value = false
                        reconnectAttempt = 0
                        joinState.value = JoinState.Joined(roomId, ack.mode == 1)
                        joinStage.value = null
                        RoomService.start(appContext, ack.roomName.ifBlank { foundRoom.advert.name })
                        if (first && ack.mode != 1) startMesh(foundRoom, passHash)
                    }
                }
            }

            override fun onProvisional() {
                if (joinedRoomId != null) return
                val roomId = localRoomId(foundRoom.advert.roomId)
                joinedRoomKey = foundRoom.advert.roomId
                joinStage.value = "已进入房间，正在同步名册…"
                scope.launch(Dispatchers.IO) {
                    repo.ensureRoom(
                        id = roomId,
                        name = foundRoom.advert.name,
                        mode = if (foundRoom.advert.relay) RoomMode.RELAY else RoomMode.DIRECT,
                        hostId = "",
                    )
                    withContext(Dispatchers.Main) {
                        if (joinedRoomId == null) {
                            joinedRoomId = roomId
                            linkLost.value = false
                            joinState.value = JoinState.Joined(roomId, foundRoom.advert.relay)
                            RoomService.start(appContext, foundRoom.advert.name)
                            if (!foundRoom.advert.relay) startMesh(foundRoom, passHash)
                        }
                    }
                }
            }

            override fun onRejected(code: Int) {
                joinStage.value = null
                joinState.value = JoinState.Failed(messageFor(code))
            }

            override fun onStage(stage: String) {
                joinStage.value = stage
            }

            override fun onMembers(members: List<ProtocolCodec.MemberInfo>) {
                val roomId = localRoomId(foundRoom.advert.roomId)
                val announce = guestRosterInit
                guestRosterInit = true
                scope.launch(Dispatchers.IO) { syncRoster(roomId, members, announce) }
            }

            override fun onError(message: String) {
                joinStage.value = null
                if (joinState.value is JoinState.Connecting) {
                    joinState.value = JoinState.Failed(message)
                }
            }

            override fun onClosed() {
                joinStage.value = null
                if (joinState.value is JoinState.Connecting) {
                    joinState.value = JoinState.Failed("连接已断开")
                }
                if (joinedRoomId != null && !intentionalStop) {
                    if ((memberRadio?.connectedCount ?: 0) > 0) {
                        linkLost.value = false
                        markHostOffline()
                    } else {
                        linkLost.value = true
                        scheduleReconnect()
                    }
                }
            }

            override fun onRoomClosed() {
                endRoom()
            }

            override fun onText(from: Int, text: String, msgId: Int) {
                onIncomingText(joinedRoomId, from, text, msgId)
            }

            override fun onPrivate(from: Int, text: String, msgId: Int) {
                onIncomingPrivate(joinedRoomId, from, text, msgId)
            }

            override fun onPrivateAck(msgId: Int, code: Int) {
                handlePrivateAck(msgId, code)
            }
        }
        radio.connect()
    }

    fun resetJoinState() {
        joinState.value = JoinState.Idle
    }

    fun clearRoomEnded() {
        roomEnded.value = false
    }

    /** Ends a joined direct room because the host left (mesh keeps working before this). */
    private fun endRoom() {
        val roomId = joinedRoomId ?: return
        intentionalStop = true
        linkLost.value = false
        joinedRoomId = null
        joinedHostProto = 0
        reconnectRunnable?.let(main::removeCallbacks)
        reconnectRunnable = null
        joinRadio?.close()
        joinRadio = null
        memberRadio?.stop()
        memberRadio = null
        joinState.value = JoinState.Idle
        roomEnded.value = true
        RoomService.stop(appContext)
        scope.launch(Dispatchers.IO) { repo.leaveRoom(roomId) }
    }

    /** Host dissolves the room: every guest receives ROOM_CLOSE, then the room is dropped. */
    fun dissolveRoom(roomId: String) {
        intentionalStop = true
        linkLost.value = false
        hostRadio?.dissolve()
        hostRadio = null
        hosting.value = false
        hostedRoom = null
        memberRadio?.stop()
        memberRadio = null
        RoomService.stop(appContext)
        scope.launch(Dispatchers.IO) { repo.leaveRoom(roomId) }
    }

    private fun markHostOffline() {
        val roomId = joinedRoomId ?: return
        val host = joinedHostProto
        if (host == 0) return
        scope.launch(Dispatchers.IO) { repo.markMemberOffline(roomId, "p$host") }
    }

    /** Reconnects to the last room; used by the banner and its retry button. */
    fun retryReconnect() {
        val target = lastJoin ?: return
        reconnectAttempt = 0
        reconnectRunnable?.let(main::removeCallbacks)
        linkLost.value = true
        join(target.first, target.second)
    }

    private fun scheduleReconnect() {
        if (intentionalStop) return
        val target = lastJoin ?: return
        reconnectAttempt += 1
        if (reconnectAttempt > MAX_RECONNECT_ATTEMPTS) return
        val wait = minOf(2_000L * reconnectAttempt, 12_000L)
        val runnable = Runnable {
            if (!intentionalStop && linkLost.value) join(target.first, target.second)
        }
        reconnectRunnable = runnable
        main.postDelayed(runnable, wait)
    }

    /** Sends a group text: persists locally, then hands it to every available transport. */
    fun sendText(roomId: String, conversationId: String, text: String) {
        val body = text.trim().take(1000)
        if (body.isEmpty()) return
        val msgId = localMsgSeq++
        val meshOk = memberRadio?.sendGroupText(body, msgId) ?: false
        val relayOk = when {
            hostRadio != null -> hostRadio!!.sendGroupText(body, msgId)
            joinRadio != null -> joinRadio!!.sendGroupText(body, msgId)
            else -> false
        }
        val handedOff = meshOk || relayOk
        scope.launch(Dispatchers.IO) {
            repo.sendText(
                roomId = roomId,
                conversationId = conversationId,
                text = body,
                outgoing = true,
                status = if (handedOff) MessageStatus.SENT else MessageStatus.FAILED,
            )
        }
    }

    /** Sends a private text with delivery ack and up to 3 attempts. */
    fun sendPrivateText(roomId: String, peerDeviceId: String, text: String) {
        val body = text.trim().take(1000)
        if (body.isEmpty()) return
        val dst = peerDeviceId.removePrefix("p").toIntOrNull()
        val conversationId = privateConversationId(roomId, peerDeviceId)
        if (dst == null) {
            scope.launch(Dispatchers.IO) {
                repo.sendText(roomId, conversationId, body, true, MessageStatus.FAILED)
            }
            return
        }
        val msgId = localMsgSeq++
        val relayHost = hostRadio
        val relayGuest = joinRadio?.takeIf { it.connected }
        val mesh = memberRadio
        val sent = when {
            relayHost != null -> {
                relayHost.sendPrivate(body, dst, msgId)
                true
            }
            relayGuest != null -> {
                relayGuest.sendPrivate(body, dst, msgId)
                true
            }
            mesh != null -> mesh.sendPrivate(body, dst, msgId) != null
            else -> false
        }
        if (!sent) {
            scope.launch(Dispatchers.IO) {
                repo.sendText(roomId, conversationId, body, true, MessageStatus.FAILED)
            }
            return
        }
        val pending = PendingPrivate(dst, body)
        pendingPrivate[msgId] = pending
        scope.launch(Dispatchers.IO) {
            val message = repo.sendText(roomId, conversationId, body, true, MessageStatus.PENDING)
            pending.messageId = message.id
            pending.acked?.let { ok ->
                repo.updateMessageStatus(
                    message.id,
                    if (ok) MessageStatus.DELIVERED else MessageStatus.FAILED,
                )
            }
        }
        schedulePrivateTimeout(msgId)
    }

    private fun schedulePrivateTimeout(msgId: Int) {
        val pending = pendingPrivate[msgId] ?: return
        val runnable = Runnable { onPrivateTimeout(msgId) }
        pending.timeout = runnable
        main.postDelayed(runnable, PRIVATE_RETRY_MS)
    }

    private fun onPrivateTimeout(msgId: Int) {
        val pending = pendingPrivate[msgId] ?: return
        pending.attempts += 1
        if (pending.attempts >= PRIVATE_MAX_ATTEMPTS) {
            pendingPrivate.remove(msgId)
            pending.messageId?.let { id ->
                scope.launch(Dispatchers.IO) {
                    repo.updateMessageStatus(id, MessageStatus.FAILED)
                }
            }
            return
        }
        hostRadio?.resendPrivate(msgId, pending.dstId, pending.text)
            ?: joinRadio?.resendPrivate(msgId, pending.dstId, pending.text)
            ?: memberRadio?.resendPrivate(msgId, pending.dstId, pending.text)
        schedulePrivateTimeout(msgId)
    }

    private fun handlePrivateAck(msgId: Int, code: Int) {
        val pending = pendingPrivate.remove(msgId) ?: return
        pending.timeout?.let(main::removeCallbacks)
        val delivered = code == 0
        pending.acked = delivered
        pending.messageId?.let { id ->
            scope.launch(Dispatchers.IO) {
                repo.updateMessageStatus(
                    id,
                    if (delivered) MessageStatus.DELIVERED else MessageStatus.FAILED,
                )
            }
        }
    }

    private fun onIncomingPrivate(roomId: String?, srcId: Int, text: String, msgId: Int) {
        val id = roomId ?: return
        val body = text.trim()
        if (body.isEmpty() || isDuplicate(srcId, msgId)) return
        scope.launch(Dispatchers.IO) {
            val deviceId = if (srcId == prefs.deviceId.hashCode()) prefs.deviceId else "p$srcId"
            val name = repo.members(id).firstOrNull { it.deviceId == deviceId }?.name ?: "成员"
            repo.addIncomingText(
                id,
                deviceId,
                name,
                body,
                privateConversationId(id, deviceId),
            )
            repo.bumpMemberUnread(id, deviceId)
            notifyIfBackground(id, deviceId, name, body)
        }
    }

    private fun onIncomingText(roomId: String?, srcId: Int, text: String, msgId: Int) {
        val id = roomId ?: return
        val body = text.trim()
        if (body.isEmpty() || isDuplicate(srcId, msgId)) return
        scope.launch(Dispatchers.IO) {
            val deviceId = if (srcId == prefs.deviceId.hashCode()) prefs.deviceId else "p$srcId"
            val name = repo.members(id).firstOrNull { it.deviceId == deviceId }?.name ?: "成员"
            repo.addIncomingText(id, deviceId, name, body)
            notifyIfBackground(id, null, repo.room(id)?.name ?: "Local Chat", body)
        }
    }

    private fun notifyIfBackground(roomId: String, peerId: String?, title: String, text: String) {
        if (AppVisibility.visible) return
        if (!Notifications.canNotify(appContext)) return
        Notifications.showMessage(appContext, roomId, peerId, title, text)
    }

    private fun isDuplicate(srcId: Int, msgId: Int): Boolean {
        val key = "$srcId:$msgId"
        if (!seenIncoming.add(key)) return true
        if (seenIncoming.size > 512) seenIncoming.remove(seenIncoming.first())
        return false
    }

    /** Starts the peer-to-peer links used by a direct room. */
    private fun startMesh(foundRoom: FoundRoom, passHash: Int) {
        memberRadio?.stop()
        val radio = MemberRadio(
            context = appContext,
            selfId = prefs.deviceId.hashCode(),
            selfName = prefs.nickname,
            selfAvatar = prefs.avatarColor,
            roomKey = foundRoom.advert.roomId,
            passHash = passHash,
        )
        memberRadio = radio
        radio.listener = object : MemberRadio.Listener {
            override fun onMembers(members: List<ProtocolCodec.MemberInfo>) {
                val roomId = joinedRoomId ?: return
                val hostId = if (joinedHostProto != 0) "p$joinedHostProto" else ""
                scope.launch(Dispatchers.IO) {
                    repo.mergeMeshMembers(
                        roomId,
                        members.map { toEntity(roomId, it) },
                        keepDeviceIds = setOf(prefs.deviceId, hostId),
                    )
                }
            }

            override fun onText(from: Int, text: String, msgId: Int) {
                onIncomingText(joinedRoomId, from, text, msgId)
            }

            override fun onPrivate(from: Int, text: String, msgId: Int) {
                onIncomingPrivate(joinedRoomId, from, text, msgId)
            }

            override fun onPrivateAck(msgId: Int, code: Int) {
                handlePrivateAck(msgId, code)
            }

            override fun onError(message: String) {
                // Direct links are best effort; the host relay keeps the room usable.
            }

            override fun onLinksChanged(count: Int) {
                if (count > 0 && linkLost.value) linkLost.value = false
            }
        }
        radio.start()
    }

    fun stop() {
        stopScan()
        intentionalStop = true
        RoomService.stop(appContext)
        reconnectRunnable?.let(main::removeCallbacks)
        reconnectRunnable = null
        linkLost.value = false
        pendingPrivate.values.forEach { it.timeout?.let(main::removeCallbacks) }
        pendingPrivate.clear()
        hostRadio?.stop()
        hostRadio = null
        hosting.value = false
        joinRadio?.close()
        joinRadio = null
        memberRadio?.stop()
        memberRadio = null
        seenIncoming.clear()
        joinedRoomKey = 0
        hostedRoom = null
    }

    private suspend fun syncRoster(
        roomId: String,
        members: List<ProtocolCodec.MemberInfo>,
        announce: Boolean,
    ) {
        val previous = repo.members(roomId).associateBy { it.deviceId }
        val rows = members.map { toEntity(roomId, it) }
        repo.syncRoster(roomId, rows)
        if (!announce) return
        val incoming = rows.associateBy { it.deviceId }
        rows.filter { it.deviceId != prefs.deviceId && previous[it.deviceId] == null }
            .forEach { repo.addSystemMessage(roomId, "${it.name} 加入了房间") }
        previous.values.filter { it.deviceId != prefs.deviceId && incoming[it.deviceId] == null }
            .forEach { repo.addSystemMessage(roomId, "${it.name} 离开了房间") }
    }

    private fun toEntity(roomId: String, member: ProtocolCodec.MemberInfo): MemberEntity {
        val deviceId = if (member.id == prefs.deviceId.hashCode()) {
            prefs.deviceId
        } else {
            "p" + member.id
        }
        return MemberEntity(
            roomId = roomId,
            deviceId = deviceId,
            name = member.name,
            avatarColor = member.avatar,
            isHost = member.isHost,
            online = member.online,
            lastSeenAt = System.currentTimeMillis(),
        )
    }

    private fun messageFor(code: Int): String = when (code) {
        1 -> "房间人满了（最多 6 台）"
        2 -> "口令不对，再试一次"
        3 -> "找不到这个房间了"
        4 -> "版本不一致，请升级应用"
        else -> "加入失败，请重试"
    }

    companion object {
        const val SCAN_WINDOW_MS = 12_000L
        const val PRIVATE_RETRY_MS = 1_500L
        const val PRIVATE_MAX_ATTEMPTS = 3
        const val MAX_RECONNECT_ATTEMPTS = 20
    }
}
