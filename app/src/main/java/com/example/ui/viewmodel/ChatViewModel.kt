package com.example.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.bluetooth.ConnectionState
import com.example.data.local.MessageEntity
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.PhotoQuality
import com.example.data.local.ThemeMode
import com.example.data.local.UserProfilePreferences
import com.example.data.media.PreparedMedia
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class ChatUiState(
    val peer: PeerEntity? = null,
    val messages: List<MessageEntity> = emptyList(),
    val mediaMessages: List<MessageEntity> = emptyList(),
    val connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    val isPeerTyping: Boolean = false,
    val incomingTransferProgress: Map<String, Float> = emptyMap(),
    val preferences: UserProfilePreferences = UserProfilePreferences(
        displayName = "NearChat User",
        aboutStatus = "",
        avatarColorIndex = 0,
        autoAcceptIncoming = true,
        photoQuality = PhotoQuality.BALANCED,
        themeMode = ThemeMode.SYSTEM,
        wallpaperPatternEnabled = true
    ),
    val replyTarget: MessageEntity? = null,
    val pendingMedia: PreparedMedia? = null,
    val isPreparingMedia: Boolean = false,
    val errorMessage: String? = null
)

class ChatViewModel(
    private val peerAddress: String,
    private val repository: ChatRepository
) : ViewModel() {

    private val replyTarget = MutableStateFlow<MessageEntity?>(null)
    private val pendingMedia = MutableStateFlow<PreparedMedia?>(null)
    private val isPreparingMedia = MutableStateFlow(false)
    private val errorMessage = MutableStateFlow<String?>(null)

    private var typingStopJob: Job? = null
    private var currentlyTyping = false

    init {
        repository.setActiveChatPeer(peerAddress)
    }

    override fun onCleared() {
        super.onCleared()
        if (currentlyTyping) {
            repository.sendTyping(peerAddress, false)
        }
        repository.setActiveChatPeer(null)
    }

    private val draftExtras = combine(
        replyTarget,
        pendingMedia,
        isPreparingMedia,
        errorMessage
    ) { reply, media, preparing, err ->
        DraftExtras(reply, media, preparing, err)
    }

    val uiState: StateFlow<ChatUiState> = combine(
        repository.observePeer(peerAddress),
        repository.observeMessages(peerAddress),
        repository.observeMediaMessages(peerAddress),
        repository.connectionStates,
        repository.typingPeers,
        repository.activeIncomingTransfers,
        repository.preferences,
        draftExtras
    ) { values ->
        val peer = values[0] as PeerEntity?
        @Suppress("UNCHECKED_CAST")
        val messages = values[1] as List<MessageEntity>
        @Suppress("UNCHECKED_CAST")
        val media = values[2] as List<MessageEntity>
        @Suppress("UNCHECKED_CAST")
        val connStates = values[3] as Map<String, ConnectionState>
        @Suppress("UNCHECKED_CAST")
        val typingPeers = values[4] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val incomingTransfers = values[5] as Map<String, Float>
        val prefs = values[6] as UserProfilePreferences
        val extras = values[7] as DraftExtras

        ChatUiState(
            peer = peer,
            messages = messages,
            mediaMessages = media,
            connectionState = connStates[peerAddress] ?: ConnectionState.DISCONNECTED,
            isPeerTyping = peerAddress in typingPeers,
            incomingTransferProgress = incomingTransfers,
            preferences = prefs,
            replyTarget = extras.reply,
            pendingMedia = extras.pendingMedia,
            isPreparingMedia = extras.isPreparing,
            errorMessage = extras.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = ChatUiState()
    )

    fun connectPeer() {
        val name = uiState.value.peer?.effectiveName
        repository.connectToPeer(peerAddress, name)
    }

    fun disconnectPeer() {
        repository.disconnectPeer(peerAddress)
    }

    fun retryQueuedMessages() {
        repository.retryQueuedMessages(peerAddress)
    }

    fun onDraftChanged(text: String) {
        if (text.isNotEmpty()) {
            if (!currentlyTyping) {
                currentlyTyping = true
                repository.sendTyping(peerAddress, true)
            }
            typingStopJob?.cancel()
            typingStopJob = viewModelScope.launch {
                delay(2000L)
                currentlyTyping = false
                repository.sendTyping(peerAddress, false)
            }
        } else if (currentlyTyping) {
            typingStopJob?.cancel()
            currentlyTyping = false
            repository.sendTyping(peerAddress, false)
        }
    }

    fun sendText(text: String) {
        val reply = replyTarget.value
        val replyPreview = reply?.let { formatReplyPreview(it) }
        repository.sendText(
            peerAddress = peerAddress,
            body = text,
            replyToId = reply?.id,
            replyToPreview = replyPreview
        )
        replyTarget.value = null
        if (currentlyTyping) {
            typingStopJob?.cancel()
            currentlyTyping = false
            repository.sendTyping(peerAddress, false)
        }
    }

    fun preparePickedMedia(uri: Uri, forcedType: MessageType? = null) {
        viewModelScope.launch {
            isPreparingMedia.value = true
            runCatching {
                repository.prepareMediaForPreview(uri, forcedType)
            }.onSuccess { prepared ->
                pendingMedia.value = prepared
            }.onFailure { err ->
                errorMessage.value = "Could not load selected media: ${err.localizedMessage ?: "error"}"
            }
            isPreparingMedia.value = false
        }
    }

    fun confirmSendPendingMedia(caption: String) {
        val media = pendingMedia.value ?: return
        val reply = replyTarget.value
        val replyPreview = reply?.let { formatReplyPreview(it) }
        repository.sendPreparedMedia(
            peerAddress = peerAddress,
            prepared = media,
            caption = caption,
            replyToId = reply?.id,
            replyToPreview = replyPreview
        )
        pendingMedia.value = null
        replyTarget.value = null
    }

    fun cancelPendingMedia() {
        pendingMedia.value?.let { prepared ->
            runCatching { prepared.localFile.delete() }
            runCatching {
                if (prepared.thumbnailFile != prepared.localFile) {
                    prepared.thumbnailFile?.delete()
                }
            }
        }
        pendingMedia.value = null
    }

    fun createCameraOutputUri(): Pair<Uri, File> = repository.createCameraOutputUri()

    fun setReplyTarget(message: MessageEntity?) {
        replyTarget.value = message
    }

    fun sendReaction(messageId: String, emoji: String?) {
        repository.sendReaction(peerAddress, messageId, emoji)
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch { repository.deleteMessage(messageId) }
    }

    fun clearChat() {
        viewModelScope.launch { repository.clearChat(peerAddress) }
    }

    fun clearError() {
        errorMessage.value = null
    }

    private fun formatReplyPreview(message: MessageEntity): String {
        return when (message.type) {
            MessageType.TEXT -> message.textBody.take(80)
            MessageType.IMAGE -> if (message.textBody.isNotBlank()) "📷 ${message.textBody.take(60)}" else "📷 Photo"
            MessageType.VIDEO -> if (message.textBody.isNotBlank()) "🎬 ${message.textBody.take(60)}" else "🎬 Video"
        }
    }

    private data class DraftExtras(
        val reply: MessageEntity?,
        val pendingMedia: PreparedMedia?,
        val isPreparing: Boolean,
        val error: String?
    )

    class Factory(
        private val peerAddress: String,
        private val repository: ChatRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ChatViewModel(peerAddress, repository) as T
        }
    }
}
