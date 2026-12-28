/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.leveragers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.leveragers.TypingDots
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Button
import io.element.android.libraries.designsystem.theme.components.ButtonSize
import io.element.android.libraries.designsystem.theme.components.OutlinedButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.RoomAgent
import io.element.android.libraries.ui.strings.CommonStrings

/** Leveragers: the beginning of a room whose agent was chosen, instead of Element's "This is the beginning of…". */
@Composable
internal fun RoomAgentBeginningView(
    roomName: String?,
    roomAgent: RoomAgent,
    onAskForAgent: (AgentChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val agent = roomAgent.agent
    val isMissing = roomAgent.status == RoomAgent.Status.Missing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(
            avatarData = AvatarData(id = agent.userId.value, name = agent.label, url = agent.avatarUrl, size = AvatarSize.LeveragersRoomAgent),
            avatarType = AvatarType.User,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = if (isMissing) stringResource(R.string.leveragers_room_agent_missing_title, agent.label) else roomName.orEmpty(),
            style = ElementTheme.typography.fontHeadingMdBold,
            color = ElementTheme.colors.textPrimary,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = when {
                    isMissing -> stringResource(R.string.leveragers_room_agent_missing_detail)
                    roomAgent.status == RoomAgent.Status.Arriving -> stringResource(R.string.leveragers_room_agent_arriving, agent.label)
                    roomAgent.isCreating -> stringResource(R.string.leveragers_room_agent_creating_here, agent.label)
                    else -> stringResource(R.string.leveragers_room_agent_answers_here, agent.label)
                },
                style = ElementTheme.typography.fontBodyMdRegular,
                color = ElementTheme.colors.textSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (roomAgent.status == RoomAgent.Status.Arriving) TypingDots()
        }
        if (isMissing) {
            Spacer(modifier = Modifier.height(20.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    text = stringResource(CommonStrings.action_retry),
                    size = ButtonSize.Medium,
                    enabled = !roomAgent.isAsking,
                    onClick = { onAskForAgent(roomAgent.retryChoice) },
                )
                if (!agent.isMain) {
                    OutlinedButton(
                        text = stringResource(R.string.leveragers_room_agent_continue_with, roomAgent.main.label),
                        size = ButtonSize.Medium,
                        enabled = !roomAgent.isAsking,
                        onClick = { onAskForAgent(AgentChoice.Existing(roomAgent.main.name)) },
                    )
                }
            }
        }
    }
}

@PreviewsDayNight
@Composable
internal fun RoomAgentBeginningViewPreview(@PreviewParameter(RoomAgentPreviewParam::class) roomAgent: RoomAgent) = ElementPreview {
    RoomAgentBeginningView(roomName = "Campagne de janvier", roomAgent = roomAgent, onAskForAgent = {})
}
