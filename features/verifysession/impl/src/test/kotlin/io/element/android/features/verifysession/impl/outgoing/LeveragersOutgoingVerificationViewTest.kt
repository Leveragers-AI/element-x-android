/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.verifysession.impl.outgoing

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.verifysession.impl.ui.aEmojisSessionVerificationData
import io.element.android.libraries.architecture.AsyncData
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.pressBackKey
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class LeveragersOutgoingVerificationViewTest : RobolectricTest() {
    @Test
    fun `back once the symbols are confirmed withdraws the request`() = runAndroidComposeUiTest {
        val eventsRecorder = EventsRecorder<OutgoingVerificationViewEvent>()
        ensureCalledOnce { onBack ->
            setContent {
                LeveragersOutgoingVerificationView(
                    state = aLeveragersOutgoingVerificationState(
                        step = OutgoingVerificationState.Step.Verifying(aEmojisSessionVerificationData(), AsyncData.Loading()),
                        eventSink = eventsRecorder,
                    ),
                    onFinish = {},
                    onBack = onBack,
                )
            }
            pressBackKey()
        }
        eventsRecorder.assertSingle(OutgoingVerificationViewEvent.Cancel)
    }
}
