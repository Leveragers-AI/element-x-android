/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.leveragers

import com.google.common.truth.Truth.assertThat
import org.junit.Test

private const val A_ROOM = "!room:example.org"
private const val AN_IV = "ZGVmZ2hpamtsbW5v"

/** Sealed by another implementation of AES-256-GCM than the one of the app. */
private const val A_LINE = "MzmwREPYYacGUWzY6lVazXLyKij/CYsGheuOAhkjPIs9ijKpPzL3Yd2Bu5aON6cMsnm0xVclM0OTn8v01fXX/23xtq4M6yNACO9DOjbeBd44JQ=="
private const val AN_END = "MzmwREPbK+ejaxaaG8GcuI71UvejwEc="

class StepLineContractTest {
    private val key = ByteArray(32) { it.toByte() }

    @Test
    fun `a sentence is read with the key of this device`() {
        assertThat(StepLineContract.parseLine(content(A_LINE), A_ROOM, key))
            .isEqualTo(StepLineUpdate(n = 1_798_330_000_000, text = "J’écris le résumé", isWorking = true))
    }

    @Test
    fun `without a sentence, the agent is done`() {
        assertThat(StepLineContract.parseLine(content(AN_END), A_ROOM, key)).isEqualTo(StepLineUpdate(n = 2, text = null, isWorking = null))
    }

    @Test
    fun `base64 is read without its padding too`() {
        assertThat(StepLineContract.parseLine(content(A_LINE.trimEnd('=')), A_ROOM, key)).isNotNull()
    }

    @Test
    fun `another key reads nothing`() {
        assertThat(StepLineContract.parseLine(content(A_LINE), A_ROOM, ByteArray(32))).isNull()
    }

    @Test
    fun `what is about another room is not read, nor what was sealed for another room`() {
        val otherRoom = "!other:example.org"
        assertThat(StepLineContract.parseLine(content(A_LINE, roomId = otherRoom), A_ROOM, key)).isNull()
        assertThat(StepLineContract.parseLine(content(A_LINE, roomId = otherRoom), otherRoom, key)).isNull()
    }

    @Test
    fun `whatever isn't of this contract is not read`() {
        val contents = listOf(
            "",
            "[]",
            "{}",
            content(A_LINE, version = "2"),
            content(A_LINE, iv = "AAAA"),
            content(A_LINE, iv = "?"),
            content("AAAA"),
            content(A_LINE.replaceFirst('M', 'N')),
        )
        for (content in contents) {
            assertThat(StepLineContract.parseLine(content, A_ROOM, key)).isNull()
        }
    }

    @Test
    fun `the agent is given the key of this device for the room`() {
        assertThat(StepLineContract.watchContent(A_ROOM, "PHONE", isOn = true, key = key)).isEqualTo(
            """{"v":1,"room_id":"$A_ROOM","device_id":"PHONE","on":true,"key":"AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8="}"""
        )
    }

    private fun content(data: String, roomId: String = A_ROOM, iv: String = AN_IV, version: String = "1") =
        """{"v":$version,"room_id":"$roomId","iv":"$iv","data":"$data"}"""
}
