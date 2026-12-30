/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.messages.impl.timeline.platformnotice

import android.content.ClipData
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.messages.impl.R
import io.element.android.libraries.designsystem.theme.components.Text
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Always as many dots, so that they say nothing of the length of the value. */
private const val MASK = "••••••••••••"

// ClipDescription.EXTRA_IS_SENSITIVE only exists from API 33, but the documentation recommends using its value on older versions too.
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

/**
 * Leveragers: the card of a secret. Its value is masked each time the card comes on screen, and gone once the secret has
 * expired, even if the message is still there.
 */
@Composable
internal fun PlatformNoticeSecretCard(
    content: PlatformNoticeContent,
    secret: PlatformNotice.Kind.Secret,
    onLongClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isInitiallyShown: Boolean = false,
    now: () -> Long = System::currentTimeMillis,
) {
    val isExpired = rememberIsExpired(secret.expiresAt, now)
    val wording = rememberWording(content)
    PlatformNoticeCardLayout(
        kind = secret,
        wording = if (isExpired) wording.copy(detail = stringResource(R.string.platform_notice_secret_expired)) else wording,
        isFullWidth = true,
        modifier = modifier,
    ) {
        if (!isExpired) {
            // Not saveable: the value is masked again when the card comes back on screen.
            var isShown by remember(secret) { mutableStateOf(isInitiallyShown) }
            val clipboard = LocalClipboard.current
            val sensitiveClipboard = remember(clipboard) { SensitiveClipboard(clipboard) }
            // Also the clipboard of the menu of the selected text.
            CompositionLocalProvider(LocalClipboard provides sensitiveClipboard) {
                SecretValue(value = secret.value.takeIf { isShown })
                SecretButtons(
                    value = secret.value,
                    isShown = isShown,
                    onToggle = { isShown = !isShown },
                    onLongClick = onLongClick,
                )
            }
            content.expiryTime?.let {
                val expiry = stringResource(R.string.platform_notice_secret_expires_at, it)
                SecondaryText(AnnotatedString(expiry), Modifier.clearAndSetSemantics { contentDescription = expiry })
            }
        }
    }
}

@Composable
private fun rememberIsExpired(expiresAt: Long, now: () -> Long): Boolean {
    var isExpired by remember(expiresAt) { mutableStateOf(now() >= expiresAt) }
    LaunchedEffect(expiresAt, now) {
        while (!isExpired) {
            // Reads the clock again every second, as a delay doesn't progress while the phone sleeps.
            delay((expiresAt - now()).milliseconds.coerceIn(1.milliseconds, 1.seconds))
            isExpired = now() >= expiresAt
        }
    }
    return isExpired
}

/** The [value], or dots when it's `null`. */
@Composable
private fun SecretValue(value: String?) {
    val style = ElementTheme.typography.fontBodyMdRegular.copy(fontFamily = FontFamily.Monospace)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(ElementTheme.colors.bgSubtleSecondary, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        if (value == null) {
            Text(text = MASK, modifier = Modifier.clearAndSetSemantics {}, style = style, color = ElementTheme.colors.textPrimary)
        } else {
            SelectionContainer(
                modifier = Modifier
                    // Read apart from the row of the message, which only reads descriptions.
                    .semantics(mergeDescendants = true) {}
                    // A long press selects the value, the bubble around would open the menu of the message.
                    .pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } },
            ) {
                Text(text = value, style = style, color = ElementTheme.colors.textPrimary)
            }
        }
    }
}

@Composable
private fun SecretButtons(value: String, isShown: Boolean, onToggle: () -> Unit, onLongClick: (() -> Unit)?) {
    val coroutineScope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    var isCopied by remember { mutableStateOf(false) }
    LaunchedEffect(isCopied) {
        if (isCopied) {
            delay(2.seconds)
            isCopied = false
        }
    }
    val toggleButton = @Composable { modifier: Modifier ->
        ActionButton(
            label = stringResource(if (isShown) R.string.platform_notice_secret_hide else R.string.platform_notice_secret_show),
            onClick = onToggle,
            onLongClick = onLongClick,
            modifier = modifier,
            isPrimary = false,
        )
    }
    val copyButton = @Composable { modifier: Modifier ->
        ActionButton(
            label = stringResource(if (isCopied) R.string.platform_notice_secret_copied else R.string.platform_notice_secret_copy),
            onClick = {
                coroutineScope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("", value))) }
                isCopied = true
            },
            onLongClick = onLongClick,
            modifier = modifier,
        )
    }
    if (LocalDensity.current.fontScale >= STACKED_FONT_SCALE) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            toggleButton(Modifier)
            copyButton(Modifier)
        }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            toggleButton(Modifier.weight(1f))
            copyButton(Modifier.weight(1f))
        }
    }
}

/** Flags what is copied as sensitive, so that the preview of the system and the keyboards hide it. */
private class SensitiveClipboard(private val clipboard: Clipboard) : Clipboard by clipboard {
    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        clipEntry?.clipData?.description?.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        clipboard.setClipEntry(clipEntry)
    }
}
