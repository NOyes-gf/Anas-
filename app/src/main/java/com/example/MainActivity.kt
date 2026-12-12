package com.example

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.bluetooth.BluetoothPermissions
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HomeShell
import com.example.ui.screens.HomeTab
import com.example.ui.screens.MediaGalleryScreen
import com.example.ui.theme.NearChatTheme
import com.example.ui.viewmodel.ChatViewModel
import com.example.ui.viewmodel.MainViewModel
import kotlinx.serialization.Serializable

@Serializable
data object HomeRoute

@Serializable
data class ChatRoute(val peerAddress: String)

@Serializable
data class MediaGalleryRoute(val peerAddress: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as NearChatApp
        setContent {
            NearChatRoot(app.container)
        }
    }
}

@Composable
fun NearChatRoot(container: AppContainer) {
    val context = LocalContext.current
    val mainViewModel: MainViewModel = viewModel(
        factory = MainViewModel.Factory(container.chatRepository)
    )
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(HomeTab.CHATS) }
    var selectedExpandedPeer by rememberSaveable { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        mainViewModel.refreshBluetoothState()
    }

    val enableBluetoothLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        mainViewModel.refreshBluetoothState()
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        mainViewModel.refreshBluetoothState()
    }

    LaunchedEffect(uiState.statusEvent) {
        uiState.statusEvent?.let { msg ->
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            mainViewModel.clearStatusEvent()
        }
    }

    NearChatTheme(themeMode = uiState.preferences.themeMode) {
        val navController = rememberNavController()

        NavHost(
            navController = navController,
            startDestination = HomeRoute
        ) {
            composable<HomeRoute> {
                LaunchedEffect(Unit) {
                    mainViewModel.refreshBluetoothState()
                }

                HomeShell(
                    uiState = uiState,
                    currentTab = currentTab,
                    selectedPeerAddress = selectedExpandedPeer,
                    onSelectTab = { currentTab = it },
                    onSearchChange = mainViewModel::onSearchQueryChange,
                    onFilterSelect = mainViewModel::onFilterSelected,
                    onOpenChat = { peer ->
                        selectedExpandedPeer = peer.address
                        navController.navigate(ChatRoute(peer.address))
                    },
                    onTogglePin = mainViewModel::togglePin,
                    onRenamePeer = mainViewModel::renamePeer,
                    onClearChat = mainViewModel::clearChat,
                    onDeleteChat = { addr ->
                        if (selectedExpandedPeer == addr) selectedExpandedPeer = null
                        mainViewModel.deleteChat(addr)
                    },
                    onRequestPermissions = {
                        permissionLauncher.launch(BluetoothPermissions.requiredPermissions())
                    },
                    onRequestEnableBluetooth = {
                        runCatching {
                            enableBluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }.onFailure {
                            Toast.makeText(
                                context,
                                "Unable to open Bluetooth toggle on this device.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onMakeDiscoverable = {
                        runCatching {
                            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
                            }
                            discoverableLauncher.launch(intent)
                        }.onFailure {
                            Toast.makeText(
                                context,
                                "Unable to enable Bluetooth discoverable mode.",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    },
                    onStartScan = mainViewModel::startDiscovery,
                    onStopScan = mainViewModel::stopDiscovery,
                    onRefreshPaired = mainViewModel::refreshBluetoothState,
                    onConnectAndChat = { device ->
                        mainViewModel.connectAndPreparePeer(
                            address = device.address,
                            displayName = device.name
                        ) { addr ->
                            selectedExpandedPeer = addr
                            navController.navigate(ChatRoute(addr))
                        }
                    },
                    onDisconnect = mainViewModel::disconnectPeer,
                    onUpdateDisplayName = mainViewModel::updateDisplayName,
                    onUpdateAboutStatus = mainViewModel::updateAboutStatus,
                    onUpdateAvatarColor = mainViewModel::updateAvatarColor,
                    onUpdateAutoAccept = mainViewModel::updateAutoAccept,
                    onUpdatePhotoQuality = mainViewModel::updatePhotoQuality,
                    onUpdateThemeMode = mainViewModel::updateThemeMode,
                    onUpdateWallpaperPattern = mainViewModel::updateWallpaperPattern,
                    onClearMediaCache = mainViewModel::clearMediaCache,
                    expandedDetailPane = {
                        val activeAddr = selectedExpandedPeer
                        if (activeAddr == null) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        Icons.Default.Chat,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f),
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Text(
                                        text = "Select a Bluetooth chat",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        } else {
                            val chatVm: ChatViewModel = viewModel(
                                key = "expanded_$activeAddr",
                                factory = ChatViewModel.Factory(activeAddr, container.chatRepository)
                            )
                            val chatState by chatVm.uiState.collectAsStateWithLifecycle()
                            ChatScreen(
                                uiState = chatState,
                                showBackButton = false,
                                onBack = { selectedExpandedPeer = null },
                                onOpenGallery = {
                                    navController.navigate(MediaGalleryRoute(activeAddr))
                                },
                                onConnect = chatVm::connectPeer,
                                onDisconnect = chatVm::disconnectPeer,
                                onRetryQueued = chatVm::retryQueuedMessages,
                                onDraftChange = chatVm::onDraftChanged,
                                onSendText = chatVm::sendText,
                                onPickMediaResult = chatVm::preparePickedMedia,
                                onCreateCameraUri = chatVm::createCameraOutputUri,
                                onConfirmSendMedia = chatVm::confirmSendPendingMedia,
                                onCancelPendingMedia = chatVm::cancelPendingMedia,
                                onSetReply = chatVm::setReplyTarget,
                                onSendReaction = chatVm::sendReaction,
                                onDeleteMessage = chatVm::deleteMessage,
                                onClearChat = chatVm::clearChat,
                                onClearError = chatVm::clearError
                            )
                        }
                    }
                )
            }

            composable<ChatRoute> { backStackEntry ->
                val route: ChatRoute = backStackEntry.toRoute()
                val chatVm: ChatViewModel = viewModel(
                    key = route.peerAddress,
                    factory = ChatViewModel.Factory(route.peerAddress, container.chatRepository)
                )
                val chatState by chatVm.uiState.collectAsStateWithLifecycle()

                ChatScreen(
                    uiState = chatState,
                    showBackButton = true,
                    onBack = { navController.popBackStack() },
                    onOpenGallery = {
                        navController.navigate(MediaGalleryRoute(route.peerAddress))
                    },
                    onConnect = chatVm::connectPeer,
                    onDisconnect = chatVm::disconnectPeer,
                    onRetryQueued = chatVm::retryQueuedMessages,
                    onDraftChange = chatVm::onDraftChanged,
                    onSendText = chatVm::sendText,
                    onPickMediaResult = chatVm::preparePickedMedia,
                    onCreateCameraUri = chatVm::createCameraOutputUri,
                    onConfirmSendMedia = chatVm::confirmSendPendingMedia,
                    onCancelPendingMedia = chatVm::cancelPendingMedia,
                    onSetReply = chatVm::setReplyTarget,
                    onSendReaction = chatVm::sendReaction,
                    onDeleteMessage = chatVm::deleteMessage,
                    onClearChat = chatVm::clearChat,
                    onClearError = chatVm::clearError
                )
            }

            composable<MediaGalleryRoute> { backStackEntry ->
                val route: MediaGalleryRoute = backStackEntry.toRoute()
                val chatVm: ChatViewModel = viewModel(
                    key = "gallery_${route.peerAddress}",
                    factory = ChatViewModel.Factory(route.peerAddress, container.chatRepository)
                )
                val chatState by chatVm.uiState.collectAsStateWithLifecycle()

                MediaGalleryScreen(
                    peerName = chatState.peer?.effectiveName ?: route.peerAddress,
                    mediaMessages = chatState.mediaMessages,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
