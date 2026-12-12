package com.example.bluetooth

import com.example.data.local.MessageType
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

object BluetoothProtocol {
    const val MAGIC: Int = 0x4E434854 // "NCHT"
    const val VERSION: Byte = 1

    const val TYPE_HELLO: Byte = 1
    const val TYPE_TEXT: Byte = 2
    const val TYPE_MEDIA: Byte = 3
    const val TYPE_ACK: Byte = 4
    const val TYPE_TYPING: Byte = 5
    const val TYPE_REACTION: Byte = 6

    const val CHUNK_SIZE: Int = 16 * 1024

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = false
    }

    @Serializable
    private data class HelloPayload(val name: String = "Bluetooth Peer", val about: String = "")

    @Serializable
    private data class TextPayload(
        val id: String,
        val ts: Long,
        val body: String = "",
        val replyId: String? = null,
        val replyPreview: String? = null
    )

    @Serializable
    private data class MediaPayload(
        val id: String,
        val ts: Long,
        val mediaType: String = MessageType.IMAGE.name,
        val fileName: String = "media",
        val mimeType: String = "application/octet-stream",
        val totalBytes: Long = 0L,
        val durationMs: Long = 0L,
        val caption: String = "",
        val replyId: String? = null,
        val replyPreview: String? = null
    )

    @Serializable
    private data class AckPayload(val id: String, val read: Boolean = false)

    @Serializable
    private data class TypingPayload(val typing: Boolean = false)

    @Serializable
    private data class ReactionPayload(val id: String, val emoji: String? = null)

    sealed interface Frame {
        data class Hello(val displayName: String, val aboutStatus: String) : Frame
        data class TextMessage(
            val id: String,
            val timestamp: Long,
            val body: String,
            val replyToId: String?,
            val replyToPreview: String?
        ) : Frame

        data class MediaHeader(
            val id: String,
            val timestamp: Long,
            val mediaType: MessageType,
            val fileName: String,
            val mimeType: String,
            val totalBytes: Long,
            val durationMs: Long,
            val caption: String,
            val replyToId: String?,
            val replyToPreview: String?
        ) : Frame

        data class Ack(val messageId: String, val isRead: Boolean) : Frame
        data class Typing(val isTyping: Boolean) : Frame
        data class Reaction(val messageId: String, val emoji: String?) : Frame
    }

    fun writeHello(out: DataOutputStream, displayName: String, aboutStatus: String) {
        val payload = json.encodeToString(HelloPayload(name = displayName, about = aboutStatus))
        writeJsonPacket(out, TYPE_HELLO, payload)
    }

    fun writeText(
        out: DataOutputStream,
        id: String,
        timestamp: Long,
        body: String,
        replyToId: String?,
        replyToPreview: String?
    ) {
        val payload = json.encodeToString(
            TextPayload(
                id = id,
                ts = timestamp,
                body = body,
                replyId = replyToId?.takeIf { it.isNotBlank() },
                replyPreview = replyToPreview?.takeIf { it.isNotBlank() }
            )
        )
        writeJsonPacket(out, TYPE_TEXT, payload)
    }

    fun writeAck(out: DataOutputStream, messageId: String, isRead: Boolean) {
        val payload = json.encodeToString(AckPayload(id = messageId, read = isRead))
        writeJsonPacket(out, TYPE_ACK, payload)
    }

    fun writeTyping(out: DataOutputStream, isTyping: Boolean) {
        val payload = json.encodeToString(TypingPayload(typing = isTyping))
        writeJsonPacket(out, TYPE_TYPING, payload)
    }

    fun writeReaction(out: DataOutputStream, messageId: String, emoji: String?) {
        val payload = json.encodeToString(
            ReactionPayload(id = messageId, emoji = emoji?.takeIf { it.isNotBlank() })
        )
        writeJsonPacket(out, TYPE_REACTION, payload)
    }

    fun writeMediaFile(
        out: DataOutputStream,
        header: Frame.MediaHeader,
        file: File,
        onProgress: (Float) -> Unit
    ) {
        val headerJson = json.encodeToString(
            MediaPayload(
                id = header.id,
                ts = header.timestamp,
                mediaType = header.mediaType.name,
                fileName = header.fileName,
                mimeType = header.mimeType,
                totalBytes = header.totalBytes,
                durationMs = header.durationMs,
                caption = header.caption,
                replyId = header.replyToId?.takeIf { it.isNotBlank() },
                replyPreview = header.replyToPreview?.takeIf { it.isNotBlank() }
            )
        )

        val headerBytes = headerJson.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(MAGIC)
        out.writeByte(VERSION.toInt())
        out.writeByte(TYPE_MEDIA.toInt())
        out.writeInt(headerBytes.size)
        out.write(headerBytes)

        val buffer = ByteArray(CHUNK_SIZE)
        var sent = 0L
        val total = header.totalBytes.coerceAtLeast(1L)
        FileInputStream(file).use { fis ->
            while (true) {
                val read = fis.read(buffer)
                if (read <= 0) break
                out.write(buffer, 0, read)
                sent += read
                onProgress((sent.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
        }
        out.flush()
    }

    fun readNextFrameHeader(input: DataInputStream): Frame {
        val magic = input.readInt()
        if (magic != MAGIC) {
            throw IOException("Invalid NearChat frame header: 0x${magic.toString(16)}")
        }
        val version = input.readByte()
        if (version != VERSION) {
            throw IOException("Unsupported protocol version: $version")
        }
        val type = input.readByte()
        val jsonLength = input.readInt()
        if (jsonLength < 0 || jsonLength > 1024 * 1024) {
            throw IOException("Invalid metadata length: $jsonLength")
        }
        val jsonBytes = ByteArray(jsonLength)
        input.readFully(jsonBytes)
        val rawJson = String(jsonBytes, StandardCharsets.UTF_8)

        return when (type) {
            TYPE_HELLO -> {
                val p = json.decodeFromString<HelloPayload>(rawJson)
                Frame.Hello(displayName = p.name, aboutStatus = p.about)
            }
            TYPE_TEXT -> {
                val p = json.decodeFromString<TextPayload>(rawJson)
                Frame.TextMessage(
                    id = p.id,
                    timestamp = p.ts,
                    body = p.body,
                    replyToId = p.replyId,
                    replyToPreview = p.replyPreview
                )
            }
            TYPE_MEDIA -> {
                val p = json.decodeFromString<MediaPayload>(rawJson)
                Frame.MediaHeader(
                    id = p.id,
                    timestamp = p.ts,
                    mediaType = runCatching {
                        MessageType.valueOf(p.mediaType)
                    }.getOrDefault(MessageType.IMAGE),
                    fileName = p.fileName,
                    mimeType = p.mimeType,
                    totalBytes = p.totalBytes,
                    durationMs = p.durationMs,
                    caption = p.caption,
                    replyToId = p.replyId,
                    replyToPreview = p.replyPreview
                )
            }
            TYPE_ACK -> {
                val p = json.decodeFromString<AckPayload>(rawJson)
                Frame.Ack(messageId = p.id, isRead = p.read)
            }
            TYPE_TYPING -> {
                val p = json.decodeFromString<TypingPayload>(rawJson)
                Frame.Typing(isTyping = p.typing)
            }
            TYPE_REACTION -> {
                val p = json.decodeFromString<ReactionPayload>(rawJson)
                Frame.Reaction(messageId = p.id, emoji = p.emoji?.ifBlank { null })
            }
            else -> throw IOException("Unknown frame type: $type")
        }
    }

    fun readMediaPayloadToFile(
        input: DataInputStream,
        destination: File,
        totalBytes: Long,
        onProgress: (Float) -> Unit
    ) {
        if (totalBytes < 0 || totalBytes > 512L * 1024L * 1024L) {
            throw IOException("Unsupported media size: $totalBytes")
        }
        val buffer = ByteArray(CHUNK_SIZE)
        var remaining = totalBytes
        val safeTotal = totalBytes.coerceAtLeast(1L)
        var received = 0L
        FileOutputStream(destination).use { fos ->
            while (remaining > 0) {
                val toRead = minOf(buffer.size.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, toRead)
                if (read == -1) throw EOFException("Bluetooth stream ended before media completed")
                fos.write(buffer, 0, read)
                remaining -= read
                received += read
                onProgress((received.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f))
            }
            fos.flush()
        }
    }

    private fun writeJsonPacket(out: DataOutputStream, type: Byte, payloadJson: String) {
        val bytes = payloadJson.toByteArray(StandardCharsets.UTF_8)
        out.writeInt(MAGIC)
        out.writeByte(VERSION.toInt())
        out.writeByte(type.toInt())
        out.writeInt(bytes.size)
        out.write(bytes)
        out.flush()
    }
}
