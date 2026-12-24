/*
 * Copyright (c) 2026 European Commission
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package eu.europa.ec.eudi.rqesui.infrastructure.theme.templates

import androidx.compose.ui.graphics.Color
import eu.europa.ec.eudi.rqesui.infrastructure.theme.templates.ThemeTextStyle.Companion.toTextStyle
import org.junit.Assert.assertEquals
import org.junit.Test

class TestThemeTypographyTemplate {

    @Test
    fun `Given a text colour, When toTextStyle is called, Then the background stays unspecified`() {
        // Given
        val style = ThemeTextStyle(color = 0xFF1D1B20)

        // When
        val result = style.toTextStyle()

        // Then
        assertEquals(Color(0xFF1D1B20), result.color)
        assertEquals(Color.Unspecified, result.background)
    }

    @Test
    fun `Given a text colour and a background, When toTextStyle is called, Then each is used for itself`() {
        // Given
        val style = ThemeTextStyle(color = 0xFF1D1B20, background = 0xFFFFFFFF)

        // When
        val result = style.toTextStyle()

        // Then
        assertEquals(Color(0xFF1D1B20), result.color)
        assertEquals(Color.White, result.background)
    }
}
