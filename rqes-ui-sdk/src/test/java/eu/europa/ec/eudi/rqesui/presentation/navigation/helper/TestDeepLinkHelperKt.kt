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

package eu.europa.ec.eudi.rqesui.presentation.navigation.helper

import org.junit.Assert.assertEquals
import org.junit.Test

class TestDeepLinkHelperKt {

    //region generateComposableArguments
    @Test
    fun `Given no arguments, When generateComposableArguments is called, Then an empty string is returned`() {
        // When
        val arguments = generateComposableArguments(emptyMap<String, String>())

        // Then
        assertEquals("", arguments)
    }

    @Test
    fun `Given one argument, When generateComposableArguments is called, Then a query of one pair is returned`() {
        // When
        val arguments = generateComposableArguments(mapOf("screen" to "OPTIONS_SELECTION"))

        // Then
        assertEquals("?screen=OPTIONS_SELECTION", arguments)
    }

    @Test
    fun `Given several arguments, When generateComposableArguments is called, Then they are joined in order`() {
        // Given
        val values = linkedMapOf("screen" to "SUCCESS", "documentName" to "doc.pdf", "step" to "2")

        // When
        val arguments = generateComposableArguments(values)

        // Then
        assertEquals("?screen=SUCCESS&documentName=doc.pdf&step=2", arguments)
    }
    //endregion
}
