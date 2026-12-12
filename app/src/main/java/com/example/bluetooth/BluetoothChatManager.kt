package com.example.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothServerSocket
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.example.data.local.ChatDao
import com.example.data.local.MessageEntity
import com.example.data.local.MessageStatus
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.UserPreferencesRepository
import com.example.data.media.MediaStorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.absoluteValue

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED
}

enum class BluetoothRadioState {
    UNAVAILABLE,
    DISABLED,
    NO_PERMISSION,
    READY
}

data class DiscoveredBluetoothDevice(
    val address: String,
    val name: String,
    val isPaired: Boolean,
    val rssi: Short? = null
)

class BluetoothChatManager(
    private val context: Context,
    private val chatDao: ChatDao,
    private val mediaStorage: MediaStorageManager,
    private val prefsRepo: UserPreferencesRepository
) {
    companion object {
        private const val TAG = "BluetoothChatManager"
        private const val SERVICE_NAME = "NearChatRFCOMM"
        val APP_UUID: UUID = UUID.fromString("8f3b2c40-7a19-4c8d-9e12-6b5a4d3f2e10")
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    val isBluetoothHardwareAvailable: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH) &&
            bluetoothAdapter != null

    private val _radioState = MutableStateFlow(computeRadioState())
    val radioState: StateFlow<BluetoothRadioState> = _radioState.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<DiscoveredBluetoothDevice>>(emptyList())
    val pairedDevices: StateFlow<List<DiscoveredBluetoothDevice>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<DiscoveredBluetoothDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = _discoveredDevices.asStateFlow()

    private val _connectionStates = MutableStateFlow<Map<String, ConnectionState>>(emptyMap())
    val connectionStates: StateFlow<Map<String, ConnectionState>> = _connectionStates.asStateFlow()

    private val _typingPeers = MutableStateFlow<Set<String>>(emptySet())
    val typingPeers: StateFlow<Set<String>> = _typingPeers.asStateFlow()

    private val _activeIncomingTransfers = MutableStateFlow<Map<String, Float>>(emptyMap())
    val activeIncomingTransfers: StateFlow<Map<String, Float>> = _activeIncomingTransfers.asStateFlow()

    private val _statusEvents = MutableStateFlow<String?>(null)
    val statusEvents: StateFlow<String?> = _statusEvents.asStateFlow()

    private val activeSessions = ConcurrentHashMap<String, PeerSession>()
    private var serverJob: Job? = null
    private var serverSocket: BluetoothServerSocket? = null
    private var activeChatPeerAddress: String? = null
    private var receiverRegistered = false

    private val discoveryReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    refreshState()
                    if (bluetoothAdapter?.state == BluetoothAdapter.STATE_ON) {
                        ensureServerListening()
                    } else if (bluetoothAdapter?.state == BluetoothAdapter.STATE_OFF) {
                        stopServer()
                        closeAllSessions()
                    }
                }
                BluetoothDevice.ACTION_FOUND -> {
                    if (!BluetoothPermissions.hasConnectPermission(ctx)) return
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    val rssi = if (intent.hasExtra(BluetoothDevice.EXTRA_RSSI)) {
                        intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                            .takeIf { it != Short.MIN_VALUE }
                    } else null

                    device?.let { d ->
                        val addr = d.address ?: return@let
                        val name = runCatching { d.name }.getOrNull()?.takeIf { it.isNotBlank() }
                            ?: "Bluetooth Device"
                        val bonded = runCatching {
                            d.bondState == BluetoothDevice.BOND_BONDED
                        }.getOrDefault(false)
                        val item = DiscoveredBluetoothDevice(
                            address = addr,
                            name = name,
                            isPaired = bonded,
                            rssi = rssi
                        )
                        _discoveredDevices.update { current ->
                            (current.filterNot { it.address == addr } + item)
                                .sortedWith(compareByDescending<DiscoveredBluetoothDevice> { it.isPaired }.thenBy { it.name })
                        }
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanning.value = true
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
            }
        }
    }

    init {
        registerReceiverIfNeeded()
        refreshState()
    }

    fun setActiveChatPeer(address: String?) {
        activeChatPeerAddress = address
        if (address != null) {
            scope.launch {
                sendReadReceipts(address)
            }
        }
    }

    fun clearStatusEvent() {
        _statusEvents.value = null
    }

    @SuppressLint("MissingPermission")
    fun getLocalDeviceName(): String {
        if (!isBluetoothHardwareAvailable || !BluetoothPermissions.hasConnectPermission(context)) {
            return Build.MODEL ?: "This Device"
        }
        return runCatching { bluetoothAdapter?.name }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: Build.MODEL
            ?: "This Device"
    }

    fun refreshState() {
        _radioState.value = computeRadioState()
        refreshPairedDevices()
        if (_radioState.value == BluetoothRadioState.READY) {
            ensureServerListening()
        }
    }

    private fun computeRadioState(): BluetoothRadioState {
        if (!isBluetoothHardwareAvailable) return BluetoothRadioState.UNAVAILABLE
        if (!BluetoothPermissions.hasAllPermissions(context)) return BluetoothRadioState.NO_PERMISSION
        return if (bluetoothAdapter?.isEnabled == true) {
            BluetoothRadioState.READY
        } else {
            BluetoothRadioState.DISABLED
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        if (_radioState.value != BluetoothRadioState.READY &&
            !(isBluetoothHardwareAvailable && bluetoothAdapter?.isEnabled == true && BluetoothPermissions.hasConnectPermission(context))
        ) {
            _pairedDevices.value = emptyList()
            return
        }
        val bonded = runCatching { bluetoothAdapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _pairedDevices.value = bonded.map { device ->
            val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                ?: device.address
            DiscoveredBluetoothDevice(
                address = device.address,
                name = name,
                isPaired = true
            )
        }.sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        refreshState()
        val adapter = bluetoothAdapter ?: return
        if (!BluetoothPermissions.hasScanPermission(context) || !adapter.isEnabled) {
            _statusEvents.value = "Enable Bluetooth and grant Nearby Devices permission to scan."
            return
        }
        runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            _discoveredDevices.value = emptyList()
            val started = adapter.startDiscovery()
            _isScanning.value = started
            if (!started) {
                _statusEvents.value = "Could not start Bluetooth discovery on this device."
            }
        }.onFailure {
            _isScanning.value = false
            _statusEvents.value = "Bluetooth scan failed: ${it.localizedMessage ?: "unknown error"}"
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        if (!BluetoothPermissions.hasScanPermission(context)) return
        runCatching {
            if (bluetoothAdapter?.isDiscovering == true) {
                bluetoothAdapter.cancelDiscovery()
            }
        }
        _isScanning.value = false
    }

    @SuppressLint("MissingPermission")
    fun ensureServerListening() {
        val adapter = bluetoothAdapter ?: return
        if (!adapter.isEnabled || !BluetoothPermissions.hasConnectPermission(context)) return
        if (serverJob?.isActive == true) return

        serverJob = scope.launch {
            while (adapter.isEnabled && BluetoothPermissions.hasConnectPermission(context)) {
                try {
                    val server = adapter.listenUsingRfcommWithServiceRecord(SERVICE_NAME, APP_UUID)
                    serverSocket = server
                    _isListening.value = true
                    while (true) {
                        val socket = server.accept() ?: break
                        val autoAccept = prefsRepo.preferencesFlow.first().autoAcceptIncoming
                        if (!autoAccept) {
                            runCatching { socket.close() }
                            continue
                        }
                        launch {
                            handleConnectedSocket(socket, isOutgoingInitiator = false)
                        }
                    }
                } catch (e: IOException) {
                    Log.d(TAG, "Server socket stopped/restarting: ${e.message}")
                    _isListening.value = false
                    break
                } finally {
                    runCatching { serverSocket?.close() }
                    serverSocket = null
                }
            }
            _isListening.value = false
        }
    }

    fun stopServer() {
        serverJob?.cancel()
        serverJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        _isListening.value = false
    }

    @SuppressLint("MissingPermission")
    fun connectToDevice(address: String, fallbackName: String? = null) {
        val adapter = bluetoothAdapter
        if (adapter == null || !adapter.isEnabled || !BluetoothPermissions.hasConnectPermission(context)) {
            _statusEvents.value = "Turn on Bluetooth and grant Nearby permissions first."
            return
        }
        val currentState = _connectionStates.value[address]
        if (currentState == ConnectionState.CONNECTED || currentState == ConnectionState.CONNECTING) {
            return
        }

        scope.launch {
            setConnectionState(address, ConnectionState.CONNECTING)
            runCatching {
                ensurePeerExists(address, fallbackName ?: address)
                if (BluetoothPermissions.hasScanPermission(context) && adapter.isDiscovering) {
                    adapter.cancelDiscovery()
                }
                val device = adapter.getRemoteDevice(address)
                val socket = device.createRfcommSocketToServiceRecord(APP_UUID)
                socket.connect()
                handleConnectedSocket(socket, isOutgoingInitiator = true)
            }.onFailure { err ->
                Log.w(TAG, "Failed to connect to $address: ${err.message}")
                setConnectionState(address, ConnectionState.DISCONNECTED)
                _statusEvents.value =
                    "Couldn't connect to ${fallbackName ?: address}. Make sure NearChat is open on that phone."
            }
        }
    }

    fun disconnectDevice(address: String) {
        activeSessions.remove(address)?.close()
        setConnectionState(address, ConnectionState.DISCONNECTED)
    }

    suspend fun ensurePeerExists(address: String, displayName: String): PeerEntity {
        val existing = chatDao.getPeer(address)
        if (existing != null) return existing
        val colorIdx = (address.hashCode().absoluteValue) % 6
        val peer = PeerEntity(
            address = address,
            displayName = displayName.ifBlank { address },
            avatarColorIndex = colorIdx,
            lastSeenTimestamp = System.currentTimeMillis()
        )
        chatDao.upsertPeer(peer)
        return peer
    }

    @SuppressLint("MissingPermission")
    private suspend fun handleConnectedSocket(
        socket: BluetoothSocket,
        isOutgoingInitiator: Boolean
    ) {
        val device = socket.remoteDevice
        val address = device.address
        val remoteName = runCatching {
            if (BluetoothPermissions.hasConnectPermission(context)) device.name else null
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: address

        ensurePeerExists(address, remoteName)

        activeSessions.remove(address)?.close()
        val session = PeerSession(
            address = address,
            socket = socket,
            input = DataInputStream(BufferedInputStream(socket.inputStream, 32 * 1024)),
            output = DataOutputStream(BufferedOutputStream(socket.outputStream, 32 * 1024))
        )
        activeSessions[address] = session
        setConnectionState(address, ConnectionState.CONNECTED)

        // Send Hello handshake
        val profile = prefsRepo.preferencesFlow.first()
        session.send {
            BluetoothProtocol.writeHello(it, profile.displayName, profile.aboutStatus)
        }

        // Flush any queued messages waiting for this peer
        flushQueuedMessages(address)
        if (activeChatPeerAddress == address) {
            sendReadReceipts(address)
        }

        // Read loop
        try {
            while (true) {
                val frame = BluetoothProtocol.readNextFrameHeader(session.input)
                when (frame) {
                    is BluetoothProtocol.Frame.Hello -> {
                        chatDao.updatePeerProfile(
                            address = address,
                            displayName = frame.displayName,
                            aboutStatus = frame.aboutStatus.ifBlank { "Available on NearChat Bluetooth" },
                            seenAt = System.currentTimeMillis()
                        )
                    }
                    is BluetoothProtocol.Frame.TextMessage -> {
                        val incoming = MessageEntity(
                            id = frame.id,
                            peerAddress = address,
                            isOutgoing = false,
                            type = MessageType.TEXT,
                            textBody = frame.body,
                            status = if (activeChatPeerAddress == address) MessageStatus.READ else MessageStatus.DELIVERED,
                            transferProgress = 1f,
                            replyToId = frame.replyToId,
                            replyToPreview = frame.replyToPreview,
                            timestamp = frame.timestamp
                        )
                        chatDao.upsertMessage(incoming)
                        chatDao.updatePeerLastMessage(
                            address = address,
                            preview = frame.body,
                            type = MessageType.TEXT,
                            timestamp = frame.timestamp,
                            unreadDelta = if (activeChatPeerAddress == address) 0 else 1
                        )
                        _typingPeers.update { it - address }
                        session.send {
                            BluetoothProtocol.writeAck(
                                it,
                                frame.id,
                                isRead = activeChatPeerAddress == address
                            )
                        }
                    }
                    is BluetoothProtocol.Frame.MediaHeader -> {
                        val destFile = mediaStorage.createIncomingMediaFile(
                            fileName = frame.fileName,
                            type = frame.mediaType
                        )
                        val placeholder = MessageEntity(
                            id = frame.id,
                            peerAddress = address,
                            isOutgoing = false,
                            type = frame.mediaType,
                            textBody = frame.caption,
                            mediaLocalPath = destFile.absolutePath,
                            mediaMimeType = frame.mimeType,
                            mediaFileName = frame.fileName,
                            mediaSizeBytes = frame.totalBytes,
                            mediaDurationMs = frame.durationMs,
                            status = MessageStatus.TRANSFERRING,
                            transferProgress = 0f,
                            replyToId = frame.replyToId,
                            replyToPreview = frame.replyToPreview,
                            timestamp = frame.timestamp
                        )
                        chatDao.upsertMessage(placeholder)

                        BluetoothProtocol.readMediaPayloadToFile(
                            input = session.input,
                            destination = destFile,
                            totalBytes = frame.totalBytes
                        ) { progress ->
                            _activeIncomingTransfers.update { it + (frame.id to progress) }
                        }
                        _activeIncomingTransfers.update { it - frame.id }

                        val thumbPath = if (frame.mediaType == MessageType.VIDEO) {
                            mediaStorage.extractVideoMetadata(destFile).first?.absolutePath
                        } else {
                            destFile.absolutePath
                        }
                        val isActive = activeChatPeerAddress == address
                        val completed = placeholder.copy(
                            thumbnailLocalPath = thumbPath,
                            status = if (isActive) MessageStatus.READ else MessageStatus.DELIVERED,
                            transferProgress = 1f
                        )
                        chatDao.upsertMessage(completed)

                        val previewText = when (frame.mediaType) {
                            MessageType.IMAGE -> if (frame.caption.isNotBlank()) "📷 ${frame.caption}" else "📷 Photo"
                            MessageType.VIDEO -> if (frame.caption.isNotBlank()) "🎬 ${frame.caption}" else "🎬 Video"
                            MessageType.TEXT -> frame.caption
                        }
                        chatDao.updatePeerLastMessage(
                            address = address,
                            preview = previewText,
                            type = frame.mediaType,
                            timestamp = frame.timestamp,
                            unreadDelta = if (isActive) 0 else 1
                        )
                        session.send {
                            BluetoothProtocol.writeAck(it, frame.id, isRead = isActive)
                        }
                    }
                    is BluetoothProtocol.Frame.Ack -> {
                        val newStatus = if (frame.isRead) MessageStatus.READ else MessageStatus.DELIVERED
                        val current = chatDao.getMessageById(frame.messageId)
                        if (current != null && !(current.status == MessageStatus.READ && newStatus == MessageStatus.DELIVERED)) {
                            chatDao.updateMessageStatus(frame.messageId, newStatus, 1f)
                        }
                    }
                    is BluetoothProtocol.Frame.Typing -> {
                        _typingPeers.update { current ->
                            if (frame.isTyping) current + address else current - address
                        }
                    }
                    is BluetoothProtocol.Frame.Reaction -> {
                        chatDao.updateReaction(frame.messageId, frame.emoji)
                    }
                }
            }
        } catch (e: IOException) {
            Log.d(TAG, "Connection closed for $address: ${e.message}")
        } finally {
            _typingPeers.update { it - address }
            if (activeSessions[address] == session) {
                activeSessions.remove(address)
                setConnectionState(address, ConnectionState.DISCONNECTED)
            }
            session.close()
        }
    }

    fun sendTextMessage(
        peerAddress: String,
        body: String,
        replyToId: String? = null,
        replyToPreview: String? = null
    ) {
        val trimmed = body.trim()
        if (trimmed.isEmpty()) return
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        scope.launch {
            val session = activeSessions[peerAddress]
            val msg = MessageEntity(
                id = id,
                peerAddress = peerAddress,
                isOutgoing = true,
                type = MessageType.TEXT,
                textBody = trimmed,
                status = if (session != null) MessageStatus.TRANSFERRING else MessageStatus.QUEUED,
                transferProgress = 1f,
                replyToId = replyToId,
                replyToPreview = replyToPreview,
                timestamp = now
            )
            chatDao.upsertMessage(msg)
            chatDao.updatePeerLastMessage(
                address = peerAddress,
                preview = trimmed,
                type = MessageType.TEXT,
                timestamp = now,
                unreadDelta = 0
            )
            if (session != null) {
                sendTextOverSession(session, msg)
            }
        }
    }

    fun sendPreparedMedia(
        peerAddress: String,
        type: MessageType,
        localFile: File,
        thumbnailFile: File?,
        fileName: String,
        mimeType: String,
        sizeBytes: Long,
        durationMs: Long,
        caption: String,
        replyToId: String? = null,
        replyToPreview: String? = null
    ) {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        scope.launch {
            val session = activeSessions[peerAddress]
            val msg = MessageEntity(
                id = id,
                peerAddress = peerAddress,
                isOutgoing = true,
                type = type,
                textBody = caption.trim(),
                mediaLocalPath = localFile.absolutePath,
                thumbnailLocalPath = thumbnailFile?.absolutePath,
                mediaMimeType = mimeType,
                mediaFileName = fileName,
                mediaSizeBytes = sizeBytes,
                mediaDurationMs = durationMs,
                status = if (session != null) MessageStatus.TRANSFERRING else MessageStatus.QUEUED,
                transferProgress = if (session != null) 0f else 1f,
                replyToId = replyToId,
                replyToPreview = replyToPreview,
                timestamp = now
            )
            chatDao.upsertMessage(msg)
            val preview = when (type) {
                MessageType.IMAGE -> if (caption.isNotBlank()) "📷 $caption" else "📷 Photo"
                MessageType.VIDEO -> if (caption.isNotBlank()) "🎬 $caption" else "🎬 Video"
                MessageType.TEXT -> caption
            }
            chatDao.updatePeerLastMessage(
                address = peerAddress,
                preview = preview,
                type = type,
                timestamp = now,
                unreadDelta = 0
            )
            if (session != null) {
                sendMediaOverSession(session, msg, localFile)
            }
        }
    }

    fun retryQueuedOrFailedMessages(peerAddress: String) {
        scope.launch {
            flushQueuedMessages(peerAddress)
        }
    }

    private suspend fun flushQueuedMessages(peerAddress: String) {
        val session = activeSessions[peerAddress] ?: return
        val queued = chatDao.getQueuedOutgoingMessages(peerAddress)
        for (msg in queued) {
            when (msg.type) {
                MessageType.TEXT -> sendTextOverSession(session, msg)
                MessageType.IMAGE, MessageType.VIDEO -> {
                    val file = msg.mediaLocalPath?.let { File(it) }
                    if (file != null && file.exists()) {
                        sendMediaOverSession(session, msg, file)
                    } else {
                        chatDao.updateMessageStatus(msg.id, MessageStatus.FAILED, 0f)
                    }
                }
            }
        }
    }

    private suspend fun sendTextOverSession(session: PeerSession, msg: MessageEntity) {
        val ok = session.send { out ->
            BluetoothProtocol.writeText(
                out = out,
                id = msg.id,
                timestamp = msg.timestamp,
                body = msg.textBody,
                replyToId = msg.replyToId,
                replyToPreview = msg.replyToPreview
            )
        }
        chatDao.updateMessageStatus(
            msg.id,
            if (ok) MessageStatus.SENT else MessageStatus.QUEUED,
            1f
        )
    }

    private suspend fun sendMediaOverSession(
        session: PeerSession,
        msg: MessageEntity,
        file: File
    ) {
        var lastEmitted = -0.1f
        val ok = session.send { out ->
            val header = BluetoothProtocol.Frame.MediaHeader(
                id = msg.id,
                timestamp = msg.timestamp,
                mediaType = msg.type,
                fileName = msg.mediaFileName ?: file.name,
                mimeType = msg.mediaMimeType ?: "application/octet-stream",
                totalBytes = file.length(),
                durationMs = msg.mediaDurationMs,
                caption = msg.textBody,
                replyToId = msg.replyToId,
                replyToPreview = msg.replyToPreview
            )
            BluetoothProtocol.writeMediaFile(out, header, file) { progress ->
                if (progress - lastEmitted >= 0.05f || progress >= 1f) {
                    lastEmitted = progress
                    scope.launch {
                        chatDao.updateMessageStatus(msg.id, MessageStatus.TRANSFERRING, progress)
                    }
                }
            }
        }
        chatDao.updateMessageStatus(
            msg.id,
            if (ok) MessageStatus.SENT else MessageStatus.FAILED,
            if (ok) 1f else 0f
        )
    }

    suspend fun sendReadReceipts(peerAddress: String) {
        val unreadIds = chatDao.getUnreadIncomingMessageIds(peerAddress)
        chatDao.clearUnreadCount(peerAddress)
        chatDao.markAllIncomingRead(peerAddress)
        val session = activeSessions[peerAddress] ?: return
        unreadIds.forEach { msgId ->
            session.send { BluetoothProtocol.writeAck(it, msgId, isRead = true) }
        }
    }

    fun sendTypingIndicator(peerAddress: String, isTyping: Boolean) {
        val session = activeSessions[peerAddress] ?: return
        scope.launch {
            session.send { BluetoothProtocol.writeTyping(it, isTyping) }
        }
    }

    fun sendReaction(peerAddress: String, messageId: String, emoji: String?) {
        scope.launch {
            chatDao.updateReaction(messageId, emoji)
            activeSessions[peerAddress]?.send {
                BluetoothProtocol.writeReaction(it, messageId, emoji)
            }
        }
    }

    private fun setConnectionState(address: String, state: ConnectionState) {
        _connectionStates.update { it + (address to state) }
    }

    private fun closeAllSessions() {
        activeSessions.values.forEach { it.close() }
        activeSessions.clear()
        _connectionStates.value = emptyMap()
        _typingPeers.value = emptySet()
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(discoveryReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(discoveryReceiver, filter)
        }
        receiverRegistered = true
    }

    private class PeerSession(
        val address: String,
        private val socket: BluetoothSocket,
        val input: DataInputStream,
        private val output: DataOutputStream
    ) {
        private val writeMutex = Mutex()

        suspend fun send(block: (DataOutputStream) -> Unit): Boolean {
            return writeMutex.withLock {
                try {
                    block(output)
                    true
                } catch (e: IOException) {
                    Log.w(TAG, "Write error to $address: ${e.message}")
                    false
                }
            }
        }

        fun close() {
            runCatching { input.close() }
            runCatching { output.close() }
            runCatching { socket.close() }
        }
    }
}
