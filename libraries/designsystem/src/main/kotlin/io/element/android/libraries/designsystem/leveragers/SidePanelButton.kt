/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.libraries.designsystem.R
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.ui.strings.CommonStrings

/** Leveragers: the button that opens the panel of the rooms, at the place of the back button. */
@Composable
fun SidePanelButton(
    showsUnreadDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = stringResource(R.string.leveragers_side_panel_open)
    val state = if (showsUnreadDot) stringResource(CommonStrings.a11y_notifications_new_messages) else null
    IconButton(
        onClick = onClick,
        modifier = modifier.semantics {
            contentDescription = description
            state?.let { stateDescription = it }
        },
    ) {
        Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.CenterStart) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Line(width = 19.dp)
                Line(width = 12.dp)
            }
            if (showsUnreadDot) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 3.dp, y = (-1).dp)
                        .size(9.dp)
                        .background(ElementTheme.colors.iconAccentPrimary, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun Line(width: Dp) {
    Box(
        Modifier
            .size(width = width, height = 2.dp)
            .background(ElementTheme.colors.iconPrimary, CircleShape)
    )
}

@PreviewsDayNight
@Composable
internal fun SidePanelButtonPreview() = ElementPreview {
    Row {
        SidePanelButton(showsUnreadDot = false, onClick = {})
        SidePanelButton(showsUnreadDot = true, onClick = {})
    }
}
