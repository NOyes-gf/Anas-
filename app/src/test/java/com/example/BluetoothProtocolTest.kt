package com.example

import com.example.bluetooth.BluetoothProtocol
import com.example.data.local.MessageType
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

class BluetoothProtocolTest {

    @Test
    fun `round trip hello text ack typing and reaction frames`() {
        val baos = ByteArrayOutputStream()
        val out = DataOutputStream(baos)

        BluetoothProtocol.writeHello(out, "Pixel 9", "Online via BT")
        BluetoothProtocol.writeText(out, "m1", 123456L, "Hey over Bluetooth!", "m0", "Previous")
        BluetoothProtocol.writeAck(out, "m1", isRead = true)
        BluetoothProtocol.writeTyping(out, true)
        BluetoothProtocol.writeReaction(out, "m1", "🔥")

        val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))

        val hello = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.Hello
        assertEquals("Pixel 9", hello.displayName)
        assertEquals("Online via BT", hello.aboutStatus)

        val text = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.TextMessage
        assertEquals("m1", text.id)
        assertEquals("Hey over Bluetooth!", text.body)
        assertEquals("m0", text.replyToId)
        assertEquals("Previous", text.replyToPreview)

        val ack = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.Ack
        assertEquals("m1", ack.messageId)
        assertTrue(ack.isRead)

        val typing = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.Typing
        assertTrue(typing.isTyping)

        val reaction = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.Reaction
        assertEquals("m1", reaction.messageId)
        assertEquals("🔥", reaction.emoji)
    }

    @Test
    fun `round trip chunked video media transfer`() {
        val srcFile = File.createTempFile("bt_test_src", ".mp4")
        val dstFile = File.createTempFile("bt_test_dst", ".mp4")
        try {
            val payload = ByteArray(48 * 1024) { (it % 251).toByte() }
            srcFile.writeBytes(payload)

            val baos = ByteArrayOutputStream()
            val out = DataOutputStream(baos)
            val header = BluetoothProtocol.Frame.MediaHeader(
                id = "vid1",
                timestamp = 999999L,
                mediaType = MessageType.VIDEO,
                fileName = "clip.mp4",
                mimeType = "video/mp4",
                totalBytes = payload.size.toLong(),
                durationMs = 12_500L,
                caption = "Check out this clip",
                replyToId = null,
                replyToPreview = null
            )

            var lastOutProgress = 0f
            BluetoothProtocol.writeMediaFile(out, header, srcFile) { p ->
                lastOutProgress = p
            }
            assertEquals(1f, lastOutProgress, 0.01f)

            val input = DataInputStream(ByteArrayInputStream(baos.toByteArray()))
            val decodedHeader = BluetoothProtocol.readNextFrameHeader(input) as BluetoothProtocol.Frame.MediaHeader
            assertEquals(MessageType.VIDEO, decodedHeader.mediaType)
            assertEquals("clip.mp4", decodedHeader.fileName)
            assertEquals(12_500L, decodedHeader.durationMs)
            assertEquals("Check out this clip", decodedHeader.caption)

            var lastInProgress = 0f
            BluetoothProtocol.readMediaPayloadToFile(input, dstFile, decodedHeader.totalBytes) { p ->
                lastInProgress = p
            }
            assertEquals(1f, lastInProgress, 0.01f)
            assertArrayEquals(payload, dstFile.readBytes())
        } finally {
            srcFile.delete()
            dstFile.delete()
        }
    }
}
