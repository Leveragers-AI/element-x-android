/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.features.ftue.impl.sessionverification.choosemode

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.bumble.appyx.core.modality.BuildContext
import com.bumble.appyx.core.node.Node
import com.bumble.appyx.core.plugin.Plugin
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedInject
import io.element.android.annotations.ContributesNode
import io.element.android.appconfig.LeveragersConfig
import io.element.android.libraries.architecture.NodeInputs
import io.element.android.libraries.architecture.Presenter
import io.element.android.libraries.architecture.callback
import io.element.android.libraries.architecture.inputs
import io.element.android.libraries.di.SessionScope

@ContributesNode(SessionScope::class)
@AssistedInject
class ChooseSelfVerificationModeNode(
    @Assisted buildContext: BuildContext,
    @Assisted plugins: List<Plugin>,
    private val presenter: Presenter<ChooseSelfVerificationModeState>,
) : Node(buildContext, plugins = plugins) {
    interface Callback : Plugin {
        fun navigateToUseAnotherDevice()
        fun navigateToUseRecoveryKey()
        fun navigateToResetKey()
        fun navigateToLearnMoreAboutEncryption()
        fun onSignOut()
    }

    /** Leveragers: see FtueSessionVerificationFlowNode.NavTarget.Root. */
    data class Inputs(
        val hasRecoveryKeyFailed: Boolean,
    ) : NodeInputs

    private val callback: Callback = callback()
    private val inputs: Inputs = inputs()

    @Composable
    override fun View(modifier: Modifier) {
        val state = presenter.present()

        // Leveragers: the choice as on Element Web, without identity reset.
        if (LeveragersConfig.HAS_BRANDED_IDENTITY_CONFIRMATION) {
            LeveragersChooseSelfVerificationModeView(
                state = state,
                hasRecoveryKeyFailed = inputs.hasRecoveryKeyFailed,
                onUseAnotherDevice = callback::navigateToUseAnotherDevice,
                onUseRecoveryKey = callback::navigateToUseRecoveryKey,
                onSignOut = callback::onSignOut,
                modifier = modifier,
            )
            return
        }
        ChooseSelfVerificationModeView(
            state = state,
            onUseAnotherDevice = callback::navigateToUseAnotherDevice,
            onUseRecoveryKey = callback::navigateToUseRecoveryKey,
            onResetKey = callback::navigateToResetKey,
            onLearnMore = callback::navigateToLearnMoreAboutEncryption,
            onSignOut = callback::onSignOut,
            modifier = modifier,
        )
    }
}
