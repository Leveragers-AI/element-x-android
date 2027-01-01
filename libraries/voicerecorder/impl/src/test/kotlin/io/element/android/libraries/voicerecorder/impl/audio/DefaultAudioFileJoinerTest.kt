/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl.audio

import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DefaultAudioFileJoinerTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `a single part is left as it is`() {
        val part = aPart(serial = 1, trimmedSamples = 100, listOf(packet(1), packet(2)), listOf(packet(3)))
        assertThat(join(part).readBytes()).isEqualTo(part.readBytes())
    }

    @Test
    fun `the parts become one stream, with all their sound`() {
        val joined = join(
            aPart(serial = 1, trimmedSamples = 100, listOf(packet(1), packet(2)), listOf(packet(3))),
            aPart(serial = 2, trimmedSamples = 200, listOf(packet(4))),
            aPart(serial = 3, trimmedSamples = 300, listOf(packet(5), packet(6)), listOf(packet(7), packet(8))),
        ).pages()

        assertThat(joined.map { it.serial }.toSet()).containsExactly(1)
        assertThat(joined.map { it.sequence }).isEqualTo(joined.indices.toList())
        assertThat(joined.map { it.flags }).containsExactly(FIRST_PAGE, 0, 0, 0, 0, 0, LAST_PAGE).inOrder()
        // The headers once, then the packets untouched
        assertThat(joined.take(2).map { String(it.body) }).containsExactly("OpusHead", "OpusTags").inOrder()
        val sound = joined.drop(2).flatMap { it.body.toList() }
        assertThat(sound).isEqualTo((1..8).flatMap { packet(it).toList() })
        // Only the end of the last part is trimmed: what follows the others is played right after their last packet
        assertThat(joined.drop(2).map { it.position }).containsExactly(
            2L * PACKET_SAMPLES,
            3L * PACKET_SAMPLES,
            4L * PACKET_SAMPLES,
            6L * PACKET_SAMPLES,
            8L * PACKET_SAMPLES - 300,
        ).inOrder()
    }

    @Test
    fun `a packet over two pages counts once`() {
        // Not a single packet ends in the first page
        val packet = ByteArray(300) { if (it == 0) TOC_20_MS else 7 }
        val part = temporaryFolder.newFile().apply {
            writeBytes(
                headers(serial = 1) +
                    page(flags = 0, position = -1, serial = 1, sequence = 2, segments = listOf(255), body = packet.copyOf(255)) +
                    page(
                        flags = CONTINUED_PAGE or LAST_PAGE,
                        position = PACKET_SAMPLES.toLong(),
                        serial = 1,
                        sequence = 3,
                        segments = listOf(45),
                        body = packet.copyOfRange(255, 300),
                    )
            )
        }
        val joined = join(part, part).pages().drop(2)
        assertThat(joined.map { it.position }).containsExactly(-1L, 1L * PACKET_SAMPLES, -1L, 2L * PACKET_SAMPLES).inOrder()
        assertThat(joined.map { it.flags }).containsExactly(0, CONTINUED_PAGE, 0, CONTINUED_PAGE or LAST_PAGE).inOrder()
    }

    @Test
    fun `a page cut short is left out`() {
        val part = aPart(serial = 1, trimmedSamples = 0, listOf(packet(1)), listOf(packet(2)))
        val cut = temporaryFolder.newFile().apply { writeBytes(part.readBytes().dropLast(1).toByteArray()) }
        val joined = join(cut, part).pages().drop(2)
        assertThat(joined.map { it.position }).containsExactly(1L * PACKET_SAMPLES, 2L * PACKET_SAMPLES, 3L * PACKET_SAMPLES).inOrder()
    }

    private fun join(vararg parts: File): File = temporaryFolder.newFile().also { DefaultAudioFileJoiner().join(parts.toList(), it) }

    private fun packet(content: Int) = byteArrayOf(TOC_20_MS, content.toByte(), content.toByte())

    private fun aPart(serial: Int, trimmedSamples: Int, vararg pages: List<ByteArray>): File = temporaryFolder.newFile().apply {
        var position = 0L
        val sound = pages.mapIndexed { index, packets ->
            val isLast = index == pages.lastIndex
            position += packets.size * PACKET_SAMPLES
            page(
                flags = if (isLast) LAST_PAGE else 0,
                position = if (isLast) position - trimmedSamples else position,
                serial = serial,
                sequence = index + 2,
                segments = packets.map { it.size },
                body = packets.reduce(ByteArray::plus),
            )
        }
        writeBytes(headers(serial) + sound.reduce(ByteArray::plus))
    }

    private fun headers(serial: Int) =
        page(flags = FIRST_PAGE, position = 0, serial = serial, sequence = 0, segments = listOf(8), body = "OpusHead".toByteArray()) +
            page(flags = 0, position = 0, serial = serial, sequence = 1, segments = listOf(8), body = "OpusTags".toByteArray())

    private fun page(flags: Int, position: Long, serial: Int, sequence: Int, segments: List<Int>, body: ByteArray): ByteArray {
        val page = ByteBuffer.allocate(27 + segments.size + body.size).order(ByteOrder.LITTLE_ENDIAN)
            .put("OggS".toByteArray())
            .put(0)
            .put(flags.toByte())
            .putLong(position)
            .putInt(serial)
            .putInt(sequence)
            .putInt(0)
            .put(segments.size.toByte())
            .put(segments.map { it.toByte() }.toByteArray())
            .put(body)
        return page.putInt(22, checksum(page.array())).array()
    }

    private class Page(val flags: Int, val position: Long, val serial: Int, val sequence: Int, val body: ByteArray)

    private fun File.pages(): List<Page> = buildList {
        val bytes = readBytes()
        var start = 0
        while (start < bytes.size) {
            val segmentCount = bytes[start + 26].toInt() and 0xFF
            val bodyStart = start + 27 + segmentCount
            val end = bodyStart + (start + 27 until bodyStart).sumOf { bytes[it].toInt() and 0xFF }
            val page = ByteBuffer.wrap(bytes.copyOfRange(start, end)).order(ByteOrder.LITTLE_ENDIAN)
            val checksum = page.getInt(22)
            assertThat(checksum(page.putInt(22, 0).array())).isEqualTo(checksum)
            add(Page(page.get(5).toInt(), page.getLong(6), page.getInt(14), page.getInt(18), bytes.copyOfRange(bodyStart, end)))
            start = end
        }
    }

    /** One bit at a time, as in the specification. */
    private fun checksum(bytes: ByteArray): Int = bytes.fold(0) { checksum, byte ->
        (0 until 8).fold(checksum xor (byte.toInt() shl 24)) { value, _ ->
            if (value < 0) value shl 1 xor 0x04C11DB7 else value shl 1
        }
    }

    private companion object {
        const val CONTINUED_PAGE = 1
        const val FIRST_PAGE = 2
        const val LAST_PAGE = 4

        /** One frame of 20 ms. */
        const val TOC_20_MS = 0x78.toByte()
        const val PACKET_SAMPLES = 960
    }
}
