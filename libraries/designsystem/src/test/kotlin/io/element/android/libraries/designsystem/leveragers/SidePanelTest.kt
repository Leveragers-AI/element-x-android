/*
 * Copyright (c) 2026 Element Creations Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.libraries.designsystem.leveragers

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SidePanelTest {
    private val sidePanel = SidePanel()

    @Test
    fun `a drag to the right opens the panel when it is long or fast enough`() {
        assertThat(isOpenAfterDrag(translation = 200f, velocity = 0f)).isTrue()
        assertThat(isOpenAfterDrag(translation = 40f, velocity = 800f)).isTrue()
        assertThat(isOpenAfterDrag(translation = 60f, velocity = 0f)).isFalse()
        assertThat(isOpenAfterDrag(translation = 200f, velocity = -800f)).isFalse()
    }

    @Test
    fun `a drag to the left closes the panel when it is long or fast enough`() {
        assertThat(isOpenAfterDrag(translation = -200f, velocity = 0f, wasOpen = true)).isFalse()
        assertThat(isOpenAfterDrag(translation = -40f, velocity = -800f, wasOpen = true)).isFalse()
        assertThat(isOpenAfterDrag(translation = -60f, velocity = 0f, wasOpen = true)).isTrue()
        assertThat(isOpenAfterDrag(translation = 200f, velocity = 0f, wasOpen = true)).isTrue()
    }

    @Test
    fun `a cancelled drag changes nothing`() {
        sidePanel.open()
        sidePanel.drag(-300f)
        sidePanel.cancelDrag()
        assertThat(sidePanel.isOpen).isTrue()
        assertThat(sidePanel.dragTranslation).isNull()
    }

    private fun isOpenAfterDrag(translation: Float, velocity: Float, wasOpen: Boolean = false): Boolean {
        if (wasOpen) sidePanel.open() else sidePanel.close()
        sidePanel.drag(translation)
        sidePanel.endDrag(velocity)
        assertThat(sidePanel.dragTranslation).isNull()
        return sidePanel.isOpen
    }
}
