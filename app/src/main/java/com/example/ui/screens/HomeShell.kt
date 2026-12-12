package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bluetooth.BluetoothRadioState
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredBluetoothDevice
import com.example.data.local.PeerEntity
import com.example.data.local.PhotoQuality
import com.example.data.local.ThemeMode
import com.example.ui.theme.LocalNearChatColors
import com.example.ui.viewmodel.ChatFilter
import com.example.ui.viewmodel.HomeUiState

enum class HomeTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    CHATS(R.string.nav_chats, Icons.Filled.Chat, Icons.Outlined.Chat),
    NEARBY(R.string.nav_nearby, Icons.Filled.Radar, Icons.Outlined.Radar),
    PROFILE(R.string.nav_profile, Icons.Filled.Person, Icons.Outlined.Person)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeShell(
    uiState: HomeUiState,
    currentTab: HomeTab,
    selectedPeerAddress: String?,
    onSelectTab: (HomeTab) -> Unit,
    onSearchChange: (String) -> Unit,
    onFilterSelect: (ChatFilter) -> Unit,
    onOpenChat: (PeerEntity) -> Unit,
    onTogglePin: (PeerEntity) -> Unit,
    onRenamePeer: (String, String) -> Unit,
    onClearChat: (String) -> Unit,
    onDeleteChat: (String) -> Unit,
    onRequestPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onRefreshPaired: () -> Unit,
    onConnectAndChat: (DiscoveredBluetoothDevice) -> Unit,
    onDisconnect: (String) -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onUpdateAboutStatus: (String) -> Unit,
    onUpdateAvatarColor: (Int) -> Unit,
    onUpdateAutoAccept: (Boolean) -> Unit,
    onUpdatePhotoQuality: (PhotoQuality) -> Unit,
    onUpdateThemeMode: (ThemeMode) -> Unit,
    onUpdateWallpaperPattern: (Boolean) -> Unit,
    onClearMediaCache: () -> Unit,
    expandedDetailPane: @Composable (() -> Unit)? = null
) {
    val totalUnread = uiState.peers.sumOf { it.unreadCount }
    val connectedCount = uiState.connectionStates.values.count { it == ConnectionState.CONNECTED }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isMediumOrExpanded = maxWidth >= 600.dp
        val isExpanded = maxWidth >= 840.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.headlineSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            BluetoothStatusPill(
                                radioState = uiState.radioState,
                                isListening = uiState.isListening,
                                connectedCount = connectedCount
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (!isMediumOrExpanded) {
                    NavigationBar {
                        HomeTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { onSelectTab(tab) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadCount = if (tab == HomeTab.CHATS) totalUnread else 0
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            },
            floatingActionButton = {
                if (currentTab == HomeTab.CHATS) {
                    FloatingActionButton(
                        onClick = { onSelectTab(HomeTab.NEARBY) },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.testTag("fab_new_bluetooth_chat")
                    ) {
                        Icon(
                            Icons.Default.BluetoothSearching,
                            contentDescription = "New Bluetooth chat"
                        )
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isMediumOrExpanded) {
                    NavigationRail {
                        HomeTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { onSelectTab(tab) },
                                icon = {
                                    TabIconWithBadge(
                                        tab = tab,
                                        selected = selected,
                                        unreadCount = if (tab == HomeTab.CHATS) totalUnread else 0
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                }

                val listPaneModifier = if (isExpanded && currentTab == HomeTab.CHATS && expandedDetailPane != null) {
                    Modifier
                        .width(380.dp)
                        .fillMaxHeight()
                } else {
                    Modifier.fillMaxSize()
                }

                Box(modifier = listPaneModifier) {
                    when (currentTab) {
                        HomeTab.CHATS -> ChatsTab(
                            uiState = uiState,
                            selectedPeerAddress = if (isExpanded) selectedPeerAddress else null,
                            onSearchChange = onSearchChange,
                            onFilterSelect = onFilterSelect,
                            onOpenChat = onOpenChat,
                            onGoToNearby = { onSelectTab(HomeTab.NEARBY) },
                            onTogglePin = onTogglePin,
                            onRenamePeer = onRenamePeer,
                            onClearChat = onClearChat,
                            onDeleteChat = onDeleteChat
                        )
                        HomeTab.NEARBY -> NearbyTab(
                            uiState = uiState,
                            onRequestPermissions = onRequestPermissions,
                            onRequestEnableBluetooth = onRequestEnableBluetooth,
                            onMakeDiscoverable = onMakeDiscoverable,
                            onStartScan = onStartScan,
                            onStopScan = onStopScan,
                            onRefreshPaired = onRefreshPaired,
                            onConnectAndChat = onConnectAndChat,
                            onDisconnect = onDisconnect
                        )
                        HomeTab.PROFILE -> ProfileTab(
                            uiState = uiState,
                            onUpdateDisplayName = onUpdateDisplayName,
                            onUpdateAboutStatus = onUpdateAboutStatus,
                            onUpdateAvatarColor = onUpdateAvatarColor,
                            onUpdateAutoAccept = onUpdateAutoAccept,
                            onUpdatePhotoQuality = onUpdatePhotoQuality,
                            onUpdateThemeMode = onUpdateThemeMode,
                            onUpdateWallpaperPattern = onUpdateWallpaperPattern,
                            onClearMediaCache = onClearMediaCache
                        )
                    }
                }

                if (isExpanded && currentTab == HomeTab.CHATS && expandedDetailPane != null) {
                    VerticalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        expandedDetailPane()
                    }
                }
            }
        }
    }
}

@Composable
private fun TabIconWithBadge(
    tab: HomeTab,
    selected: Boolean,
    unreadCount: Int
) {
    val icon = if (selected) tab.selectedIcon else tab.unselectedIcon
    if (unreadCount > 0) {
        BadgedBox(
            badge = {
                Badge { Text(unreadCount.toString()) }
            }
        ) {
            Icon(icon, contentDescription = stringResource(tab.labelRes))
        }
    } else {
        Icon(icon, contentDescription = stringResource(tab.labelRes))
    }
}

@Composable
private fun BluetoothStatusPill(
    radioState: BluetoothRadioState,
    isListening: Boolean,
    connectedCount: Int
) {
    val extended = LocalNearChatColors.current
    val (label, dotColor) = when {
        connectedCount > 0 -> "$connectedCount Connected" to extended.onlineDot
        radioState == BluetoothRadioState.READY && isListening -> "Listening" to extended.onlineDot
        radioState == BluetoothRadioState.READY -> "BT Ready" to extended.onlineDot
        radioState == BluetoothRadioState.DISABLED -> "BT Off" to extended.connectingDot
        radioState == BluetoothRadioState.NO_PERMISSION -> "Permission" to extended.connectingDot
        else -> "No BT" to MaterialTheme.colorScheme.error
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
