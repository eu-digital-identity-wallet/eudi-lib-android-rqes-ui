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

package eu.europa.ec.eudi.rqesui.domain.interactor

import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesAuthorizeServicePartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesGetCertificatesPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesGetCredentialAuthorizationUrlPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesGetSelectedQtspPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.RqesController
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.domain.extension.toUriOrEmpty
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.CertificateData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.QtspData
import eu.europa.ec.eudi.rqesui.infrastructure.provider.ResourceProvider
import eu.europa.ec.eudi.rqesui.util.CoroutineTestRule
import eu.europa.ec.eudi.rqesui.util.mockedAuthorizationUrl
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithMessage
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithNoMessage
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorMessage
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorTitle
import eu.europa.ec.eudi.rqesui.util.mockedPlainFailureMessage
import eu.europa.ec.eudi.rqesui.util.runTest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestOptionsSelectionInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var eudiController: RqesController

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var rqesService: RQESService

    @Mock
    private lateinit var rqesServiceAuthorized: RQESService.Authorized

    @Mock
    private lateinit var qtspData: QtspData

    @Mock
    private lateinit var certificateData: CertificateData

    private lateinit var closeable: AutoCloseable
    private lateinit var interactor: OptionsSelectionInteractor

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        interactor = OptionsSelectionInteractorImpl(
            eudiRqesController = eudiController,
            resourceProvider = resourceProvider
        )
        whenever(resourceProvider.genericErrorMessage())
            .thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.genericErrorTitle())
            .thenReturn(mockedGenericErrorTitle)
        runBlocking {
            whenever(eudiController.runInSession<Any>(any())).doSuspendableAnswer {
                it.getArgument<suspend () -> Any>(0).invoke()
            }
        }
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getQtsps
    @Test
    fun `Given an eudiController, When getQtsps is called, Then getQtsps of the eudiController is called`() {
        // When
        interactor.getQtsps()

        // Then
        verify(eudiController, times(1))
            .getQtsps()
    }
    //endregion

    //region getRemoteOrLocalFile
    @Test
    fun `Given a controller, When getRemoteOrLocalFile is called, Then controller getRemoteOrLocalFile is called`() {
        coroutineRule.runTest {
            // When
            interactor.getRemoteOrLocalFile()

            // Then
            verify(eudiController, times(1))
                .getRemoteOrLocalFile()
        }
    }
    //endregion

    //region updateQtspUserSelection
    @Test
    fun `Given a controller, When updateQtspUserSelection is called, Then controller setSelectedQtsp is called`() {
        // When
        interactor.updateQtspUserSelection(qtspData)

        // Then
        verify(eudiController, times(1))
            .setSelectedQtsp(qtspData)
    }
    //endregion

    //region getServiceAuthorizationUrl
    @Test
    fun `Given a controller, When getServiceAuthorizationUrl is called, Then controller getServiceAuthorizationUrl is called`() =
        coroutineRule.runTest {
            // When
            interactor.getServiceAuthorizationUrl(rqesService)

            // Then
            verify(eudiController, times(1))
                .getServiceAuthorizationUrl(rqesService)
        }
    //endregion

    //region authorizeServiceAndFetchCertificates
    @Test
    fun `Given service authorization and certificate fetch succeed, When authorizeServiceAndFetchCertificates is called, Then return Success`() =
        coroutineRule.runTest {
            // Given
            val certificateDataList = listOf(certificateData)
            mockAuthorizeServiceCall(
                EudiRqesAuthorizeServicePartialState.Success(authorizedService = rqesServiceAuthorized)
            )
            mockGetAvailableCertificatesCall(
                EudiRqesGetCertificatesPartialState.Success(certificates = certificateDataList)
            )

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertTrue(result is OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Success)
            assertEquals(
                certificateDataList,
                (result as OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Success).certificates
            )
        }

    /**
     * 1. The service is authorized, and its certificates are on the screen.
     * 2. A redirect that nobody waits for makes the SDK show this step again.
     *
     * Expected result:
     * The certificates are fetched with the same authorization, because its code works only once.
     */
    @Test
    fun `Given an authorized service, When authorizeServiceAndFetchCertificates is called again, Then the authorization is reused`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.getAuthorizedService()).thenReturn(rqesServiceAuthorized)
            mockGetAvailableCertificatesCall(
                EudiRqesGetCertificatesPartialState.Success(certificates = listOf(certificateData))
            )

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertEquals(
                OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Success(
                    certificates = listOf(certificateData)
                ),
                result
            )
            verify(eudiController, never()).authorizeService()
        }

    @Test
    fun `Given the session ends, When authorizeServiceAndFetchCertificates is called, Then it is cancelled without a result`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.runInSession<Any>(any()))
                .thenThrow(CancellationException(mockedPlainFailureMessage))
            val results =
                mutableListOf<OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState>()

            // When
            val authorization = launch {
                results += interactor.authorizeServiceAndFetchCertificates()
            }
            authorization.join()

            // Then
            assertTrue(authorization.isCancelled)
            assertTrue(results.isEmpty())
        }

    @Test
    fun `Given that service authorization fails, When authorizeServiceAndFetchCertificates is called, Then return Failure`() =
        coroutineRule.runTest {
            // Given
            val error = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            mockAuthorizeServiceCall(
                EudiRqesAuthorizeServicePartialState.Failure(error)
            )

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertTrue(result is OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure)
            assertEquals(
                error,
                (result as OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure).error
            )
        }

    @Test
    fun `Given service authorization fails with exception thrown, When authorizeServiceAndFetchCertificates is called, Then Case 3 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.authorizeService())
                .thenThrow(mockedExceptionWithMessage)

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertTrue(result is OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure)
            assertEquals(
                mockedExceptionWithMessage.message,
                (result as OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure).error.message
            )
        }

    @Test
    fun `Given service authorization succeeds but certificate fetch fails, When authorizeServiceAndFetchCertificates is called, Then return Failure`() =
        coroutineRule.runTest {
            // Given
            val error = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            mockAuthorizeServiceCall(
                EudiRqesAuthorizeServicePartialState.Success(authorizedService = rqesServiceAuthorized)
            )
            mockGetAvailableCertificatesCall(
                EudiRqesGetCertificatesPartialState.Failure(error = error)
            )

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertTrue(result is OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure)
            assertEquals(
                error,
                (result as OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure).error
            )
        }
    //endregion

    //region getSelectedQtsp
    @Test
    fun `Given a QTSP is selected, When getSelectedQtsp is called, Then return Success`() {
        // Given
        whenever(eudiController.getSelectedQtsp())
            .thenReturn(EudiRqesGetSelectedQtspPartialState.Success(qtsp = qtspData))

        // When
        val result = interactor.getSelectedQtsp()

        // Then
        assertTrue(result is OptionsSelectionInteractorGetSelectedQtspPartialState.Success)
        with(result as OptionsSelectionInteractorGetSelectedQtspPartialState.Success) {
            assertEquals(qtspData, selectedQtsp)
        }
    }

    @Test
    fun `Given reading the selected QTSP throws without a message, When getSelectedQtsp is called, Then return Failure with the generic message`() {
        // Given
        whenever(eudiController.getSelectedQtsp()).thenThrow(mockedExceptionWithNoMessage)

        // When
        val result = interactor.getSelectedQtsp()

        // Then
        assertTrue(result is OptionsSelectionInteractorGetSelectedQtspPartialState.Failure)
        with((result as OptionsSelectionInteractorGetSelectedQtspPartialState.Failure).error) {
            assertEquals(mockedGenericErrorTitle, title)
            assertEquals(mockedGenericErrorMessage, message)
        }
    }

    @Test
    fun `Given selected QTSP retrieval fails, When getSelectedQtsp is called, Then return Failure`() {
        // Given
        val failureError =
            EudiRQESUiError(title = mockedGenericErrorTitle, message = mockedPlainFailureMessage)
        whenever(eudiController.getSelectedQtsp())
            .thenReturn(EudiRqesGetSelectedQtspPartialState.Failure(error = failureError))

        // When
        val result = interactor.getSelectedQtsp()

        // Then
        assertTrue(result is OptionsSelectionInteractorGetSelectedQtspPartialState.Failure)
        assertEquals(
            failureError,
            (result as OptionsSelectionInteractorGetSelectedQtspPartialState.Failure).error
        )
    }
    //endregion

    //region getCredentialAuthorizationUrl
    @Test
    fun `Given authorized service exists, When getCredentialAuthorizationUrl called, Then return Success`() =
        coroutineRule.runTest {
            // Given
            val successResponse = EudiRqesGetCredentialAuthorizationUrlPartialState.Success(
                authorizationUrl = mockedAuthorizationUrl.toUriOrEmpty()
            )
            whenever(eudiController.getAuthorizedService()).thenReturn(rqesServiceAuthorized)
            mockGetCredentialAuthorizationUrlCall(successResponse)

            // When
            val result = interactor.getCredentialAuthorizationUrl(certificateData)

            // Then
            assertEquals(successResponse, result)
        }

    @Test
    fun `Given getAuthorizedService returns null, When getCredentialAuthorizationUrl called, Then return Failure with generic message`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.getAuthorizedService())
                .thenReturn(null)
            whenever(resourceProvider.genericErrorMessage())
                .thenReturn(mockedGenericErrorMessage)

            // When
            val result = interactor.getCredentialAuthorizationUrl(certificateData)

            // Then
            assertTrue(result is EudiRqesGetCredentialAuthorizationUrlPartialState.Failure)
            assertEquals(
                mockedGenericErrorMessage,
                (result as EudiRqesGetCredentialAuthorizationUrlPartialState.Failure).error.message
            )
        }

    @Test
    fun `Given getCredentialAuthorizationUrl returns Failure, When getCredentialAuthorizationUrl is called, Then Failure state is returned`() =
        coroutineRule.runTest {
            // Given
            val expectedError = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            val failureResponse = EudiRqesGetCredentialAuthorizationUrlPartialState.Failure(
                error = expectedError
            )

            whenever(eudiController.getAuthorizedService())
                .thenReturn(rqesServiceAuthorized)
            whenever(
                eudiController.getCredentialAuthorizationUrl(
                    authorizedService = rqesServiceAuthorized,
                    certificateData = certificateData
                )
            ).thenReturn(failureResponse)

            // When
            val result = interactor.getCredentialAuthorizationUrl(certificateData)

            // Then
            assertTrue(result is EudiRqesGetCredentialAuthorizationUrlPartialState.Failure)
            assertEquals(
                expectedError,
                (result as EudiRqesGetCredentialAuthorizationUrlPartialState.Failure).error
            )
        }

    // Case 4: exception is thrown inside runCatching — exercises the getOrElse fallback path.
    // Expected Result:
    // 1. Failure with the exception's message is returned.
    @Test
    fun `Given getAuthorizedService throws, When getCredentialAuthorizationUrl is called, Then Failure via getOrElse is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.getAuthorizedService())
                .thenThrow(mockedExceptionWithMessage)

            // When
            val result = interactor.getCredentialAuthorizationUrl(certificateData)

            // Then
            assertTrue(result is EudiRqesGetCredentialAuthorizationUrlPartialState.Failure)
            assertEquals(
                mockedExceptionWithMessage.message,
                (result as EudiRqesGetCredentialAuthorizationUrlPartialState.Failure).error.message
            )
        }

    // Case 5: exception without message — exercises the elvis fallback to generic error message.
    @Test
    fun `Given getAuthorizedService throws without message, When getCredentialAuthorizationUrl is called, Then Failure with generic message is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.getAuthorizedService())
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            val result = interactor.getCredentialAuthorizationUrl(certificateData)

            // Then
            assertTrue(result is EudiRqesGetCredentialAuthorizationUrlPartialState.Failure)
            assertEquals(
                mockedGenericErrorMessage,
                (result as EudiRqesGetCredentialAuthorizationUrlPartialState.Failure).error.message
            )
        }

    // Case 6: authorizeServiceAndFetchCertificates exception without message — exercises the
    // elvis fallback to generic error message.
    @Test
    fun `Given authorizeService throws without message, When authorizeServiceAndFetchCertificates is called, Then Failure with generic message is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiController.authorizeService()).thenThrow(mockedExceptionWithNoMessage)

            // When
            val result = interactor.authorizeServiceAndFetchCertificates()

            // Then
            assertTrue(result is OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure)
            assertEquals(
                mockedGenericErrorMessage,
                (result as OptionsSelectionInteractorAuthorizeServiceAndFetchCertificatesPartialState.Failure).error.message
            )
        }
    //endregion

    //region Helper Functions
    private suspend fun mockAuthorizeServiceCall(response: EudiRqesAuthorizeServicePartialState) {
        whenever(eudiController.authorizeService()).thenReturn(response)
    }

    private suspend fun mockGetAvailableCertificatesCall(response: EudiRqesGetCertificatesPartialState) {
        whenever(eudiController.getAvailableCertificates(rqesServiceAuthorized))
            .thenReturn(response)
    }

    private suspend fun mockGetCredentialAuthorizationUrlCall(
        response: EudiRqesGetCredentialAuthorizationUrlPartialState
    ) {
        whenever(
            eudiController.getCredentialAuthorizationUrl(
                authorizedService = rqesServiceAuthorized,
                certificateData = certificateData
            )
        ).thenReturn(response)
    }
    //endregion
}