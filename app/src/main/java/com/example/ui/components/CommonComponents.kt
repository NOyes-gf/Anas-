package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.bluetooth.ConnectionState
import com.example.data.local.MessageStatus
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.LocalNearChatColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun PeerAvatar(
    name: String,
    colorIndex: Int,
    connectionState: ConnectionState = ConnectionState.DISCONNECTED,
    size: Dp = 48.dp,
    showStatusDot: Boolean = true,
    modifier: Modifier = Modifier
) {
    val bg = AvatarPalette[colorIndex.mod(AvatarPalette.size)]
    val initials = name.trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .mapNotNull { it.firstOrNull()?.uppercaseChar() }
        .joinToString("")
        .ifBlank { "BT" }

    val extendedColors = LocalNearChatColors.current

    Box(modifier = modifier.size(size)) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = initials,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.36f).sp
            )
        }

        if (showStatusDot && connectionState != ConnectionState.DISCONNECTED) {
            val dotColor = if (connectionState == ConnectionState.CONNECTED) {
                extendedColors.onlineDot
            } else {
                extendedColors.connectingDot
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .size(size * 0.3f)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun MessageStatusTicks(
    status: MessageStatus,
    tintDefault: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier: Modifier = Modifier
) {
    val extendedColors = LocalNearChatColors.current
    when (status) {
        MessageStatus.QUEUED -> Icon(
            imageVector = Icons.Default.Schedule,
            contentDescription = "Queued for Bluetooth",
            tint = tintDefault,
            modifier = modifier.size(14.dp)
        )
        MessageStatus.TRANSFERRING -> CircularProgressIndicator(
            strokeWidth = 1.5.dp,
            color = MaterialTheme.colorScheme.primary,
            modifier = modifier.size(12.dp)
        )
        MessageStatus.SENT -> Icon(
            imageVector = Icons.Default.Check,
            contentDescription = "Sent",
            tint = tintDefault,
            modifier = modifier.size(15.dp)
        )
        MessageStatus.DELIVERED -> Icon(
            imageVector = Icons.Default.DoneAll,
            contentDescription = "Delivered over Bluetooth",
            tint = tintDefault,
            modifier = modifier.size(16.dp)
        )
        MessageStatus.READ -> Icon(
            imageVector = Icons.Default.DoneAll,
            contentDescription = "Read",
            tint = extendedColors.readTick,
            modifier = modifier.size(16.dp)
        )
        MessageStatus.FAILED -> Icon(
            imageVector = Icons.Default.ErrorOutline,
            contentDescription = "Transfer failed",
            tint = MaterialTheme.colorScheme.error,
            modifier = modifier.size(15.dp)
        )
    }
}

@Composable
fun ChatWallpaperCanvas(
    patternEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val extended = LocalNearChatColors.current
    val canvasColor = extended.chatCanvas
    val motifColor = extended.wallpaperMotif.copy(alpha = 0.055f)

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = canvasColor)
        if (!patternEnabled) return@Canvas

        val stepX = 78.dp.toPx()
        val stepY = 78.dp.toPx()
        var row = 0
        var y = 24.dp.toPx()
        while (y < size.height + stepY) {
            var x = if (row % 2 == 0) 20.dp.toPx() else 58.dp.toPx()
            var col = 0
            while (x < size.width + stepX) {
                when ((row + col) % 4) {
                    0 -> {
                        // Subtle chat bubble motif
                        drawCircle(
                            color = motifColor,
                            radius = 10.dp.toPx(),
                            center = Offset(x, y),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    1 -> {
                        // Subtle Bluetooth pulse arcs
                        drawArc(
                            color = motifColor,
                            startAngle = -45f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(x - 10.dp.toPx(), y - 10.dp.toPx()),
                            size = androidx.compose.ui.geometry.Size(20.dp.toPx(), 20.dp.toPx()),
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                    2 -> {
                        // Small diamond
                        val r = 6.dp.toPx()
                        drawLine(motifColor, Offset(x, y - r), Offset(x + r, y), 1.4.dp.toPx())
                        drawLine(motifColor, Offset(x + r, y), Offset(x, y + r), 1.4.dp.toPx())
                        drawLine(motifColor, Offset(x, y + r), Offset(x - r, y), 1.4.dp.toPx())
                        drawLine(motifColor, Offset(x - r, y), Offset(x, y - r), 1.4.dp.toPx())
                    }
                    else -> {
                        drawCircle(
                            color = motifColor,
                            radius = 3.dp.toPx(),
                            center = Offset(x, y)
                        )
                    }
                }
                x += stepX
                col++
            }
            y += stepY
            row++
        }
    }
}

@Composable
fun BluetoothRadarPulse(
    isScanning: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val transition = rememberInfiniteTransition(label = "radar")
    val progress by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_wave"
    )

    Canvas(modifier = modifier) {
        val maxR = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        if (isScanning) {
            for (i in 0..2) {
                val p = (progress + i * 0.33f) % 1f
                drawCircle(
                    color = primary.copy(alpha = (1f - p) * 0.35f),
                    radius = maxR * p,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        } else {
            drawCircle(
                color = primary.copy(alpha = 0.16f),
                radius = maxR * 0.85f,
                center = center,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

object Formatters {
    private val timeFormat = SimpleDateFormat("h:mm a", Locale.getDefault())
    private val dayFormat = SimpleDateFormat("EEE", Locale.getDefault())
    private val dateFormat = SimpleDateFormat("MMM d", Locale.getDefault())
    private val fullDateFormat = SimpleDateFormat("MMMM d, yyyy", Locale.getDefault())

    fun formatMessageTime(timestamp: Long): String {
        if (timestamp <= 0L) return ""
        return timeFormat.format(Date(timestamp))
    }

    fun formatConversationDate(timestamp: Long): String {
        if (timestamp <= 0L) return ""
        val cal = Calendar.getInstance()
        val now = Calendar.getInstance()
        cal.timeInMillis = timestamp
        return when {
            cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) ->
                timeFormat.format(Date(timestamp))
            cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) == 1 ->
                "Yesterday"
            now.timeInMillis - timestamp < 7L * 24 * 3600 * 1000 ->
                dayFormat.format(Date(timestamp))
            else -> dateFormat.format(Date(timestamp))
        }
    }

    fun formatDateDivider(timestamp: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        val now = Calendar.getInstance()
        return when {
            cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR) -> "Today"
            cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
                now.get(Calendar.DAY_OF_YEAR) - cal.get(Calendar.DAY_OF_YEAR) == 1 -> "Yesterday"
            else -> fullDateFormat.format(Date(timestamp))
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.1f MB", mb)
    }

    fun formatDuration(durationMs: Long): String {
        val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", min, sec)
    }
}
