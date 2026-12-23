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

package eu.europa.ec.eudi.rqesui.presentation.ui.view_document

import android.net.Uri
import eu.europa.ec.eudi.rqesui.domain.entities.localization.LocalizableKey
import eu.europa.ec.eudi.rqesui.domain.serializer.UiSerializer
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.DocumentData
import eu.europa.ec.eudi.rqesui.infrastructure.provider.ResourceProvider
import eu.europa.ec.eudi.rqesui.presentation.entities.config.ViewDocumentUiConfig
import eu.europa.ec.eudi.rqesui.util.CoroutineTestRule
import eu.europa.ec.eudi.rqesui.util.mockedDocumentName
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorMessage
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorTitle
import eu.europa.ec.eudi.rqesui.util.mockedLocalFileUri
import eu.europa.ec.eudi.rqesui.util.mockedSerializedConfig
import eu.europa.ec.eudi.rqesui.util.runFlowTest
import eu.europa.ec.eudi.rqesui.util.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.assertNotNull

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestViewDocumentViewModel {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var uiSerializer: UiSerializer

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    private lateinit var viewModel: ViewDocumentViewModel

    private lateinit var autoCloseable: AutoCloseable

    private val documentFileUri = Uri.parse(mockedLocalFileUri)

    private val deserializedConfig = ViewDocumentUiConfig(
        isSigned = true,
        documentData = DocumentData(
            documentName = mockedDocumentName,
            uri = documentFileUri
        )
    )

    @Before
    fun setUp() {
        autoCloseable = MockitoAnnotations.openMocks(this)
        whenever(
            uiSerializer.fromBase64(
                payload = mockedSerializedConfig,
                model = ViewDocumentUiConfig::class.java,
                parser = ViewDocumentUiConfig.Parser
            )
        ).thenReturn(deserializedConfig)

        viewModel = ViewDocumentViewModel(
            uiSerializer = uiSerializer,
            resourceProvider = resourceProvider,
            serializedViewDocumentUiConfig = mockedSerializedConfig
        )
        mockLocalizedStrings(resourceProvider)
    }

    @After
    fun after() {
        autoCloseable.close()
    }

    //region setInitialState
    // Case 1
    // Function setInitialState() is called to initialize the ViewModel's state.
    // Case 1 Expected Result:
    // 1. The isLoading field is set to true.
    // 2. The config field is populated with the deserialized ViewDocumentUiConfig.
    // 3. The buttonText field is set to the localized string for Close.
    @Test
    fun `Given Case 1, When setInitialState is called, Then the expected result is returned`() {
        // Given
        whenever(
            uiSerializer.fromBase64(
                payload = mockedSerializedConfig,
                model = ViewDocumentUiConfig::class.java,
                parser = ViewDocumentUiConfig.Parser
            )
        ).thenReturn(deserializedConfig)

        // When
        val initialState = viewModel.setInitialState()

        // Then
        assertEquals(true, initialState.isLoading)
        assertEquals(deserializedConfig, initialState.config)
        assertEquals(
            resourceProvider.getLocalizedString(LocalizableKey.Close),
            initialState.buttonText
        )
    }

    // Case 2
    // Function setInitialState() is called when the deserialization returns null.
    // Case 2 Expected Result:
    // 1. A RuntimeException should be thrown.
    @Test
    fun `Given Case 2, When setInitialState is called, Then the expected result is returned`() {
        // Given
        whenever(
            uiSerializer.fromBase64(
                payload = mockedSerializedConfig,
                model = ViewDocumentUiConfig::class.java,
                parser = ViewDocumentUiConfig.Parser
            )
        ).thenReturn(null)

        // Then
        assertThrows(RuntimeException::class.java) {
            viewModel.setInitialState()
        }
    }
    //endregion

    //region handleEvents
    // Case 1
    // Function handleEvents() is called with Event.Pop as argument.
    // Case 1 Expected Result:
    // 1. The effect should trigger an `Effect.Navigation.Pop` action.
    @Test
    fun `Given Case 1, When handleEvents is called, Then the expected result is returned`() =
        coroutineRule.runTest {
            // When
            viewModel.handleEvents(Event.Pop)

            // Then
            viewModel.effect.runFlowTest {
                val expectedResult = Effect.Navigation.Pop
                assertEquals(expectedResult, awaitItem())
            }
        }
    //endregion

    //region setEvent
    // Case 1
    // Function setEvent() is called with an Event.Pop event.
    // Case 1 Expected Result:
    // 1. The effect should trigger an `Effect.Navigation.Pop` action.
    @Test
    fun `Given Case 1, When setEvent is called, Then the expected result is returned`() =
        coroutineRule.runTest {
            // When
            viewModel.setEvent(Event.Pop)

            // Then
            viewModel.effect.runFlowTest {
                val expectedResult = Effect.Navigation.Pop
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 2
    // Function setEvent() is called with an Event.BottomBarButtonPressed event.
    // Case 2 Expected Result:
    // 1. The effect should trigger an `Effect.Navigation.Pop` action.
    @Test
    fun `Given Case 2, When setEvent is called, Then the expected result is returned`() =
        coroutineRule.runTest {
            // When
            viewModel.setEvent(Event.BottomBarButtonPressed)

            // Then
            viewModel.effect.runFlowTest {
                val expectedResult = Effect.Navigation.Pop
                assertEquals(expectedResult, awaitItem())
            }
        }

    // Case 3
    // Function setEvent() is called with an Event.LoadingStateChanged event where isLoading is set to false.
    // Case 3 Expected Result:
    // 1. The view state should be updated with the a loading state value of false.
    @Test
    fun `Given Case 3, When setEvent is called, Then the expected result is returned`() {
        // When
        viewModel.setEvent(
            Event.LoadingStateChanged(isLoading = false)
        )

        // Then
        val expectedState = false
        assertEquals(expectedState, viewModel.viewState.value.isLoading)
    }

    // Case 4
    // Function setEvent() is called with an Event.DocumentLoadFailed event.
    // Case 4 Expected Result:
    // 1. The loader is hidden and the error is shown.
    // 2. The cancel action dismisses the error and triggers an `Effect.Navigation.Pop` action.
    @Test
    fun `Given Case 4, When the document fails to load, Then the error is shown and can be left`() =
        coroutineRule.runTest {
            // Given
            mockGenericError()

            // When
            viewModel.setEvent(Event.DocumentLoadFailed)

            // Then
            val error = viewModel.viewState.value.error
            assertNotNull(error)
            assertEquals(mockedGenericErrorTitle, error.errorTitle)
            assertEquals(mockedGenericErrorMessage, error.errorSubTitle)
            assertFalse(viewModel.viewState.value.isLoading)

            // When
            error.onCancel()

            // Then
            assertNull(viewModel.viewState.value.error)
            viewModel.effect.runFlowTest {
                assertEquals(Effect.Navigation.Pop, awaitItem())
            }
        }

    // Case 5
    // The document failed to load and the user tries again.
    // Case 5 Expected Result:
    // 1. The error is dismissed and the loader is shown.
    @Test
    fun `Given Case 5, When the user tries again, Then the document is loaded again`() =
        coroutineRule.runTest {
            // Given
            mockGenericError()
            viewModel.setEvent(Event.DocumentLoadFailed)

            // When
            viewModel.viewState.value.error?.onRetry?.invoke()

            // Then
            assertNull(viewModel.viewState.value.error)
            assertTrue(viewModel.viewState.value.isLoading)
        }
    //endregion

    // region of helper functions
    private fun mockGenericError() {
        whenever(resourceProvider.genericErrorTitle()).thenReturn(mockedGenericErrorTitle)
        whenever(resourceProvider.genericErrorMessage()).thenReturn(mockedGenericErrorMessage)
    }

    private fun mockLocalizedStrings(resourceProvider: ResourceProvider) {
        LocalizableKey.entries.forEach { key ->
            whenever(resourceProvider.getLocalizedString(key)).thenReturn(key.defaultTranslation())
        }
    }
    //endregion
}