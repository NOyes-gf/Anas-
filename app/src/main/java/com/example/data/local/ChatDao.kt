package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatDao {
    @Query(
        "SELECT * FROM peers ORDER BY isPinned DESC, lastMessageTimestamp DESC, displayName ASC"
    )
    fun observeAllPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE address = :address LIMIT 1")
    fun observePeer(address: String): Flow<PeerEntity?>

    @Query("SELECT * FROM peers WHERE address = :address LIMIT 1")
    suspend fun getPeer(address: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: PeerEntity)

    @Query(
        """
        UPDATE peers 
        SET displayName = :displayName, 
            aboutStatus = :aboutStatus,
            lastSeenTimestamp = :seenAt 
        WHERE address = :address
        """
    )
    suspend fun updatePeerProfile(
        address: String,
        displayName: String,
        aboutStatus: String,
        seenAt: Long
    )

    @Query("UPDATE peers SET isPinned = :pinned WHERE address = :address")
    suspend fun setPeerPinned(address: String, pinned: Boolean)

    @Query("UPDATE peers SET customAlias = :alias WHERE address = :address")
    suspend fun setPeerAlias(address: String, alias: String?)

    @Query("UPDATE peers SET unreadCount = 0 WHERE address = :address")
    suspend fun clearUnreadCount(address: String)

    @Query(
        """
        UPDATE peers 
        SET lastMessagePreview = :preview,
            lastMessageType = :type,
            lastMessageTimestamp = :timestamp,
            unreadCount = unreadCount + :unreadDelta
        WHERE address = :address
        """
    )
    suspend fun updatePeerLastMessage(
        address: String,
        preview: String,
        type: MessageType,
        timestamp: Long,
        unreadDelta: Int
    )

    @Query("DELETE FROM peers WHERE address = :address")
    suspend fun deletePeer(address: String)

    @Query("SELECT * FROM messages WHERE peerAddress = :peerAddress ORDER BY timestamp ASC")
    fun observeMessagesForPeer(peerAddress: String): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT * FROM messages 
        WHERE peerAddress = :peerAddress AND (type = 'IMAGE' OR type = 'VIDEO') 
        ORDER BY timestamp DESC
        """
    )
    fun observeMediaForPeer(peerAddress: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE id = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): MessageEntity?

    @Query(
        """
        SELECT * FROM messages 
        WHERE peerAddress = :peerAddress AND isOutgoing = 1 AND (status = 'QUEUED' OR status = 'FAILED')
        ORDER BY timestamp ASC
        """
    )
    suspend fun getQueuedOutgoingMessages(peerAddress: String): List<MessageEntity>

    @Query(
        """
        SELECT id FROM messages 
        WHERE peerAddress = :peerAddress AND isOutgoing = 0 AND status != 'READ'
        """
    )
    suspend fun getUnreadIncomingMessageIds(peerAddress: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMessage(message: MessageEntity)

    @Query(
        "UPDATE messages SET status = :status, transferProgress = :progress WHERE id = :messageId"
    )
    suspend fun updateMessageStatus(
        messageId: String,
        status: MessageStatus,
        progress: Float = 1f
    )

    @Query("UPDATE messages SET reactionEmoji = :emoji WHERE id = :messageId")
    suspend fun updateReaction(messageId: String, emoji: String?)

    @Query("UPDATE messages SET status = 'READ' WHERE peerAddress = :peerAddress AND isOutgoing = 0")
    suspend fun markAllIncomingRead(peerAddress: String)

    @Query("DELETE FROM messages WHERE id = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM messages WHERE peerAddress = :peerAddress")
    suspend fun clearMessagesForPeer(peerAddress: String)

    @Query("SELECT COUNT(*) FROM messages WHERE mediaLocalPath IS NOT NULL")
    suspend fun getMediaMessageCount(): Int
}
