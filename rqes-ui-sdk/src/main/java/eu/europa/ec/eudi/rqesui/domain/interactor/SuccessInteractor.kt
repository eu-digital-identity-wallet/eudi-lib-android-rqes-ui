/*
 * Copyright (c) 2025 European Commission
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

import android.net.Uri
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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal interface SuccessInteractor {
    fun getSelectedFileAndQtsp(): SuccessInteractorGetSelectedFileAndQtspPartialState

    /**
     * Signs the document once per session, and returns the same result if it is called again.
     */
    suspend fun signAndSaveDocument(originalDocumentName: String): SuccessInteractorSignAndSaveDocumentPartialState

    /**
     * Keeps the signed document when the session ends, because the app that receives it may read it
     * later.
     */
    fun setSignedDocumentShared()
}

internal class SuccessInteractorImpl(
    private val resourceProvider: ResourceProvider,
    private val eudiRqesController: RqesController,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : SuccessInteractor {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    private val genericErrorTitle
        get() = resourceProvider.genericErrorTitle()

    override fun getSelectedFileAndQtsp(): SuccessInteractorGetSelectedFileAndQtspPartialState {
        return runCatching {
            when (val getSelectedFileResponse = eudiRqesController.getSelectedFile()) {
                is EudiRqesGetSelectedFilePartialState.Failure -> {
                    return@runCatching SuccessInteractorGetSelectedFileAndQtspPartialState.Failure(
                        error = getSelectedFileResponse.error
                    )
                }

                is EudiRqesGetSelectedFilePartialState.Success -> {
                    when (val getSelectedQtspResponse = eudiRqesController.getSelectedQtsp()) {
                        is EudiRqesGetSelectedQtspPartialState.Failure -> {
                            return@runCatching SuccessInteractorGetSelectedFileAndQtspPartialState.Failure(
                                error = getSelectedQtspResponse.error
                            )
                        }

                        is EudiRqesGetSelectedQtspPartialState.Success -> {
                            return@runCatching SuccessInteractorGetSelectedFileAndQtspPartialState.Success(
                                selectedFile = getSelectedFileResponse.file,
                                selectedQtsp = getSelectedQtspResponse.qtsp,
                            )
                        }
                    }
                }
            }
        }.getOrElse {
            SuccessInteractorGetSelectedFileAndQtspPartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg
                )
            )
        }
    }

    override suspend fun signAndSaveDocument(originalDocumentName: String): SuccessInteractorSignAndSaveDocumentPartialState {
        return eudiRqesController.runInSession { signAndSave(originalDocumentName) }
    }

    private suspend fun signAndSave(
        originalDocumentName: String
    ): SuccessInteractorSignAndSaveDocumentPartialState {
        return withContext(dispatcher) {
            runCatching {
                eudiRqesController.getSavedDocuments()?.let { savedDocuments ->
                    return@runCatching savedDocuments.toSuccess()
                }

                when (val authorizeCredentialResponse = eudiRqesController.authorizeCredential()) {
                    is EudiRqesAuthorizeCredentialPartialState.Failure -> {
                        return@runCatching SuccessInteractorSignAndSaveDocumentPartialState.Failure(
                            error = authorizeCredentialResponse.error
                        )
                    }

                    is EudiRqesAuthorizeCredentialPartialState.Success -> {
                        val signDocumentsResponse = eudiRqesController.signDocuments(
                            authorizedCredential = authorizeCredentialResponse.authorizedCredential
                        )

                        when (signDocumentsResponse) {
                            is EudiRqesSignDocumentsPartialState.Failure -> {
                                return@runCatching SuccessInteractorSignAndSaveDocumentPartialState.Failure(
                                    error = signDocumentsResponse.error
                                )
                            }

                            is EudiRqesSignDocumentsPartialState.Success -> {
                                val saveSignedDocumentsResponse =
                                    eudiRqesController.saveSignedDocuments(
                                        originalDocumentName = originalDocumentName,
                                        signedDocuments = signDocumentsResponse.signedDocuments,
                                    )

                                when (saveSignedDocumentsResponse) {
                                    is EudiRqesSaveSignedDocumentsPartialState.Failure -> {
                                        return@runCatching SuccessInteractorSignAndSaveDocumentPartialState.Failure(
                                            error = saveSignedDocumentsResponse.error
                                        )
                                    }

                                    is EudiRqesSaveSignedDocumentsPartialState.Success -> {
                                        return@runCatching saveSignedDocumentsResponse.toSuccess()
                                    }
                                }
                            }
                        }
                    }
                }
            }.getOrElse {
                SuccessInteractorSignAndSaveDocumentPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = it.localizedMessage ?: genericErrorMsg
                    )
                )
            }
        }
    }

    override fun setSignedDocumentShared() {
        eudiRqesController.setSignedDocumentShared()
    }

    private fun EudiRqesSaveSignedDocumentsPartialState.Success.toSuccess():
            SuccessInteractorSignAndSaveDocumentPartialState.Success {
        val signedDocument = savedDocuments.entries.first()

        return SuccessInteractorSignAndSaveDocumentPartialState.Success(
            savedDocument = DocumentData(
                uri = signedDocument.value,
                documentName = signedDocument.key,
            ),
            isRemote = isRemote,
            redirectUri = redirectUri
        )
    }
}

internal sealed class SuccessInteractorGetSelectedFileAndQtspPartialState {
    data class Success(
        val selectedFile: DocumentData,
        val selectedQtsp: QtspData,
    ) : SuccessInteractorGetSelectedFileAndQtspPartialState()

    data class Failure(
        val error: EudiRQESUiError
    ) : SuccessInteractorGetSelectedFileAndQtspPartialState()
}

internal sealed class SuccessInteractorSignAndSaveDocumentPartialState {
    data class Success(
        val savedDocument: DocumentData,
        val isRemote: Boolean,
        val redirectUri: Uri?
    ) : SuccessInteractorSignAndSaveDocumentPartialState()

    data class Failure(
        val error: EudiRQESUiError
    ) : SuccessInteractorSignAndSaveDocumentPartialState()
}