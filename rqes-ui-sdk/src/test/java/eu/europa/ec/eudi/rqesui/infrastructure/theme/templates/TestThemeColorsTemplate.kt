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
import eu.europa.ec.eudi.rqesui.infrastructure.theme.templates.ThemeColorsTemplate.Companion.toColorScheme
import org.junit.Assert.assertEquals
import org.junit.Test

class TestThemeColorsTemplate {

    @Test
    fun `Given a colour for each role, When toColorScheme is called, Then the fixed colours stay apart`() {
        // Given
        val template = ThemeColorsTemplate(
            primary = 0xFF000001,
            onPrimary = 0xFF000002,
            primaryContainer = 0xFF000003,
            onPrimaryContainer = 0xFF000004,
            inversePrimary = 0xFF000005,
            secondary = 0xFF000006,
            onSecondary = 0xFF000007,
            secondaryContainer = 0xFF000008,
            onSecondaryContainer = 0xFF000009,
            tertiary = 0xFF00000A,
            onTertiary = 0xFF00000B,
            tertiaryContainer = 0xFF00000C,
            onTertiaryContainer = 0xFF00000D,
            background = 0xFF00000E,
            onBackground = 0xFF00000F,
            surface = 0xFF000010,
            onSurface = 0xFF000011,
            surfaceVariant = 0xFF000012,
            onSurfaceVariant = 0xFF000013,
            surfaceTint = 0xFF000014,
            inverseSurface = 0xFF000015,
            inverseOnSurface = 0xFF000016,
            error = 0xFF000017,
            onError = 0xFF000018,
            errorContainer = 0xFF000019,
            onErrorContainer = 0xFF00001A,
            outline = 0xFF00001B,
            outlineVariant = 0xFF00001C,
            scrim = 0xFF00001D,
            surfaceBright = 0xFF00001E,
            surfaceDim = 0xFF00001F,
            surfaceContainer = 0xFF000020,
            surfaceContainerHigh = 0xFF000021,
            surfaceContainerHighest = 0xFF000022,
            surfaceContainerLow = 0xFF000023,
            surfaceContainerLowest = 0xFF000024,
            primaryFixed = 0xFF000025,
            primaryFixedDim = 0xFF000026,
            onPrimaryFixed = 0xFF000027,
            onPrimaryFixedVariant = 0xFF000028,
            secondaryFixed = 0xFF000029,
            secondaryFixedDim = 0xFF00002A,
            onSecondaryFixed = 0xFF00002B,
            onSecondaryFixedVariant = 0xFF00002C,
            tertiaryFixed = 0xFF00002D,
            tertiaryFixedDim = 0xFF00002E,
            onTertiaryFixed = 0xFF00002F,
            onTertiaryFixedVariant = 0xFF000030,
        )

        // When
        val result = template.toColorScheme()

        // Then
        assertEquals(Color(0xFF00002D), result.tertiaryFixed)
        assertEquals(Color(0xFF00002E), result.tertiaryFixedDim)
    }
}
