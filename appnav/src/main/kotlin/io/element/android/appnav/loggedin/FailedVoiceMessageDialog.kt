/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.appnav.loggedin

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import io.element.android.appnav.R
import io.element.android.libraries.designsystem.components.dialogs.ConfirmationDialog
import io.element.android.libraries.ui.strings.CommonStrings

/** Leveragers: a voice message could not be sent once its conversation was left, whatever the screen shown now. */
@Composable
internal fun FailedVoiceMessageDialog(
    roomName: String?,
    onOpenClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    ConfirmationDialog(
        title = stringResource(R.string.leveragers_voice_message_not_sent_title),
        content = stringResource(
            R.string.leveragers_voice_message_not_sent_message,
            roomName ?: stringResource(CommonStrings.common_no_room_name),
        ),
        submitText = stringResource(R.string.leveragers_voice_message_not_sent_open),
        cancelText = stringResource(R.string.leveragers_voice_message_not_sent_later),
        onSubmitClick = onOpenClick,
        onDismiss = onDismiss,
    )
}
