/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.home.impl.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.appconfig.ApplicationConfig
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.home.impl.R
import io.element.android.libraries.designsystem.modifiers.backgroundVerticalGradient
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Icon
import io.element.android.libraries.designsystem.theme.components.IconButton
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.designsystem.theme.components.TopAppBar
import io.element.android.libraries.designsystem.theme.leveragersDisplayTextStyle
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.libraries.designsystem.R as DesignSystemR

/**
 * Leveragers: the header of the simplified home screen, like our Voice app and the iOS app: the Leveragers logo next
 * to the app name and its signature, then the settings and new room buttons.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LeveragersHomeTopBar(
    onOpenSettings: () -> Unit,
    onStartChatClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val contentPadding = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
    TopAppBar(
        modifier = modifier
            .backgroundVerticalGradient()
            .statusBarsPadding()
            .padding(contentPadding),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
        title = { LeveragersHomeBrand() },
        actions = {
            SettingsButton(onClick = onOpenSettings)
            Spacer(Modifier.width(8.dp))
            StartChatButton(onClick = onStartChatClick)
            Spacer(Modifier.width(12.dp))
        },
        windowInsets = WindowInsets(left = 4.dp),
    )
}

/** Leveragers: the logo next to the app name and its signature. */
@Composable
internal fun LeveragersHomeBrand(modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = painterResource(DesignSystemR.drawable.leveragers_logo),
            contentDescription = null,
            modifier = Modifier
                .size(26.dp)
                .clip(RoundedCornerShape(7.dp)),
        )
        Spacer(Modifier.width(10.dp))
        NameAndTagline(Modifier.semantics(mergeDescendants = true) { heading() })
    }
}

/** The largest text sizes don't leave enough room for both: the signature gives its place to the name, which shrinks if it has to. */
@Composable
private fun NameAndTagline(modifier: Modifier = Modifier) {
    val nameColor = ElementTheme.colors.textPrimary
    Layout(
        modifier = modifier,
        content = {
            // The same sizes as Voice's header.
            BasicText(
                text = ApplicationConfig.PRODUCTION_APPLICATION_NAME,
                style = leveragersDisplayTextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp),
                color = { nameColor },
                maxLines = 1,
                autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 28.sp),
            )
            Text(
                text = stringResource(R.string.screen_roomlist_brand_tagline),
                style = leveragersDisplayTextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal),
                color = ElementTheme.colors.textSecondary,
            )
        },
    ) { (nameMeasurable, taglineMeasurable), constraints ->
        val name = nameMeasurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val tagline = taglineMeasurable.measure(Constraints())
        val taglineX = name.width + 5.dp.roundToPx()
        val showsTagline = taglineX + tagline.width <= constraints.maxWidth
        layout(if (showsTagline) taglineX + tagline.width else name.width, name.height) {
            name.placeRelative(0, 0)
            if (showsTagline) tagline.placeRelative(taglineX, name[FirstBaseline] - tagline[FirstBaseline])
        }
    }
}

/**
 * Leveragers: the actions of the room list around its search, within reach of the thumb. On phones, where the room list is a panel, they
 * take the place of the header: the brand scrolls with the rooms.
 */
@Composable
fun LeveragersHomeBottomBar(
    onOpenSettings: () -> Unit,
    onSearchClick: () -> Unit,
    onStartChatClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsButton(onClick = onOpenSettings, size = 48.dp)
        LeveragersHomeSearchField(onClick = onSearchClick, modifier = Modifier.weight(1f))
        StartChatButton(onClick = onStartChatClick, size = 48.dp)
    }
}

@Composable
private fun SettingsButton(onClick: () -> Unit, size: Dp = 40.dp) {
    // The same settings icon as Element Web.
    RoundHeaderButton(
        imageVector = CompoundIcons.SettingsSolid(),
        contentDescription = stringResource(CommonStrings.common_settings),
        backgroundColor = ElementTheme.colors.bgSubtleSecondary,
        iconTint = ElementTheme.colors.iconPrimary,
        size = size,
        iconSize = 20.dp,
        onClick = onClick,
    )
}

@Composable
private fun StartChatButton(onClick: () -> Unit, size: Dp = 40.dp) {
    RoundHeaderButton(
        imageVector = CompoundIcons.Plus(),
        contentDescription = stringResource(CommonStrings.action_start_chat),
        backgroundColor = ElementTheme.colors.bgActionPrimaryRest,
        iconTint = ElementTheme.colors.iconOnSolidPrimary,
        size = size,
        iconSize = 24.dp,
        onClick = onClick,
    )
}

@Composable
private fun RoundHeaderButton(
    imageVector: ImageVector,
    contentDescription: String,
    backgroundColor: Color,
    iconTint: Color,
    size: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor),
    ) {
        Icon(
            imageVector = imageVector,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@PreviewsDayNight
@Composable
internal fun LeveragersHomeTopBarPreview() = ElementPreview {
    LeveragersHomeTopBar(
        onOpenSettings = {},
        onStartChatClick = {},
    )
}

@Preview(fontScale = 2f, widthDp = 353)
@Preview(fontScale = 2f, widthDp = 275)
@Composable
internal fun LeveragersHomeBrandLargeTextPreview() = ElementPreview {
    LeveragersHomeBrand(Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
}

@PreviewsDayNight
@Composable
internal fun LeveragersHomeBottomBarPreview() = ElementPreview {
    LeveragersHomeBottomBar(
        onOpenSettings = {},
        onSearchClick = {},
        onStartChatClick = {},
    )
}
