/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl.audio

import io.element.android.libraries.voicerecorder.impl.file.FakeFileSystem
import java.io.File
import java.io.IOException

class FakeAudioFileJoiner(
    private val fakeFileSystem: FakeFileSystem,
) : AudioFileJoiner {
    var isFailing = false

    override fun join(parts: List<File>, output: File) {
        if (isFailing) throw IOException("No space left on device")
        fakeFileSystem.joinFiles(parts, output)
    }
}
