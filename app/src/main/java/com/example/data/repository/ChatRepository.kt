package com.example.data.repository

import android.net.Uri
import com.example.bluetooth.BluetoothChatManager
import com.example.bluetooth.BluetoothRadioState
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredBluetoothDevice
import com.example.data.local.ChatDao
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.PhotoQuality
import com.example.data.local.ThemeMode
import com.example.data.local.UserPreferencesRepository
import com.example.data.local.UserProfilePreferences
import com.example.data.media.MediaStorageManager
import com.example.data.media.PreparedMedia
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import java.io.File

class ChatRepository(
    private val chatDao: ChatDao,
    private val bluetoothManager: BluetoothChatManager,
    private val mediaStorage: MediaStorageManager,
    private val prefsRepository: UserPreferencesRepository
) {
    val allPeers: Flow<List<PeerEntity>> = chatDao.observeAllPeers()
    val preferences: Flow<UserProfilePreferences> = prefsRepository.preferencesFlow

    val radioState: StateFlow<BluetoothRadioState> = bluetoothManager.radioState
    val isListening: StateFlow<Boolean> = bluetoothManager.isListening
    val isScanning: StateFlow<Boolean> = bluetoothManager.isScanning
    val pairedDevices: StateFlow<List<DiscoveredBluetoothDevice>> = bluetoothManager.pairedDevices
    val discoveredDevices: StateFlow<List<DiscoveredBluetoothDevice>> = bluetoothManager.discoveredDevices
    val connectionStates: StateFlow<Map<String, ConnectionState>> = bluetoothManager.connectionStates
    val typingPeers: StateFlow<Set<String>> = bluetoothManager.typingPeers
    val activeIncomingTransfers: StateFlow<Map<String, Float>> = bluetoothManager.activeIncomingTransfers
    val statusEvents: StateFlow<String?> = bluetoothManager.statusEvents

    val isBluetoothHardwareAvailable: Boolean
        get() = bluetoothManager.isBluetoothHardwareAvailable

    fun getLocalDeviceName(): String = bluetoothManager.getLocalDeviceName()

    fun observePeer(address: String): Flow<PeerEntity?> = chatDao.observePeer(address)

    fun observeMessages(peerAddress: String): Flow<List<MessageEntity>> =
        chatDao.observeMessagesForPeer(peerAddress)

    fun observeMediaMessages(peerAddress: String): Flow<List<MessageEntity>> =
        chatDao.observeMediaForPeer(peerAddress)

    fun refreshBluetoothState() = bluetoothManager.refreshState()

    fun startScan() = bluetoothManager.startDiscovery()

    fun stopScan() = bluetoothManager.stopDiscovery()

    fun clearStatusEvent() = bluetoothManager.clearStatusEvent()

    fun connectToPeer(address: String, fallbackName: String? = null) =
        bluetoothManager.connectToDevice(address, fallbackName)

    fun disconnectPeer(address: String) = bluetoothManager.disconnectDevice(address)

    suspend fun openOrCreatePeer(address: String, displayName: String): PeerEntity =
        bluetoothManager.ensurePeerExists(address, displayName)

    fun setActiveChatPeer(address: String?) = bluetoothManager.setActiveChatPeer(address)

    fun sendText(
        peerAddress: String,
        body: String,
        replyToId: String? = null,
        replyToPreview: String? = null
    ) = bluetoothManager.sendTextMessage(peerAddress, body, replyToId, replyToPreview)

    suspend fun prepareMediaForPreview(uri: Uri, forcedType: MessageType? = null): PreparedMedia {
        val quality = prefsRepository.preferencesFlow.first().photoQuality
        return mediaStorage.preparePickedMedia(uri, quality, forcedType)
    }

    fun sendPreparedMedia(
        peerAddress: String,
        prepared: PreparedMedia,
        caption: String,
        replyToId: String? = null,
        replyToPreview: String? = null
    ) {
        bluetoothManager.sendPreparedMedia(
            peerAddress = peerAddress,
            type = prepared.type,
            localFile = prepared.localFile,
            thumbnailFile = prepared.thumbnailFile,
            fileName = prepared.fileName,
            mimeType = prepared.mimeType,
            sizeBytes = prepared.sizeBytes,
            durationMs = prepared.durationMs,
            caption = caption,
            replyToId = replyToId,
            replyToPreview = replyToPreview
        )
    }

    fun createCameraOutputUri(): Pair<Uri, File> = mediaStorage.createCameraOutputUri()

    fun retryQueuedMessages(peerAddress: String) = bluetoothManager.retryQueuedOrFailedMessages(peerAddress)

    fun sendTyping(peerAddress: String, isTyping: Boolean) =
        bluetoothManager.sendTypingIndicator(peerAddress, isTyping)

    fun sendReaction(peerAddress: String, messageId: String, emoji: String?) =
        bluetoothManager.sendReaction(peerAddress, messageId, emoji)

    suspend fun togglePin(peer: PeerEntity) {
        chatDao.setPeerPinned(peer.address, !peer.isPinned)
    }

    suspend fun renamePeerAlias(address: String, alias: String?) {
        chatDao.setPeerAlias(address, alias?.trim()?.ifBlank { null })
    }

    suspend fun clearChat(address: String) {
        chatDao.clearMessagesForPeer(address)
        chatDao.updatePeerLastMessage(address, "", MessageType.TEXT, 0L, 0)
    }

    suspend fun deleteChat(address: String) {
        chatDao.deletePeer(address)
    }

    suspend fun deleteMessage(messageId: String) {
        chatDao.deleteMessageById(messageId)
    }

    suspend fun updateDisplayName(name: String) = prefsRepository.updateDisplayName(name)
    suspend fun updateAboutStatus(status: String) = prefsRepository.updateAboutStatus(status)
    suspend fun updateAvatarColor(index: Int) = prefsRepository.updateAvatarColorIndex(index)
    suspend fun updateAutoAccept(enabled: Boolean) = prefsRepository.updateAutoAcceptIncoming(enabled)
    suspend fun updatePhotoQuality(quality: PhotoQuality) = prefsRepository.updatePhotoQuality(quality)
    suspend fun updateThemeMode(mode: ThemeMode) = prefsRepository.updateThemeMode(mode)
    suspend fun updateWallpaperPattern(enabled: Boolean) = prefsRepository.updateWallpaperPatternEnabled(enabled)

    fun getMediaStorageBytes(): Long = mediaStorage.getTotalStorageBytes()
    fun clearMediaCache() = mediaStorage.clearAllMediaCache()
}
