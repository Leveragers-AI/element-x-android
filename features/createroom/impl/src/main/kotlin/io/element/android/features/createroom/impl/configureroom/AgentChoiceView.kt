/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.createroom.impl.configureroom

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.createroom.impl.R
import io.element.android.libraries.designsystem.components.avatar.Avatar
import io.element.android.libraries.designsystem.components.avatar.AvatarData
import io.element.android.libraries.designsystem.components.avatar.AvatarSize
import io.element.android.libraries.designsystem.components.avatar.AvatarType
import io.element.android.libraries.designsystem.theme.components.HorizontalDivider
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TextField
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.leveragers.AgentChoice
import io.element.android.libraries.matrix.api.leveragers.AgentOffer
import io.element.android.libraries.matrix.api.leveragers.SpaceAgent
import kotlinx.collections.immutable.toImmutableList

private val listShape = RoundedCornerShape(14.dp)

/** Leveragers: who answers in the room about to be created. The list is shown whole: the screen scrolls, not the list. */
@Composable
internal fun AgentChoiceView(
    state: AgentChoiceState,
    canCreateRoom: Boolean,
    onChoose: (AgentChoice) -> Unit,
    onCreateNewAgentClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when {
        !state.isSingleAgent -> AgentList(state = state, onChoose = onChoose, modifier = modifier)
        // Not a TextButton, which cuts its text with large fonts.
        state.offer.canCreate -> Text(
            text = stringResource(R.string.leveragers_room_agent_create_instead),
            style = ElementTheme.typography.fontBodyLgMedium,
            color = if (canCreateRoom) ElementTheme.colors.textPrimary else ElementTheme.colors.textDisabled,
            modifier = modifier
                .clickable(enabled = canCreateRoom, role = Role.Button, onClick = onCreateNewAgentClick)
                .minimumInteractiveComponentSize()
                .padding(vertical = 8.dp),
        )
    }
}

@Composable
private fun AgentList(
    state: AgentChoiceState,
    onChoose: (AgentChoice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusManager = LocalFocusManager.current
    val offer = state.offer
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.isNewAgent) {
            Text(
                text = stringResource(R.string.leveragers_room_agent_name_optional),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textSecondary,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Text(
            text = stringResource(R.string.leveragers_room_agent_legend),
            style = ElementTheme.typography.fontBodyMdMedium,
            color = ElementTheme.colors.textPrimary,
            modifier = Modifier.semantics { heading() },
        )
        if (state.showsSearch) {
            TextField(
                state = state.search,
                placeholder = stringResource(R.string.leveragers_room_agent_search),
                leadingIcon = { Icon(imageVector = CompoundIcons.Search(), contentDescription = null, tint = ElementTheme.colors.iconSecondary) },
                lineLimits = TextFieldLineLimits.SingleLine,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                // Enter only closes the keyboard: it never creates the room.
                onKeyboardAction = { focusManager.clearFocus() },
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(listShape)
                .border(1.dp, ElementTheme.colors.borderInteractiveSecondary, listShape)
                .selectableGroup(),
        ) {
            val matches = state.matchingAgents()
            if (matches.isEmpty()) {
                Text(
                    text = stringResource(R.string.leveragers_room_agent_no_match),
                    style = ElementTheme.typography.fontBodyMdRegular,
                    color = ElementTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            // The chosen agent stays in sight whatever is searched: the room is created with it.
            val shown = matches + offer.agents.filter { state.isChosen(it) && it !in matches }
            shown.forEachIndexed { index, agent ->
                if (index > 0 || matches.isEmpty()) HorizontalDivider()
                AgentRow(
                    label = agent.label,
                    detail = agent.description ?: if (agent.isMain) stringResource(R.string.leveragers_room_agent_main_agent) else null,
                    isSelected = state.isChosen(agent),
                    onClick = { onChoose(AgentChoice.Existing(agent.name)) },
                ) {
                    Avatar(
                        avatarData = AvatarData(
                            id = agent.userId.value,
                            name = agent.label,
                            url = agent.avatarUrl,
                            size = AvatarSize.LeveragersAgentChoice,
                        ),
                        avatarType = AvatarType.User,
                    )
                }
            }
            if (offer.canCreate) {
                HorizontalDivider()
                AgentRow(
                    label = stringResource(R.string.leveragers_room_agent_create),
                    detail = stringResource(R.string.leveragers_room_agent_create_detail, offer.main.label),
                    isSelected = state.isNewAgent,
                    onClick = { onChoose(AgentChoice.New()) },
                ) {
                    NewAgentIcon()
                }
            }
        }
    }
}

@Composable
private fun AgentRow(
    label: String,
    detail: String?,
    isSelected: Boolean,
    onClick: () -> Unit,
    picture: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isSelected) ElementTheme.colors.bgActionSecondaryHovered else Color.Transparent)
            .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        picture()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = ElementTheme.typography.fontBodyLgMedium,
                color = ElementTheme.colors.textPrimary,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    style = ElementTheme.typography.fontBodySmRegular,
                    color = ElementTheme.colors.textSecondary,
                )
            }
        }
        SelectionMark(isSelected)
    }
}

@Composable
private fun SelectionMark(isSelected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .then(
                if (isSelected) {
                    Modifier.background(ElementTheme.colors.bgActionPrimaryRest, CircleShape)
                } else {
                    Modifier.border(1.5.dp, ElementTheme.colors.borderInteractivePrimary, CircleShape)
                }
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) {
            Icon(
                imageVector = CompoundIcons.Check(),
                contentDescription = null,
                tint = ElementTheme.colors.iconOnSolidPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun NewAgentIcon() {
    val color = ElementTheme.colors.borderInteractivePrimary
    Box(
        modifier = Modifier
            .size(40.dp)
            .drawBehind {
                val strokeWidth = 1.5.dp.toPx()
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                drawCircle(color = color, radius = (size.minDimension - strokeWidth) / 2, style = Stroke(width = strokeWidth, pathEffect = dash))
            },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = CompoundIcons.Plus(),
            contentDescription = null,
            tint = ElementTheme.colors.iconPrimary,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** For the previews: Nagomi, the main agent, and [count] - 1 others. */
internal fun anAgentChoiceState(
    count: Int = 5,
    choice: AgentChoice = AgentChoice.Existing("main"),
    search: String = "",
): AgentChoiceState {
    val labels = listOf(
        "Agent 2",
        "Agent 10",
        "Dev",
        "Écriture",
        "Un agent dont le nom est vraiment très long et tient sur plusieurs lignes",
        "Finance",
        "Veille",
    )
    fun agent(name: String, label: String, isMain: Boolean = false, description: String? = null) =
        SpaceAgent(name = name, label = label, userId = UserId("@camille.$name:example.org"), isMain = isMain, description = description)
    val main = agent("main", "Nagomi", isMain = true)
    val others = List(count - 1) { index ->
        agent(
            name = "agent$index",
            label = labels.getOrNull(index) ?: "Veille ${index + 1}",
            description = "Site web".takeIf { index == 2 },
        )
    }
    return AgentChoiceState(
        offer = AgentOffer(main = main, agents = (listOf(main) + others).toImmutableList(), canCreate = true),
        choice = choice,
        search = TextFieldState(search),
    )
}
