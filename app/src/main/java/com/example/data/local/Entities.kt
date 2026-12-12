package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MessageType {
    TEXT,
    IMAGE,
    VIDEO
}

enum class MessageStatus {
    QUEUED,
    TRANSFERRING,
    SENT,
    DELIVERED,
    READ,
    FAILED
}

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey val address: String,
    val displayName: String,
    val customAlias: String? = null,
    val aboutStatus: String = "Available on NearChat Bluetooth",
    val avatarColorIndex: Int = 0,
    val lastMessagePreview: String = "",
    val lastMessageType: MessageType = MessageType.TEXT,
    val lastMessageTimestamp: Long = 0L,
    val unreadCount: Int = 0,
    val isPinned: Boolean = false,
    val lastSeenTimestamp: Long = 0L
) {
    val effectiveName: String
        get() = customAlias?.takeIf { it.isNotBlank() } ?: displayName.ifBlank { address }
}

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = PeerEntity::class,
            parentColumns = ["address"],
            childColumns = ["peerAddress"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["peerAddress", "timestamp"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val peerAddress: String,
    val isOutgoing: Boolean,
    val type: MessageType,
    val textBody: String = "",
    val mediaLocalPath: String? = null,
    val thumbnailLocalPath: String? = null,
    val mediaMimeType: String? = null,
    val mediaFileName: String? = null,
    val mediaSizeBytes: Long = 0L,
    val mediaDurationMs: Long = 0L,
    val status: MessageStatus = MessageStatus.QUEUED,
    val transferProgress: Float = 1f,
    val replyToId: String? = null,
    val replyToPreview: String? = null,
    val reactionEmoji: String? = null,
    val timestamp: Long = System.currentTimeMillis()
)
