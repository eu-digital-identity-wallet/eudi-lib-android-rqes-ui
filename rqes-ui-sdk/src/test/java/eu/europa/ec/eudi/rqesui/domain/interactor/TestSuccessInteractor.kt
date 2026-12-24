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

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqes.core.SignedDocuments
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesAuthorizeCredentialPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesGetSelectedFilePartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesGetSelectedQtspPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesSaveSignedDocumentsPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesSignDocumentsPartialState
import eu.europa.ec.eudi.rqesui.domain.controller.RqesController
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.DocumentData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.QtspData
import eu.europa.ec.eudi.rqesui.infrastructure.provider.ResourceProvider
import eu.europa.ec.eudi.rqesui.util.CoroutineTestRule
import eu.europa.ec.eudi.rqesui.util.mockedDocumentName
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithMessage
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithNoMessage
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorMessage
import eu.europa.ec.eudi.rqesui.util.mockedGenericErrorTitle
import eu.europa.ec.eudi.rqesui.util.mockedPlainFailureMessage
import eu.europa.ec.eudi.rqesui.util.mockedUri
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
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestSuccessInteractor {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    private lateinit var interactor: SuccessInteractor

    @Mock
    private lateinit var resourceProvider: ResourceProvider

    @Mock
    private lateinit var eudiRqesController: RqesController

    @Mock
    private lateinit var credentialAuthorized: RQESService.CredentialAuthorized

    @Mock
    private lateinit var signedDocuments: SignedDocuments

    @Mock
    private lateinit var qtspData: QtspData

    @Mock
    private lateinit var documentData: DocumentData

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var contentResolver: ContentResolver

    @Mock
    private lateinit var cursor: Cursor

    private lateinit var closeable: AutoCloseable

    private val documentFileUri = Uri.parse("content://example.provider/documents/document.pdf")

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        interactor = SuccessInteractorImpl(resourceProvider, eudiRqesController)
        whenever(resourceProvider.genericErrorMessage())
            .thenReturn(mockedGenericErrorMessage)
        whenever(resourceProvider.provideContext()).thenReturn(context)
        whenever(resourceProvider.genericErrorTitle())
            .thenReturn(mockedGenericErrorTitle)
        runBlocking {
            whenever(eudiRqesController.runInSession<Any>(any())).doSuspendableAnswer {
                it.getArgument<suspend () -> Any>(0).invoke()
            }
        }
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getSelectedFileAndQtsp
    // Case 1: Testing when `getSelectedFileAndQtsp` successfully returns a file and Qtsp
    // Case 1 Expected Result:
    // 1. The interactor should call `getSelectedFileAndQtsp` and successfully retrieve both the file and the Qtsp data.
    // 2. The returned result should be of type `SuccessInteractorGetSelectedFileAndQtspPartialState.Success`.
    // 3. The `selectedFile` in the returned result should match the mock `documentData`.
    // 4. The `selectedQtsp` in the returned result should match the mock `qtspData`.
    @Test
    fun `Given Case 1, When getSelectedFileAndQtsp is called, Then Case 1 expected result is returned`() {
        // Given
        mockGetSelectedFileCall(event = EudiRqesGetSelectedFilePartialState.Success(file = documentData))
        mockGetSelectedQtspCall(event = EudiRqesGetSelectedQtspPartialState.Success(qtsp = qtspData))

        // When
        val result = interactor.getSelectedFileAndQtsp()

        // Then
        assertTrue(result is SuccessInteractorGetSelectedFileAndQtspPartialState.Success)
        val success = result as SuccessInteractorGetSelectedFileAndQtspPartialState.Success
        assertEquals(documentData, success.selectedFile)
        assertEquals(qtspData, success.selectedQtsp)
    }

    // Case 2: Testing when `getSelectedFileAndQtsp` fails to retrieve the file and Qtsp
    // Case 2 Expected Result:
    // 1. The interactor should call `getSelectedFileAndQtsp` and handle a failure when retrieving the file.
    // 2. The returned result should be of type `Failure` from `SuccessInteractorGetSelectedFileAndQtspPartialState`.
    // 3. The `error` in the returned result should match the mocked `EudiRQESUiError` with the failure message.
    @Test
    fun `Given Case 2, When getSelectedFileAndQtsp is called, Then Case 2 expected result is returned`() {
        // Given
        val error =
            EudiRQESUiError(title = mockedGenericErrorTitle, message = mockedPlainFailureMessage)
        mockGetSelectedFileCall(event = EudiRqesGetSelectedFilePartialState.Failure(error = error))

        // When
        val result = interactor.getSelectedFileAndQtsp()

        // Then
        assertTrue(result is SuccessInteractorGetSelectedFileAndQtspPartialState.Failure)
        assertEquals(
            error,
            (result as SuccessInteractorGetSelectedFileAndQtspPartialState.Failure).error
        )
    }

    // Case 3: Testing when `getSelectedFileAndQtsp` successfully retrieves the file,
    // but fails to retrieve the Qtsp.
    // Case 3 Expected Result:
    // 1. The interactor should successfully retrieve the file.
    // 2. The interactor should fail when retrieving the Qtsp and handle the error.
    // 3. The returned result should be of type Failure of `SuccessInteractorGetSelectedFileAndQtspPartialState`.
    // 4. The `error` in the returned result should match the mocked `EudiRQESUiError` with the failure message.
    @Test
    fun `Given Case 3, When getSelectedFileAndQtsp is called, Then Case 3 expected result is returned`() {
        // Given
        val error =
            EudiRQESUiError(title = mockedGenericErrorTitle, message = mockedPlainFailureMessage)
        mockGetSelectedFileCall(event = EudiRqesGetSelectedFilePartialState.Success(file = documentData))
        mockGetSelectedQtspCall(event = EudiRqesGetSelectedQtspPartialState.Failure(error = error))

        // When
        val result = interactor.getSelectedFileAndQtsp()

        // Then
        assertTrue(result is SuccessInteractorGetSelectedFileAndQtspPartialState.Failure)
        assertEquals(
            error,
            (result as SuccessInteractorGetSelectedFileAndQtspPartialState.Failure).error
        )
    }

    // Case 4:
    // This test case ensures that the `getOrElse` fallback logic is executed when an exception
    // is thrown during the `getSelectedFile` call
    // Expected Result:
    // 1. The exception is caught and processed within the `getOrElse` block.
    // 2. The result should be a `Failure` with the exception's message included in the error.
    @Test
    fun `Given Case 4, When getSelectedFileAndQtsp is called, Then Case 4 expected result is returned`() {
        // Given
        whenever(eudiRqesController.getSelectedFile())
            .thenThrow(mockedExceptionWithMessage)

        // When
        val result = interactor.getSelectedFileAndQtsp()

        // Then
        assertTrue(result is SuccessInteractorGetSelectedFileAndQtspPartialState.Failure)
        val failure = result as SuccessInteractorGetSelectedFileAndQtspPartialState.Failure
        assertEquals(mockedExceptionWithMessage.message, failure.error.message)
    }

    // Case 5:
    // This test case ensures that the `getOrElse` fallback logic is executed when an exception
    // without a message is thrown during the `getSelectedFile` call. It verifies that the
    // returned `Failure` state contains the generic error message as the error.
    // Expected Result:
    // 1. The exception is caught and processed within the `getOrElse` block.
    // 2. The result should be a `Failure` with the mocked generic error message.
    @Test
    fun `Given Case 5, When getSelectedFileAndQtsp is called, Then Case 5 expected result is returned`() {
        // Given
        whenever(eudiRqesController.getSelectedFile())
            .thenThrow(mockedExceptionWithNoMessage)

        // When
        val result = interactor.getSelectedFileAndQtsp()

        // Then
        assertTrue(result is SuccessInteractorGetSelectedFileAndQtspPartialState.Failure)
        val failure = result as SuccessInteractorGetSelectedFileAndQtspPartialState.Failure
        assertEquals(mockedGenericErrorMessage, failure.error.message)
    }
    //endregion

    //region signAndSaveDocument
    // Case 1 Description:
    // This test verifies the `signAndSaveDocument` function under a success scenario.
    // The method is expected to successfully execute the following steps:
    // 1. Authorize a credential.
    // 2. Sign the document(s) using the authorized credential.
    // 3. Save the signed document(s) to the provided location.
    // Case 1 Expected Result:
    // The function should return a `SuccessInteractorSignAndSaveDocumentPartialState.Success` state
    // with the correct saved document data and all operations should complete successfully.
    @Test
    fun `Given Case 1, When signAndSaveDocument is called, Then Case 1 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            val documents = mapOf(mockedDocumentName to documentFileUri)
            mockAuthorizeCredentialCall(
                response = EudiRqesAuthorizeCredentialPartialState.Success(
                    authorizedCredential = credentialAuthorized
                )
            )
            mockSignDocumentsCall(
                response = EudiRqesSignDocumentsPartialState.Success(
                    signedDocuments = signedDocuments
                )
            )
            mockSaveSignedDocumentsCall(
                documentName = mockedDocumentName,
                signedDocuments = signedDocuments,
                event = EudiRqesSaveSignedDocumentsPartialState.Success(
                    savedDocuments = documents,
                    isRemote = false,
                    redirectUri = null
                )
            )
            mockGetFileNameFromUri()

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Success)
        }

    // Case 2: Testing when `signAndSaveDocument` fails during the credential authorization step.
    // Case 2 Expected Result:
    // 1. The interactor should attempt to authorize the credential via `authorizeCredential`.
    // 2. The authorization should fail and return an error.
    // 3. The returned result from `signAndSaveDocument` should be of type `Failure` from `SuccessInteractorSignAndSaveDocumentPartialState`.
    // 4. The `error` in the returned result should match the mocked error.
    @Test
    fun `Given Case 2, When signAndSaveDocument is called, Then Case 2 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            val error = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            mockAuthorizeCredentialCall(
                response = EudiRqesAuthorizeCredentialPartialState.Failure(
                    error = error
                )
            )

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Failure)
            assertEquals(
                error,
                (result as SuccessInteractorSignAndSaveDocumentPartialState.Failure).error
            )
        }

    // Case 3: Testing when `signAndSaveDocument` succeeds in credential authorization but fails during document signing.
    // Case 3 Expected Result:
    // 1. The interactor should first authorize the credential successfully via `authorizeCredential`.
    // 2. After authorization, the document signing should be attempted, but it fails.
    // 3. The failure should return an error.
    // 4. The returned result from `signAndSaveDocument` should be of type `Failure` of `SuccessInteractorSignAndSaveDocumentPartialState`.
    // 5. The error in the returned result should match the mocked error.
    @Test
    fun `Given Case 3, When signAndSaveDocument is called, Then Case 3 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            val error = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            mockAuthorizeCredentialCall(
                response = EudiRqesAuthorizeCredentialPartialState.Success(
                    credentialAuthorized
                )
            )
            mockSignDocumentsCall(response = EudiRqesSignDocumentsPartialState.Failure(error = error))

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Failure)
            assertEquals(
                error,
                (result as SuccessInteractorSignAndSaveDocumentPartialState.Failure).error
            )
        }

    // Case 4: Testing when `signAndSaveDocument` successfully goes ahead with an authorized credential,
    // signs the document but fails to save the signed document.
    // Case 4 Expected Result:
    // 1. The interactor should first successfully continue with an authorized credential.
    // 2. After successful authorization, the document should be signed successfully.
    // 3. After signing, the interactor attempts to save the signed document, but this fails.
    // 4. The failure during the save operation should return an error (`EudiRQESUiError`).
    // 5. The result from `signAndSaveDocument` should be of type `Failure` of `SuccessInteractorSignAndSaveDocumentPartialState`.
    // 6. The `error` in the returned result should match the mocked error.
    @Test
    fun `Given Case 4, When signAndSaveDocument is called, Then Case 4 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            val error = EudiRQESUiError(
                title = mockedGenericErrorTitle,
                message = mockedPlainFailureMessage
            )
            mockAuthorizeCredentialCall(
                response = EudiRqesAuthorizeCredentialPartialState.Success(
                    authorizedCredential = credentialAuthorized
                )
            )
            mockSignDocumentsCall(
                response = EudiRqesSignDocumentsPartialState.Success(
                    signedDocuments = signedDocuments
                )
            )
            mockSaveSignedDocumentsCall(
                documentName = mockedDocumentName,
                signedDocuments = signedDocuments,
                event = EudiRqesSaveSignedDocumentsPartialState.Failure(error = error)
            )

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Failure)
            assertEquals(
                error,
                (result as SuccessInteractorSignAndSaveDocumentPartialState.Failure).error
            )
        }

    // Case 5:
    // This test verifies the `signAndSaveDocument` function under a failure scenario.
    // The method is expected to handle an exception thrown by the `authorizeCredential` call gracefully.
    // Case 5 Expected Result:
    // The function should return a `SuccessInteractorSignAndSaveDocumentPartialState.Failure` state
    // with an error message matching the mocked exception's message.
    @Test
    fun `Given Case 5, When signAndSaveDocument is called, Then Case 5 expected result is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiRqesController.authorizeCredential()).thenThrow(
                mockedExceptionWithMessage
            )

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Failure)
            val failureState = result as SuccessInteractorSignAndSaveDocumentPartialState.Failure
            assertTrue(failureState.error.message == mockedExceptionWithMessage.message)
        }

    // Case 6:
    // Exception WITHOUT a localized message is thrown — exercises the elvis fallback to
    // the generic error message in the getOrElse block.
    @Test
    fun `Given Case 6, When signAndSaveDocument throws exception with no message, Then generic error message is returned`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiRqesController.authorizeCredential())
                .thenThrow(mockedExceptionWithNoMessage)

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertTrue(result is SuccessInteractorSignAndSaveDocumentPartialState.Failure)
            assertEquals(
                mockedGenericErrorMessage,
                (result as SuccessInteractorSignAndSaveDocumentPartialState.Failure).error.message
            )
        }

    /**
     * 1. The document is signed, and the result is on the screen.
     * 2. A redirect that nobody waits for makes the SDK show this step again.
     *
     * Expected result:
     * The same result is shown. Nothing is signed or sent a second time.
     */
    @Test
    fun `Given a signed document, When signAndSaveDocument is called again, Then the kept result is returned`() =
        coroutineRule.runTest {
            // Given
            val redirectUri = Uri.parse(mockedUri)
            whenever(eudiRqesController.getSavedDocuments()).thenReturn(
                EudiRqesSaveSignedDocumentsPartialState.Success(
                    savedDocuments = mapOf(mockedDocumentName to documentFileUri),
                    isRemote = true,
                    redirectUri = redirectUri
                )
            )

            // When
            val result = interactor.signAndSaveDocument(mockedDocumentName)

            // Then
            assertEquals(
                SuccessInteractorSignAndSaveDocumentPartialState.Success(
                    savedDocument = DocumentData(mockedDocumentName, documentFileUri),
                    isRemote = true,
                    redirectUri = redirectUri
                ),
                result
            )
            verify(eudiRqesController, never()).authorizeCredential()
        }

    @Test
    fun `Given the session ends, When signAndSaveDocument is called, Then it is cancelled without a result`() =
        coroutineRule.runTest {
            // Given
            whenever(eudiRqesController.runInSession<Any>(any()))
                .thenThrow(CancellationException(mockedPlainFailureMessage))
            val results = mutableListOf<SuccessInteractorSignAndSaveDocumentPartialState>()

            // When
            val signing = launch { results += interactor.signAndSaveDocument(mockedDocumentName) }
            signing.join()

            // Then
            assertTrue(signing.isCancelled)
            assertTrue(results.isEmpty())
        }
    //endregion

    //region setSignedDocumentShared
    @Test
    fun `Given a session, When setSignedDocumentShared is called, Then the controller keeps the signed document`() {
        // When
        interactor.setSignedDocumentShared()

        // Then
        verify(eudiRqesController).setSignedDocumentShared()
    }
    //endregion

    //region helper functions
    private fun mockGetSelectedFileCall(event: EudiRqesGetSelectedFilePartialState) {
        whenever(eudiRqesController.getSelectedFile()).thenReturn(event)
    }

    private fun mockGetSelectedQtspCall(event: EudiRqesGetSelectedQtspPartialState) {
        whenever(eudiRqesController.getSelectedQtsp()).thenReturn(event)
    }

    private suspend fun mockAuthorizeCredentialCall(response: EudiRqesAuthorizeCredentialPartialState) {
        whenever(eudiRqesController.authorizeCredential()).thenReturn(
            response
        )
    }

    private suspend fun mockSignDocumentsCall(response: EudiRqesSignDocumentsPartialState) {
        whenever(eudiRqesController.signDocuments(credentialAuthorized))
            .thenReturn(response)
    }

    private suspend fun mockSaveSignedDocumentsCall(
        documentName: String,
        signedDocuments: SignedDocuments,
        event: EudiRqesSaveSignedDocumentsPartialState
    ) {
        whenever(
            eudiRqesController.saveSignedDocuments(
                originalDocumentName = documentName,
                signedDocuments = signedDocuments
            )
        ).thenReturn(event)
    }

    private fun mockGetFileNameFromUri() {
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(documentFileUri, null, null, null, null)
        ).thenReturn(cursor)
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn(mockedDocumentName)
    }
    //endregion
}





