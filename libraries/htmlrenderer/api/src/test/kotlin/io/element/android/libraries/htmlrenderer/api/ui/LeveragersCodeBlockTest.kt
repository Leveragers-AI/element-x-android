/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.libraries.htmlrenderer.api.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.unit.dp
import io.element.android.libraries.designsystem.preview.ElementPreview
import io.element.android.tests.testutils.robolectric.RobolectricTest
import org.junit.Test

class LeveragersCodeBlockTest : RobolectricTest() {
    @Test
    fun `the copy button is a 20 dp icon at the default text size`() = runAndroidComposeUiTest<ComponentActivity> {
        setCodeBlock()
        onNodeWithContentDescription("Copy")
            .assertWidthIsEqualTo(20.dp)
            .assertHeightIsEqualTo(20.dp)
    }

    @Test
    fun `a tap next to the copy icon, within 48 dp, copies`() = runAndroidComposeUiTest<ComponentActivity> {
        setCodeBlock()
        val tapOutsideIcon = with(density) { Offset(x = -10.dp.toPx(), y = 10.dp.toPx()) }
        onNodeWithContentDescription("Copy").performTouchInput { click(tapOutsideIcon) }
        onNodeWithContentDescription("Copied").assertExists()
    }

    @Test
    fun `a tap beyond the 48 dp touch target doesn't copy`() = runAndroidComposeUiTest<ComponentActivity> {
        setCodeBlock()
        // The touch target reaches 14 dp past each side of the 20 dp icon.
        val tapFarFromIcon = with(density) { Offset(x = -20.dp.toPx(), y = 10.dp.toPx()) }
        onNodeWithContentDescription("Copy").performTouchInput { click(tapFarFromIcon) }
        onNodeWithContentDescription("Copy").assertExists()
    }

    private fun AndroidComposeUiTest<ComponentActivity>.setCodeBlock() {
        setContent {
            ElementPreview {
                LeveragersCodeBlock(code = "print(\"Hello\")", language = "Python", isDraft = false)
            }
        }
    }
}
