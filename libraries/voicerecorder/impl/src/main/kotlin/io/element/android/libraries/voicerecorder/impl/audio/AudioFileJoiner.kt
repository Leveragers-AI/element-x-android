/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.voicerecorder.impl.audio

import java.io.File

/** Leveragers: a recording resumed after a pause is made of several files. */
interface AudioFileJoiner {
    /** Writes the sound of [parts], one after the other, in [output]. */
    fun join(parts: List<File>, output: File)
}
