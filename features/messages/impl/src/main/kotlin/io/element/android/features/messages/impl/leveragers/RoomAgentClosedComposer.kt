/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.leveragers.RoomAgent

/**
 * Leveragers: the composer until the agent is in the room, without text, voice message nor attachment. The room is
 * encrypted: what is written before the agent is there would never reach it.
 */
@Composable
internal fun RoomAgentClosedComposer(
    roomAgent: RoomAgent,
    modifier: Modifier = Modifier,
) {
    // Same place and shape as the floating composer.
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp)
            .background(ElementTheme.colors.bgSubtleSecondary, RoundedCornerShape(24.dp))
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = when {
                roomAgent.status != RoomAgent.Status.Missing -> stringResource(R.string.leveragers_room_agent_arriving_composer, roomAgent.agent.label)
                roomAgent.agent.isMain -> stringResource(R.string.leveragers_room_agent_missing_composer_main)
                else -> stringResource(R.string.leveragers_room_agent_missing_composer)
            },
            style = ElementTheme.typography.fontBodyLgRegular,
            color = ElementTheme.colors.textSecondary,
        )
    }
}

@PreviewsDayNight
@Composable
internal fun RoomAgentClosedComposerPreview(@PreviewParameter(RoomAgentPreviewParam::class) roomAgent: RoomAgent) = ElementPreview {
    RoomAgentClosedComposer(roomAgent)
}
