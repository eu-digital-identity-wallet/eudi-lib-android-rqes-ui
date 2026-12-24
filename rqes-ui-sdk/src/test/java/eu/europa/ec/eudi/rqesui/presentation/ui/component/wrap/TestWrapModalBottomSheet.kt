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

package eu.europa.ec.eudi.rqesui.presentation.ui.component.wrap

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, ExperimentalMaterial3Api::class)
class TestWrapModalBottomSheet {

    /**
     * 1. The user touches the sheet while it closes, which interrupts its animation.
     *
     * Expected result:
     * The sheet is removed although its state still says that it is open.
     */
    @Test
    fun `Given a sheet that closes, When its animation is interrupted, Then the sheet is removed`() =
        runTest {
            // Given
            var removals = 0
            val sheetState = SheetState(
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
                positionalThreshold = { 0f },
                velocityThreshold = { 0f },
                initialValue = SheetValue.Expanded,
            )
            val interruptedScope = this + Job().apply { cancel() }

            // When
            sheetState.hide(interruptedScope) { removals++ }
            runCurrent()

            // Then
            assertTrue(sheetState.isVisible)
            assertEquals(1, removals)
        }
}
