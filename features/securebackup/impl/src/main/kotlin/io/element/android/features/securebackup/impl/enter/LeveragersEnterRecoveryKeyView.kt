/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.securebackup.impl.enter

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.element.android.compound.theme.ElementTheme
import io.element.android.compound.tokens.generated.CompoundIcons
import io.element.android.features.securebackup.impl.R
import io.element.android.features.securebackup.impl.tools.RecoveryKeyOutputTransformation
import io.element.android.libraries.architecture.AsyncAction
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityColors
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityHeader
import io.element.android.libraries.designsystem.leveragers.LeveragersIdentityPage
import io.element.android.libraries.designsystem.leveragers.LeveragersPrimaryButton
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.libraries.designsystem.preview.PreviewsDayNight
import io.element.android.libraries.designsystem.theme.components.Text
import io.element.android.libraries.testtags.TestTags
import io.element.android.libraries.testtags.testTag
import io.element.android.libraries.ui.strings.CommonStrings

/**
 * Leveragers: typing the recovery key to confirm this device, as on Element Web and in the iOS app: the key in clear in
 * groups of 4, the error under the field instead of a dialog, and the Leveragers team to ask when the key is lost.
 */
@Composable
fun LeveragersEnterRecoveryKeyView(
    state: SecureBackupEnterRecoveryKeyState,
    onSuccess: () -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val submitAction = state.submitAction
    val latestOnSuccess by rememberUpdatedState(onSuccess)
    LaunchedEffect(submitAction) {
        if (submitAction is AsyncAction.Success) latestOnSuccess()
    }
    val submit = { state.eventSink(SecureBackupEnterRecoveryKeyEvent.Submit) }

    LeveragersIdentityPage(
        modifier = modifier,
        onBackClick = onBackClick,
    ) {
        LeveragersIdentityHeader(
            icon = CompoundIcons.Key(),
            title = stringResource(R.string.screen_recovery_key_confirm_leveragers_title),
            subtitle = stringResource(R.string.screen_recovery_key_confirm_leveragers_subtitle),
        )
        RecoveryKeyField(
            state = state,
            isWrong = submitAction is AsyncAction.Failure,
            onSubmit = submit,
            modifier = Modifier.padding(top = 24.dp),
        )
        LeveragersPrimaryButton(
            text = stringResource(CommonStrings.action_confirm),
            onClick = submit,
            enabled = state.isSubmitEnabled || submitAction.isLoading(),
            showProgress = submitAction.isLoading(),
            modifier = Modifier.padding(top = 28.dp),
        )
        Text(
            text = stringResource(R.string.screen_recovery_key_confirm_leveragers_help),
            style = ElementTheme.typography.fontBodySmRegular,
            color = ElementTheme.colors.textSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}

@Composable
private fun RecoveryKeyField(
    state: SecureBackupEnterRecoveryKeyState,
    isWrong: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val label = stringResource(R.string.screen_recovery_key_confirm_leveragers_label)
    var isFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val isInPreview = LocalInspectionMode.current
    LaunchedEffect(Unit) {
        if (!isInPreview) focusRequester.requestFocus()
    }
    // A passphrase (with spaces) is shown as typed, a key by groups of 4.
    val keyHasSpace by remember(state.recoveryKey) { derivedStateOf { state.recoveryKey.text.contains(' ') } }
    val shape = RoundedCornerShape(12.dp)
    val borderColor = when {
        isWrong -> ElementTheme.colors.borderCriticalPrimary
        isFocused -> ElementTheme.colors.textPrimary
        else -> ElementTheme.colors.borderInteractiveSecondary
    }
    val textStyle = ElementTheme.typography.fontBodyLgRegular.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        letterSpacing = 0.6.sp,
        color = ElementTheme.colors.textPrimary,
    )
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = label,
            style = ElementTheme.typography.fontBodySmMedium,
            color = ElementTheme.colors.textPrimary,
        )
        BasicTextField(
            state = state.recoveryKey,
            enabled = !state.submitAction.isLoading(),
            inputTransformation = state.recoveryKeyInputTransformation,
            outputTransformation = if (keyHasSpace) null else RecoveryKeyOutputTransformation,
            lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 4),
            textStyle = textStyle,
            cursorBrush = SolidColor(ElementTheme.colors.textPrimary),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            onKeyboardAction = KeyboardActionHandler { onSubmit() },
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
                .onFocusChanged { isFocused = it.isFocused }
                .testTag(TestTags.recoveryKey)
                .semantics {
                    contentType = ContentType.Password
                    contentDescription = label
                },
            decorator = { innerTextField ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .background(LeveragersIdentityColors.surface, shape)
                        .border(if (isFocused || isWrong) 1.5.dp else 1.dp, borderColor, shape)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    if (state.recoveryKey.text.isEmpty()) {
                        Text(
                            text = "EsTx 1234 …",
                            style = textStyle,
                            color = ElementTheme.colors.textSecondary,
                        )
                    }
                    innerTextField()
                }
            },
        )
        if (isWrong) {
            Text(
                text = stringResource(R.string.screen_recovery_key_confirm_leveragers_wrong),
                style = ElementTheme.typography.fontBodySmRegular,
                color = ElementTheme.colors.textCriticalPrimary,
            )
        }
    }
}

@PreviewsDayNight
@Composable
internal fun LeveragersEnterRecoveryKeyViewPreview(
    @PreviewParameter(SecureBackupEnterRecoveryKeyStatePreviewParam::class) state: SecureBackupEnterRecoveryKeyState
) = ElementPreview {
    LeveragersEnterRecoveryKeyView(
        state = state,
        onSuccess = {},
        onBackClick = {},
    )
}
