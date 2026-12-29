/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package io.element.android.features.home.impl.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import io.element.android.appconfig.ApplicationConfig
import io.element.android.features.home.impl.R
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The native graphics give the texts their real width. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w411dp-h891dp-420dpi")
class LeveragersHomeBrandTest : RobolectricTest() {
    @Test
    fun `the signature of the brand gives its place to the name when both don't fit`() {
        for ((fontScale, width, showsTagline) in listOf(Triple(1f, 353, true), Triple(1.3f, 353, true), Triple(2f, 353, false), Triple(2f, 275, false))) {
            runAndroidComposeUiTest<ComponentActivity> {
                setSafeContent {
                    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                        Box(Modifier.width(width.dp)) {
                            LeveragersHomeBrand(Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
                val tagline = onNodeWithText(activity!!.getString(R.string.screen_roomlist_brand_tagline), useUnmergedTree = true)
                if (showsTagline) tagline.assertIsDisplayed() else tagline.assertIsNotDisplayed()
                val name = onNodeWithText(ApplicationConfig.PRODUCTION_APPLICATION_NAME, useUnmergedTree = true)
                name.assertIsDisplayed()
                val layouts = mutableListOf<TextLayoutResult>()
                name.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
                assertThat(layouts.single().hasVisualOverflow).isFalse()
                assertThat(layouts.single().lineCount).isEqualTo(1)
                assertThat(name.getBoundsInRoot().right).isAtMost((width - 16).dp)
            }
        }
    }
}
