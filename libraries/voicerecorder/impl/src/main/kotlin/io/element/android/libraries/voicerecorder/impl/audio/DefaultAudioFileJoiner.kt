/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl.audio

import dev.zacsweers.metro.ContributesBinding
import io.element.android.libraries.di.RoomScope
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Leveragers: joins Ogg Opus files into a single stream, without encoding the sound again (RFC 3533 and RFC 7845).
 *
 * Copying the files one after the other would make a chained stream, of which many players only read the first part.
 * The files have to come from the same encoder, with the same settings.
 */
@ContributesBinding(RoomScope::class)
class DefaultAudioFileJoiner : AudioFileJoiner {
    override fun join(parts: List<File>, output: File) {
        output.outputStream().buffered().use { stream ->
            val writer = JoinedStreamWriter(stream)
            parts.forEach { part ->
                part.inputStream().buffered().use(writer::add)
            }
            writer.finish()
        }
    }
}

private class JoinedStreamWriter(private val output: OutputStream) {
    private var serial: Int? = null
    private var sequence = 0

    /** How many samples the packets read so far give once decoded. */
    private var decodedSamples = 0L

    /** The last page read, whose position depends on whether something comes after it. */
    private var pendingPage: PendingPage? = null

    fun add(input: InputStream) {
        val data = DataInputStream(input)
        val writesHeaders = serial == null
        val partStart = decodedSamples
        val packets = PacketReader()
        while (true) {
            val page = data.readPage() ?: break
            if (packets.count < HEADER_PACKET_COUNT) {
                packets.read(page)
                if (writesHeaders) {
                    serial = serial ?: page.serial
                    write(page, granulePosition = 0, flags = page.flags and FLAG_LAST_PAGE.inv())
                }
            } else {
                flushPendingPage()
                decodedSamples += packets.read(page)
                pendingPage = PendingPage(
                    page = page,
                    positionIfLast = if (page.granulePosition == NO_POSITION) NO_POSITION else partStart + page.granulePosition,
                    // The encoder fills the end of its last packet with silence, which only the position tells to leave out.
                    // Within the stream it's decoded, hence counted.
                    position = if (page.granulePosition == NO_POSITION) NO_POSITION else decodedSamples,
                )
            }
        }
    }

    fun finish() {
        pendingPage?.let { write(it.page, it.positionIfLast, it.page.flags or FLAG_LAST_PAGE) }
        pendingPage = null
    }

    private fun flushPendingPage() {
        pendingPage?.let { write(it.page, it.position, it.page.flags and FLAG_LAST_PAGE.inv()) }
        pendingPage = null
    }

    private fun write(page: OggPage, granulePosition: Long, flags: Int) {
        val bytes = ByteBuffer.allocate(PAGE_HEADER_SIZE + page.segments.size + page.body.size)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(CAPTURE_PATTERN)
            .put(0)
            .put(flags.toByte())
            .putLong(granulePosition)
            .putInt(serial ?: page.serial)
            .putInt(sequence++)
            .putInt(0)
            .put(page.segments.size.toByte())
            .put(page.segments)
            .put(page.body)
        bytes.putInt(CHECKSUM_OFFSET, checksum(bytes.array()))
        output.write(bytes.array())
    }

    private class PendingPage(val page: OggPage, val positionIfLast: Long, val position: Long)
}

/** Follows the packets of a stream, which can go on from one page to the next. */
private class PacketReader {
    /** The packets read to their end. */
    var count = 0
        private set

    /** The first two bytes of the current packet, which are enough to know its duration. */
    private val start = ByteArray(2)
    private var size = 0

    /** Returns how many samples the packets which end in this page give. */
    fun read(page: OggPage): Long {
        var samples = 0L
        var offset = 0
        page.segments.forEach { segment ->
            val segmentSize = segment.toInt() and 0xFF
            for (i in 0 until minOf(segmentSize, start.size - minOf(size, start.size))) {
                start[size + i] = page.body[offset + i]
            }
            size += segmentSize
            offset += segmentSize
            if (segmentSize < MAX_SEGMENT_SIZE) {
                if (count >= HEADER_PACKET_COUNT) samples += packetSamples()
                count++
                size = 0
            }
        }
        return samples
    }

    /** See section 3.1 of RFC 6716. */
    private fun packetSamples(): Long {
        if (size == 0) return 0
        val description = start[0].toInt() and 0xFF
        val configuration = description shr 3
        val frameSamples = when {
            configuration < 12 -> longArrayOf(480, 960, 1920, 2880)[configuration % 4]
            configuration < 16 -> longArrayOf(480, 960)[configuration % 2]
            else -> longArrayOf(120, 240, 480, 960)[configuration % 4]
        }
        val frameCount = when (description and 0b11) {
            0 -> 1
            1, 2 -> 2
            else -> if (size > 1) start[1].toInt() and 0b111111 else 0
        }
        return frameSamples * frameCount
    }
}

private class OggPage(
    val flags: Int,
    val granulePosition: Long,
    val serial: Int,
    val segments: ByteArray,
    val body: ByteArray,
)

/** Returns null at the end of the file. A page cut short is left out. */
private fun DataInputStream.readPage(): OggPage? = try {
    val header = ByteArray(PAGE_HEADER_SIZE).also(::readFully)
    if (!header.copyOf(CAPTURE_PATTERN.size).contentEquals(CAPTURE_PATTERN)) throw IOException("Not an Ogg page")
    val fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
    val segments = ByteArray(header.last().toInt() and 0xFF).also(::readFully)
    OggPage(
        flags = header[5].toInt(),
        granulePosition = fields.getLong(6),
        serial = fields.getInt(14),
        segments = segments,
        body = ByteArray(segments.sumOf { it.toInt() and 0xFF }).also(::readFully),
    )
} catch (_: EOFException) {
    null
}

private fun checksum(page: ByteArray): Int = page.fold(0) { checksum, byte ->
    checksum shl 8 xor checksumTable[checksum ushr 24 xor (byte.toInt() and 0xFF)]
}

private val checksumTable = IntArray(256) { index ->
    (0 until 8).fold(index shl 24) { value, _ -> if (value < 0) value shl 1 xor 0x04C11DB7 else value shl 1 }
}

private val CAPTURE_PATTERN = "OggS".toByteArray()
private const val PAGE_HEADER_SIZE = 27
private const val CHECKSUM_OFFSET = 22
private const val FLAG_LAST_PAGE = 0x04
private const val MAX_SEGMENT_SIZE = 255

/** The position of a page in which no packet ends. */
private const val NO_POSITION = -1L

/** The description of the stream, then its tags. */
private const val HEADER_PACKET_COUNT = 2
