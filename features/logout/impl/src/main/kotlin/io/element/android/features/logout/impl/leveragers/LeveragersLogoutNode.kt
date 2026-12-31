/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.logout.impl.leveragers

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.features.logout.api.LogoutEntryPoint
import io.element.android.features.logout.api.direct.DirectLogoutEvent
import io.element.android.features.logout.impl.ui.LogoutActionDialog
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.di.SessionScope

/** Leveragers: the sign-out from the settings, only dialogs over the screen it was started from. */
@ContributesNode(SessionScope::class)
@AssistedInject
class LeveragersLogoutNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: LeveragersLogoutPresenter,
) : Node(buildContext, plugins = plugins) {
    private val callback: LogoutEntryPoint.Callback = callback()

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()
        Box(modifier = modifier)
        LogoutActionDialog(
            state = state.logoutAction,
            showProgressDialog = true,
            onConfirmClick = { state.eventSink(DirectLogoutEvent.Logout(ignoreSdkError = false, skipConfirmation = false)) },
            onForceLogoutClick = { state.eventSink(DirectLogoutEvent.Logout(ignoreSdkError = true, skipConfirmation = false)) },
            onDismissDialog = callback::onDismiss,
        )
    }
}
