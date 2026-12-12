package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.bluetooth.BluetoothRadioState
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredBluetoothDevice
import com.example.data.local.MessageType
import com.example.data.local.PeerEntity
import com.example.data.local.PhotoQuality
import com.example.data.local.ThemeMode
import com.example.data.local.UserProfilePreferences
import com.example.data.repository.ChatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ChatFilter(val label: String) {
    ALL("All"),
    UNREAD("Unread"),
    CONNECTED("Connected"),
    MEDIA("Media")
}

data class HomeUiState(
    val peers: List<PeerEntity> = emptyList(),
    val searchQuery: String = "",
    val activeFilter: ChatFilter = ChatFilter.ALL,
    val radioState: BluetoothRadioState = BluetoothRadioState.UNAVAILABLE,
    val isListening: Boolean = false,
    val isScanning: Boolean = false,
    val pairedDevices: List<DiscoveredBluetoothDevice> = emptyList(),
    val discoveredDevices: List<DiscoveredBluetoothDevice> = emptyList(),
    val connectionStates: Map<String, ConnectionState> = emptyMap(),
    val typingPeers: Set<String> = emptySet(),
    val preferences: UserProfilePreferences = UserProfilePreferences(
        displayName = "NearChat User",
        aboutStatus = "Hey there! I am using NearChat Bluetooth.",
        avatarColorIndex = 0,
        autoAcceptIncoming = true,
        photoQuality = PhotoQuality.BALANCED,
        themeMode = ThemeMode.SYSTEM,
        wallpaperPatternEnabled = true
    ),
    val localBluetoothName: String = "",
    val mediaStorageBytes: Long = 0L,
    val statusEvent: String? = null
)

class MainViewModel(private val repository: ChatRepository) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val activeFilter = MutableStateFlow(ChatFilter.ALL)
    private val mediaStorageBytes = MutableStateFlow(repository.getMediaStorageBytes())

    private val filterInputs = combine(
        repository.allPeers,
        searchQuery,
        activeFilter,
        repository.connectionStates
    ) { peers, query, filter, connections ->
        val filtered = peers.filter { peer ->
            val matchesQuery = query.isBlank() ||
                peer.effectiveName.contains(query, ignoreCase = true) ||
                peer.address.contains(query, ignoreCase = true) ||
                peer.lastMessagePreview.contains(query, ignoreCase = true)

            val matchesFilter = when (filter) {
                ChatFilter.ALL -> true
                ChatFilter.UNREAD -> peer.unreadCount > 0
                ChatFilter.CONNECTED -> connections[peer.address] == ConnectionState.CONNECTED
                ChatFilter.MEDIA -> peer.lastMessageType == MessageType.IMAGE ||
                    peer.lastMessageType == MessageType.VIDEO
            }
            matchesQuery && matchesFilter
        }
        Triple(filtered, query, filter)
    }

    private val bluetoothInputs = combine(
        repository.radioState,
        repository.isListening,
        repository.isScanning,
        repository.pairedDevices,
        repository.discoveredDevices
    ) { radio, listening, scanning, paired, discovered ->
        BluetoothSnapshot(radio, listening, scanning, paired, discovered)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        filterInputs,
        bluetoothInputs,
        repository.connectionStates,
        repository.typingPeers,
        repository.preferences,
        mediaStorageBytes,
        repository.statusEvents
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val filteredTriple = values[0] as Triple<List<PeerEntity>, String, ChatFilter>
        val bt = values[1] as BluetoothSnapshot
        @Suppress("UNCHECKED_CAST")
        val connStates = values[2] as Map<String, ConnectionState>
        @Suppress("UNCHECKED_CAST")
        val typing = values[3] as Set<String>
        val prefs = values[4] as UserProfilePreferences
        val storage = values[5] as Long
        val statusEvent = values[6] as String?

        HomeUiState(
            peers = filteredTriple.first,
            searchQuery = filteredTriple.second,
            activeFilter = filteredTriple.third,
            radioState = bt.radioState,
            isListening = bt.isListening,
            isScanning = bt.isScanning,
            pairedDevices = bt.pairedDevices,
            discoveredDevices = bt.discoveredDevices,
            connectionStates = connStates,
            typingPeers = typing,
            preferences = prefs,
            localBluetoothName = repository.getLocalDeviceName(),
            mediaStorageBytes = storage,
            statusEvent = statusEvent
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = HomeUiState()
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onFilterSelected(filter: ChatFilter) {
        activeFilter.value = filter
    }

    fun refreshBluetoothState() {
        repository.refreshBluetoothState()
        refreshStorageBytes()
    }

    fun startDiscovery() = repository.startScan()

    fun stopDiscovery() = repository.stopScan()

    fun clearStatusEvent() = repository.clearStatusEvent()

    fun connectAndPreparePeer(
        address: String,
        displayName: String,
        onReadyToOpen: (String) -> Unit
    ) {
        viewModelScope.launch {
            repository.openOrCreatePeer(address, displayName)
            repository.connectToPeer(address, displayName)
            onReadyToOpen(address)
        }
    }

    fun disconnectPeer(address: String) = repository.disconnectPeer(address)

    fun togglePin(peer: PeerEntity) {
        viewModelScope.launch { repository.togglePin(peer) }
    }

    fun renamePeer(address: String, alias: String) {
        viewModelScope.launch { repository.renamePeerAlias(address, alias) }
    }

    fun clearChat(address: String) {
        viewModelScope.launch {
            repository.clearChat(address)
            refreshStorageBytes()
        }
    }

    fun deleteChat(address: String) {
        viewModelScope.launch {
            repository.deleteChat(address)
            refreshStorageBytes()
        }
    }

    fun updateDisplayName(name: String) {
        viewModelScope.launch { repository.updateDisplayName(name) }
    }

    fun updateAboutStatus(status: String) {
        viewModelScope.launch { repository.updateAboutStatus(status) }
    }

    fun updateAvatarColor(index: Int) {
        viewModelScope.launch { repository.updateAvatarColor(index) }
    }

    fun updateAutoAccept(enabled: Boolean) {
        viewModelScope.launch { repository.updateAutoAccept(enabled) }
    }

    fun updatePhotoQuality(quality: PhotoQuality) {
        viewModelScope.launch { repository.updatePhotoQuality(quality) }
    }

    fun updateThemeMode(mode: ThemeMode) {
        viewModelScope.launch { repository.updateThemeMode(mode) }
    }

    fun updateWallpaperPattern(enabled: Boolean) {
        viewModelScope.launch { repository.updateWallpaperPattern(enabled) }
    }

    fun refreshStorageBytes() {
        mediaStorageBytes.value = repository.getMediaStorageBytes()
    }

    fun clearMediaCache() {
        repository.clearMediaCache()
        refreshStorageBytes()
    }

    private data class BluetoothSnapshot(
        val radioState: BluetoothRadioState,
        val isListening: Boolean,
        val isScanning: Boolean,
        val pairedDevices: List<DiscoveredBluetoothDevice>,
        val discoveredDevices: List<DiscoveredBluetoothDevice>
    )

    class Factory(private val repository: ChatRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(repository) as T
        }
    }
}
