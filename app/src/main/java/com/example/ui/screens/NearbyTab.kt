package com.example.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothConnected
import androidx.compose.material.icons.filled.BluetoothDisabled
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.bluetooth.BluetoothRadioState
import com.example.bluetooth.ConnectionState
import com.example.bluetooth.DiscoveredBluetoothDevice
import com.example.ui.components.BluetoothRadarPulse
import com.example.ui.components.PeerAvatar
import com.example.ui.viewmodel.HomeUiState
import kotlin.math.absoluteValue

@Composable
fun NearbyTab(
    uiState: HomeUiState,
    onRequestPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onRefreshPaired: () -> Unit,
    onConnectAndChat: (DiscoveredBluetoothDevice) -> Unit,
    onDisconnect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            BluetoothControlHeroCard(
                uiState = uiState,
                onRequestPermissions = onRequestPermissions,
                onRequestEnableBluetooth = onRequestEnableBluetooth,
                onMakeDiscoverable = onMakeDiscoverable,
                onStartScan = onStartScan,
                onStopScan = onStopScan
            )
        }

        if (uiState.radioState == BluetoothRadioState.READY) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Paired Devices (${uiState.pairedDevices.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    FilledTonalButton(
                        onClick = onRefreshPaired,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("refresh_paired_button")
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh paired devices",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Refresh", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            if (uiState.pairedDevices.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No paired devices yet. Scan below or pair via Android Bluetooth settings to connect directly.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(
                    items = uiState.pairedDevices,
                    key = { "paired_${it.address}" }
                ) { device ->
                    val connState = uiState.connectionStates[device.address] ?: ConnectionState.DISCONNECTED
                    BluetoothDeviceCard(
                        device = device,
                        connectionState = connState,
                        onConnectAndChat = { onConnectAndChat(device) },
                        onDisconnect = { onDisconnect(device.address) }
                    )
                }
            }

            item {
                Text(
                    text = if (uiState.isScanning) {
                        "Scanning Nearby Phones…"
                    } else {
                        "Nearby Discovered (${uiState.discoveredDevices.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            if (uiState.discoveredDevices.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_radar_1797059466727),
                                contentDescription = "Nearby Bluetooth radar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .widthIn(max = 240.dp)
                                    .height(150.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (uiState.isScanning) {
                                    "Listening for nearby Bluetooth radios…"
                                } else {
                                    "Tap Scan Nearby to discover phones around you"
                                },
                                style = MaterialTheme.typography.titleSmall
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Both phones should install NearChat and make sure Bluetooth is enabled and discoverable.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(
                    items = uiState.discoveredDevices,
                    key = { "disc_${it.address}" }
                ) { device ->
                    val connState = uiState.connectionStates[device.address] ?: ConnectionState.DISCONNECTED
                    BluetoothDeviceCard(
                        device = device,
                        connectionState = connState,
                        onConnectAndChat = { onConnectAndChat(device) },
                        onDisconnect = { onDisconnect(device.address) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BluetoothControlHeroCard(
    uiState: HomeUiState,
    onRequestPermissions: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onMakeDiscoverable: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BluetoothRadarPulse(
                        isScanning = uiState.isScanning,
                        modifier = Modifier.fillMaxSize()
                    )
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = when (uiState.radioState) {
                                    BluetoothRadioState.READY ->
                                        if (uiState.isScanning) Icons.Default.BluetoothSearching else Icons.Default.Bluetooth
                                    BluetoothRadioState.DISABLED, BluetoothRadioState.UNAVAILABLE ->
                                        Icons.Default.BluetoothDisabled
                                    BluetoothRadioState.NO_PERMISSION ->
                                        Icons.Default.Security
                                },
                                contentDescription = "Bluetooth radio status",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when (uiState.radioState) {
                            BluetoothRadioState.READY ->
                                if (uiState.isListening) "Ready • Listening (RFCOMM)" else "Bluetooth Active"
                            BluetoothRadioState.DISABLED -> "Bluetooth is Turned Off"
                            BluetoothRadioState.NO_PERMISSION -> "Nearby Permission Needed"
                            BluetoothRadioState.UNAVAILABLE -> "Bluetooth Hardware Unavailable"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = when (uiState.radioState) {
                            BluetoothRadioState.READY ->
                                "Visible as \"${uiState.preferences.displayName}\" (${uiState.localBluetoothName})"
                            BluetoothRadioState.DISABLED ->
                                "Enable Bluetooth to discover nearby phones and send photos & videos."
                            BluetoothRadioState.NO_PERMISSION ->
                                "Grant Nearby Devices permission so NearChat can scan and connect."
                            BluetoothRadioState.UNAVAILABLE ->
                                "This device/emulator does not expose a Bluetooth adapter. You can still browse saved chats."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            when (uiState.radioState) {
                BluetoothRadioState.NO_PERMISSION -> {
                    Button(
                        onClick = onRequestPermissions,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("grant_bt_permission_button")
                    ) {
                        Icon(Icons.Default.Security, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.grant_bluetooth_permissions))
                    }
                }
                BluetoothRadioState.DISABLED -> {
                    Button(
                        onClick = onRequestEnableBluetooth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("enable_bt_button")
                    ) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.enable_bluetooth))
                    }
                }
                BluetoothRadioState.READY -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = if (uiState.isScanning) onStopScan else onStartScan,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("scan_nearby_button")
                        ) {
                            Icon(Icons.Default.Radar, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (uiState.isScanning) "Stop Scan" else "Scan Nearby")
                        }
                        OutlinedButton(
                            onClick = onMakeDiscoverable,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("make_discoverable_button")
                        ) {
                            Icon(Icons.Default.Visibility, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Discoverable")
                        }
                    }
                }
                BluetoothRadioState.UNAVAILABLE -> Unit
            }
        }
    }
}

@Composable
private fun BluetoothDeviceCard(
    device: DiscoveredBluetoothDevice,
    connectionState: ConnectionState,
    onConnectAndChat: () -> Unit,
    onDisconnect: () -> Unit
) {
    val colorIdx = device.address.hashCode().absoluteValue % 6
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("bt_device_${device.address}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = device.name,
                colorIndex = colorIdx,
                connectionState = connectionState,
                size = 46.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = device.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(device.address)
                        if (device.rssi != null) {
                            append(" • ${device.rssi} dBm")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            when (connectionState) {
                ConnectionState.CONNECTED -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilledTonalButton(
                            onClick = onConnectAndChat,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Default.ChatBubble,
                                contentDescription = "Open chat",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Chat")
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Icon(
                                Icons.Default.BluetoothConnected,
                                contentDescription = "Disconnect",
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
                ConnectionState.CONNECTING -> {
                    OutlinedButton(
                        onClick = onConnectAndChat,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text("Connecting…")
                    }
                }
                ConnectionState.DISCONNECTED -> {
                    Button(
                        onClick = onConnectAndChat,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Text("Connect")
                    }
                }
            }
        }
    }
}
