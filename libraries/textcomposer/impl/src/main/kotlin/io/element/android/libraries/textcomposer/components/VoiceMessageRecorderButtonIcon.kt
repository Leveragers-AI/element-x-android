/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2023-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.textcomposer.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton

/**
 * @param isRecording whether the button pauses the recording.
 * @param modifier the modifier of the icon.
 * @param isPaused whether it resumes it. Otherwise, it starts a new one.
 */
@Composable
internal fun VoiceMessageRecorderButtonIcon(
    isRecording: Boolean,
    modifier: Modifier = Modifier,
    isPaused: Boolean = false,
) {
    Icon(
        modifier = modifier.size(24.dp),
        imageVector = if (isRecording) CompoundIcons.PauseSolid() else CompoundIcons.MicOnSolid(),
        // Note: accessibility is managed in TextComposer.
        contentDescription = null,
        // Leveragers: the colour of the send button. The red is for what is being recorded, and for failures.
        tint = if (isRecording || isPaused) ElementTheme.colors.bgAccentRest else ElementTheme.colors.iconSecondary,
    )
}

@PreviewsDayNight
@Composable
internal fun VoiceMessageRecorderButtonIconPreview() = ElementPreview {
    Row {
        IconButton(onClick = {}) {
            VoiceMessageRecorderButtonIcon(
                isRecording = false,
            )
        }
        IconButton(onClick = {}) {
            VoiceMessageRecorderButtonIcon(
                isRecording = true,
            )
        }
        IconButton(onClick = {}) {
            VoiceMessageRecorderButtonIcon(
                isRecording = false,
                isPaused = true,
            )
        }
    }
}
