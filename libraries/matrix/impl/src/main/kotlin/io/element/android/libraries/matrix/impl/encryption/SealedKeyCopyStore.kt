/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.matrix.impl.encryption

import java.io.File
import java.io.IOException

/**
 * Leveragers: the sealed copy of the last recovery key, from the moment it is sealed until the homeserver has it. Only the
 * request to send, which nobody but Leveragers can open: never the key itself.
 */
interface SealedKeyCopyStore {
    fun read(): String?
    fun write(requestBody: String)
    fun clear()
}

/** [SealedKeyCopyStore] in a [file] of the session's directory, which goes with the session. */
class FileSealedKeyCopyStore(private val file: File) : SealedKeyCopyStore {
    override fun read(): String? = if (file.exists()) file.readText() else null

    override fun write(requestBody: String) {
        // Renamed once complete: the app may be killed at any time.
        val newFile = File(file.path + ".new")
        newFile.writeText(requestBody)
        if (!newFile.renameTo(file)) throw IOException("Sealed copy not saved")
    }

    override fun clear() {
        file.delete()
    }
}
