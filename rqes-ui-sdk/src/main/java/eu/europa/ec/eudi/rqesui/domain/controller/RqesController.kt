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

package eu.europa.ec.eudi.rqesui.domain.controller

import android.net.Uri
import androidx.core.net.toUri
import eu.europa.ec.eudi.documentretrieval.DispatchOutcome
import eu.europa.ec.eudi.documentretrieval.DocumentRetrievalConfig
import eu.europa.ec.eudi.documentretrieval.JarConfiguration
import eu.europa.ec.eudi.documentretrieval.SupportedClientIdScheme
import eu.europa.ec.eudi.rqes.AuthorizationCode
import eu.europa.ec.eudi.rqes.CSCClientConfig
import eu.europa.ec.eudi.rqes.OAuth2Client
import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqes.core.RQESService.Authorized
import eu.europa.ec.eudi.rqes.core.SignedDocuments
import eu.europa.ec.eudi.rqes.core.UnsignedDocument
import eu.europa.ec.eudi.rqes.core.UnsignedDocuments
import eu.europa.ec.eudi.rqes.core.documentRetrieval.DocumentRetrievalService
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.domain.entities.localization.LocalizableKey
import eu.europa.ec.eudi.rqesui.domain.extension.toShareableUri
import eu.europa.ec.eudi.rqesui.domain.extension.toUriOrEmpty
import eu.europa.ec.eudi.rqesui.domain.helper.FileHelper.uriToFile
import eu.europa.ec.eudi.rqesui.domain.logging.QtspSigningLogger
import eu.europa.ec.eudi.rqesui.domain.util.safeLet
import eu.europa.ec.eudi.rqesui.infrastructure.EudiRQESUi
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.CertificateData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.DocumentData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.QtspData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.toCertificatesData
import eu.europa.ec.eudi.rqesui.infrastructure.provider.ResourceProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

internal interface RqesController {

    /**
     * Runs a [step] that uses the code of a redirect, as [EudiRQESUi.runInSession] describes.
     */
    suspend fun <T> runInSession(step: suspend () -> T): T

    fun getSelectedFile(): EudiRqesGetSelectedFilePartialState

    suspend fun getRemoteOrLocalFile(): EudiRqesGetSelectedFilePartialState

    fun getQtsps(): EudiRqesGetQtspsPartialState

    fun setSelectedQtsp(qtspData: QtspData): EudiRqesSetSelectedQtspPartialState

    fun getSelectedQtsp(): EudiRqesGetSelectedQtspPartialState

    suspend fun getServiceAuthorizationUrl(rqesService: RQESService): EudiRqesGetServiceAuthorizationUrlPartialState

    suspend fun authorizeService(): EudiRqesAuthorizeServicePartialState

    fun getAuthorizedService(): Authorized?

    suspend fun getAvailableCertificates(authorizedService: Authorized): EudiRqesGetCertificatesPartialState

    suspend fun getCredentialAuthorizationUrl(
        authorizedService: Authorized,
        certificateData: CertificateData,
    ): EudiRqesGetCredentialAuthorizationUrlPartialState

    suspend fun authorizeCredential(): EudiRqesAuthorizeCredentialPartialState

    suspend fun signDocuments(authorizedCredential: RQESService.CredentialAuthorized): EudiRqesSignDocumentsPartialState

    suspend fun saveSignedDocuments(
        originalDocumentName: String,
        signedDocuments: SignedDocuments,
    ): EudiRqesSaveSignedDocumentsPartialState

    fun getSavedDocuments(): EudiRqesSaveSignedDocumentsPartialState.Success?

    fun setSignedDocumentShared()
}

internal class RqesControllerImpl(
    private val eudiRQESUi: EudiRQESUi,
    private val resourceProvider: ResourceProvider,
    private val logController: LogController,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO
) : RqesController {

    private val genericErrorMsg
        get() = resourceProvider.genericErrorMessage()

    private val genericErrorTitle
        get() = resourceProvider.genericErrorTitle()

    private val genericServiceErrorMsg
        get() = resourceProvider.genericServiceErrorMessage()

    override suspend fun <T> runInSession(step: suspend () -> T): T {
        return eudiRQESUi.runInSession(step)
    }

    override fun getSelectedFile(): EudiRqesGetSelectedFilePartialState {
        return runCatching {
            eudiRQESUi.getSessionData().file?.let { safeSelectedFile ->
                EudiRqesGetSelectedFilePartialState.Success(
                    file = safeSelectedFile
                )
            } ?: EudiRqesGetSelectedFilePartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = resourceProvider.getLocalizedString(
                        LocalizableKey.GenericErrorDocumentNotFound
                    )
                )
            )
        }.getOrElse {
            logError(it)
            EudiRqesGetSelectedFilePartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg,
                    cause = it
                )
            )
        }
    }

    override suspend fun getRemoteOrLocalFile(): EudiRqesGetSelectedFilePartialState {
        return withContext(dispatcher) {
            runCatching {

                val sessionData = eudiRQESUi.getSessionData()

                sessionData.file?.let {
                    return@runCatching getSelectedFile()
                }

                sessionData.remoteUrl?.let {

                    val documentRetrievalConfig = eudiRQESUi
                        .getEudiRQESUiConfig()
                        .documentRetrievalConfig

                    val supportedClientIdSchemes: List<SupportedClientIdScheme> =
                        documentRetrievalConfig.impl?.let {
                            listOf(
                                SupportedClientIdScheme.X509SanUri(it),
                                SupportedClientIdScheme.X509SanDns(it)
                            )
                        } ?: listOf(
                            SupportedClientIdScheme.X509SanUri { true },
                            SupportedClientIdScheme.X509SanDns { true }
                        )

                    val documentRetrievalService = DocumentRetrievalService(
                        downloadTempDir = resourceProvider.getDownloadsCache(),
                        config = DocumentRetrievalConfig(
                            jarConfiguration = JarConfiguration.Default,
                            supportedClientIdSchemes = supportedClientIdSchemes
                        )
                    )

                    val resolutionOutcome = documentRetrievalService
                        .resolveDocument(it)
                        .getOrThrow()

                    val resolvedDocuments = resolutionOutcome.resolvedDocuments

                    if (resolvedDocuments.isEmpty()) {
                        return@let
                    }

                    if (resolvedDocuments.size > 1) {
                        return@runCatching EudiRqesGetSelectedFilePartialState.Failure(
                            error = EudiRQESUiError(
                                title = genericErrorTitle,
                                message = resourceProvider.getLocalizedString(
                                    LocalizableKey.GenericErrorDocumentMultipleNotSupported
                                )
                            )
                        )
                    }

                    val document = resolvedDocuments.first().let {
                        DocumentData(
                            documentName = it.file.name,
                            uri = Uri.fromFile(it.file)
                        )
                    }

                    eudiRQESUi.setRetrievedDocument(
                        session = sessionData,
                        document = document,
                        resolutionOutcome = resolutionOutcome
                    )

                    return@runCatching EudiRqesGetSelectedFilePartialState.Success(
                        file = document
                    )
                }

                return@runCatching EudiRqesGetSelectedFilePartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = resourceProvider.getLocalizedString(
                            LocalizableKey.GenericErrorDocumentNotFound
                        )
                    )
                )

            }.getOrElse {
                logError(it)
                EudiRqesGetSelectedFilePartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = it.localizedMessage ?: genericErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override fun getQtsps(): EudiRqesGetQtspsPartialState {
        return runCatching {
            EudiRqesGetQtspsPartialState.Success(qtsps = eudiRQESUi.getEudiRQESUiConfig().qtsps)
        }.getOrElse {
            logError(it)
            EudiRqesGetQtspsPartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg,
                    cause = it
                )
            )
        }
    }

    override fun setSelectedQtsp(qtspData: QtspData): EudiRqesSetSelectedQtspPartialState {
        return runCatching {

            eudiRQESUi.setSessionData(
                eudiRQESUi.getSessionData().copy(
                    qtsp = qtspData
                )
            )

            when (val result = createRqesService(qtspData)) {
                is EudiRqesCreateServicePartialState.Failure -> {
                    EudiRqesSetSelectedQtspPartialState.Failure(error = result.error)
                }

                is EudiRqesCreateServicePartialState.Success -> {
                    EudiRqesSetSelectedQtspPartialState.Success(service = result.service)
                }
            }
        }.getOrElse {
            logError(it)
            EudiRqesSetSelectedQtspPartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg,
                    cause = it
                )
            )
        }
    }

    override fun getSelectedQtsp(): EudiRqesGetSelectedQtspPartialState {
        return runCatching {
            val selectedQtsp = eudiRQESUi.getSessionData().qtsp
            selectedQtsp?.let { safeSelectedQtsp ->
                EudiRqesGetSelectedQtspPartialState.Success(qtsp = safeSelectedQtsp)
            } ?: EudiRqesGetSelectedQtspPartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = resourceProvider.getLocalizedString(LocalizableKey.GenericErrorQtspNotFound)
                )
            )
        }.getOrElse {
            logError(it)
            EudiRqesGetSelectedQtspPartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg,
                    cause = it
                )
            )
        }
    }

    override suspend fun getServiceAuthorizationUrl(rqesService: RQESService): EudiRqesGetServiceAuthorizationUrlPartialState {
        return withContext(dispatcher) {
            runCatching {
                val authorizationUrl = rqesService.getServiceAuthorizationUrl()
                    .getOrThrow()
                    .value.toString().toUriOrEmpty()
                EudiRqesGetServiceAuthorizationUrlPartialState.Success(authorizationUrl = authorizationUrl)
            }.getOrElse {
                logError(it)
                EudiRqesGetServiceAuthorizationUrlPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override suspend fun authorizeService(): EudiRqesAuthorizeServicePartialState {
        return withContext(dispatcher) {
            runCatching {
                val sessionData = eudiRQESUi.getSessionData()
                safeLet(
                    eudiRQESUi.getRqesService(),
                    sessionData.authorizationCode,
                    sessionData.authorizationState
                ) { safeService, safeAuthorizationCode, safeAuthorizationState ->
                    val authorizedService = safeService.authorizeService(
                        authorizationCode = AuthorizationCode(safeAuthorizationCode),
                        serverState = safeAuthorizationState
                    ).getOrThrow()
                    eudiRQESUi.setAuthorizedService(
                        session = sessionData,
                        authorizedService = authorizedService
                    )

                    EudiRqesAuthorizeServicePartialState.Success(authorizedService = authorizedService)
                } ?: EudiRqesAuthorizeServicePartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericErrorMsg
                    )
                )
            }.getOrElse {
                logError(it)
                EudiRqesAuthorizeServicePartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override fun getAuthorizedService(): Authorized? {
        return eudiRQESUi.getAuthorizedService()
    }

    override suspend fun getAvailableCertificates(authorizedService: Authorized): EudiRqesGetCertificatesPartialState {
        return withContext(dispatcher) {
            runCatching {
                val certificates = authorizedService.listCredentials()
                    .getOrThrow()
                    .toCertificatesData(
                        createDefaultName = { certificateIndex: Int ->
                            resourceProvider.getLocalizedString(
                                localizableKey = LocalizableKey.Certificate,
                                args = listOf((certificateIndex + 1).toString())
                            )
                        }
                    )
                if (certificates.isNotEmpty()) {
                    EudiRqesGetCertificatesPartialState.Success(certificates = certificates)
                } else {
                    EudiRqesGetCertificatesPartialState.Failure(
                        error = EudiRQESUiError(
                            title = genericErrorTitle,
                            message = resourceProvider.getLocalizedString(LocalizableKey.GenericErrorCertificatesNotFound)
                        )
                    )
                }
            }.getOrElse {
                logError(it)
                EudiRqesGetCertificatesPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override suspend fun getCredentialAuthorizationUrl(
        authorizedService: Authorized,
        certificateData: CertificateData
    ): EudiRqesGetCredentialAuthorizationUrlPartialState {
        return withContext(dispatcher) {
            runCatching {
                val sessionData = eudiRQESUi.getSessionData()
                safeLet(
                    sessionData.file,
                    sessionData.qtsp
                ) { safeSelectedFile, safeSelectedQtsp ->

                    val fileToBeSigned = uriToFile(
                        context = resourceProvider.provideContext(),
                        uri = safeSelectedFile.uri,
                        destination = File(
                            resourceProvider.getDocumentsCache(),
                            safeSelectedFile.documentName
                        )
                    ).getOrThrow()

                    // Prepare the documents to sign
                    val unsignedDocuments = UnsignedDocuments(
                        UnsignedDocument(
                            label = safeSelectedFile.documentName,
                            file = fileToBeSigned,
                            signingConfig = UnsignedDocument.Config.DEFAULT.copy(
                                conformanceLevel = safeSelectedQtsp.conformanceLevel
                            ),
                        )
                    )

                    val authorizationUrl = authorizedService
                        .getCredentialAuthorizationUrl(
                            credential = certificateData.certificate,
                            documents = unsignedDocuments,
                        ).getOrThrow()
                        .value.toString().toUriOrEmpty()

                    EudiRqesGetCredentialAuthorizationUrlPartialState.Success(authorizationUrl = authorizationUrl)
                } ?: EudiRqesGetCredentialAuthorizationUrlPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = resourceProvider.getLocalizedString(
                            LocalizableKey.GenericErrorDocumentNotFound
                        )
                    )
                )
            }.getOrElse {
                logError(it)
                EudiRqesGetCredentialAuthorizationUrlPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override suspend fun authorizeCredential(): EudiRqesAuthorizeCredentialPartialState {
        return withContext(dispatcher) {
            runCatching {
                val sessionData = eudiRQESUi.getSessionData()
                safeLet(
                    getAuthorizedService(),
                    sessionData.authorizationCode,
                    sessionData.authorizationState
                ) { safeAuthorizedService, safeAuthorizationCode, safeAuthorizationState ->
                    val authorizedCredential: RQESService.CredentialAuthorized =
                        safeAuthorizedService.authorizeCredential(
                            authorizationCode = AuthorizationCode(safeAuthorizationCode),
                            serverState = safeAuthorizationState
                        ).getOrThrow()

                    EudiRqesAuthorizeCredentialPartialState.Success(authorizedCredential = authorizedCredential)
                } ?: EudiRqesAuthorizeCredentialPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericErrorMsg
                    )
                )
            }.getOrElse {
                logError(it)
                EudiRqesAuthorizeCredentialPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override suspend fun signDocuments(authorizedCredential: RQESService.CredentialAuthorized): EudiRqesSignDocumentsPartialState {
        return withContext(dispatcher) {
            runCatching {
                val signedDocuments = authorizedCredential.signDocuments().getOrThrow()
                EudiRqesSignDocumentsPartialState.Success(signedDocuments = signedDocuments)
            }.getOrElse {
                logError(it)
                EudiRqesSignDocumentsPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = genericServiceErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override suspend fun saveSignedDocuments(
        originalDocumentName: String,
        signedDocuments: SignedDocuments,
    ): EudiRqesSaveSignedDocumentsPartialState {
        return withContext(dispatcher) {
            runCatching {

                val sessionData = eudiRQESUi.getSessionData()
                ensureActive()

                val savedDocuments: Map<String, Uri> = buildMap {
                    signedDocuments.forEach {
                        put(
                            it.key,
                            it.value
                                .toShareableUri(resourceProvider.provideContext())
                                .getOrThrow()
                        )
                    }
                }

                if (savedDocuments.isNotEmpty()) {
                    eudiRQESUi.getRemoteResolutionOutcome()?.let {
                        ensureActive()
                        when (val outcome = it.dispatch(signedDocuments)) {
                            is DispatchOutcome.Accepted -> {
                                return@runCatching EudiRqesSaveSignedDocumentsPartialState.Success(
                                    savedDocuments = savedDocuments,
                                    isRemote = true,
                                    redirectUri = outcome.redirectURI?.toString()?.toUri()
                                ).also { result ->
                                    eudiRQESUi.setSavedDocuments(
                                        session = sessionData,
                                        savedDocuments = result
                                    )
                                }
                            }

                            DispatchOutcome.Rejected -> {
                                return@runCatching EudiRqesSaveSignedDocumentsPartialState.Failure(
                                    error = EudiRQESUiError(
                                        title = genericErrorTitle,
                                        message = genericErrorMsg
                                    )
                                )
                            }
                        }
                    }

                    EudiRqesSaveSignedDocumentsPartialState.Success(
                        savedDocuments = savedDocuments,
                        isRemote = false,
                        redirectUri = null
                    ).also { result ->
                        eudiRQESUi.setSavedDocuments(
                            session = sessionData,
                            savedDocuments = result
                        )
                    }
                } else {
                    EudiRqesSaveSignedDocumentsPartialState.Failure(
                        error = EudiRQESUiError(
                            title = genericErrorTitle,
                            message = genericErrorMsg
                        )
                    )
                }
            }.getOrElse {
                logError(it)
                EudiRqesSaveSignedDocumentsPartialState.Failure(
                    error = EudiRQESUiError(
                        title = genericErrorTitle,
                        message = it.localizedMessage ?: genericErrorMsg,
                        cause = it
                    )
                )
            }
        }
    }

    override fun getSavedDocuments(): EudiRqesSaveSignedDocumentsPartialState.Success? {
        return eudiRQESUi.getSavedDocuments()
    }

    override fun setSignedDocumentShared() {
        eudiRQESUi.setSignedDocumentShared()
    }

    private fun createRqesService(qtspData: QtspData): EudiRqesCreateServicePartialState {
        return runCatching {
            val signingLogger = eudiRQESUi.getEudiRQESUiConfig().signingLogger
                ?.let { configuredLogger ->
                    QtspSigningLogger(
                        delegate = configuredLogger,
                        qtspName = qtspData.name
                    )
                }
            val service = RQESService(
                serviceEndpointUrl = qtspData.endpoint.toString(),
                config = CSCClientConfig(
                    client = OAuth2Client.Confidential.ClientSecretBasic(
                        clientId = qtspData.clientId,
                        clientSecret = qtspData.clientSecret
                    ),
                    authFlowRedirectionURI = qtspData.authFlowRedirectionURI,
                    tsaurl = qtspData.tsaUrl,
                    includeRevocationInfo = qtspData.shouldIncludeRevocationInfo,
                ),
                outputPathDir = resourceProvider.getSignedDocumentsCache().absolutePath,
                hashAlgorithm = qtspData.hashAlgorithm,
                signingAlgorithm = qtspData.signingAlgorithm,
                signingLogger = signingLogger,
            )
            eudiRQESUi.setRqesService(service)
            EudiRqesCreateServicePartialState.Success(service = service)
        }.getOrElse {
            logError(it)
            EudiRqesCreateServicePartialState.Failure(
                error = EudiRQESUiError(
                    title = genericErrorTitle,
                    message = it.localizedMessage ?: genericErrorMsg,
                    cause = it
                )
            )
        }
    }

    /**
     * Reports a throwable caught by one of the [runCatching] blocks below.
     *
     * [runCatching] also catches [CancellationException], which is raised on ordinary coroutine
     * cancellation (the user navigating away mid-request) and is not a fault worth reporting.
     */
    private fun logError(throwable: Throwable) {
        if (throwable !is CancellationException) {
            logController.e(throwable)
        }
    }
}

internal sealed class EudiRqesGetSelectedFilePartialState {
    data class Success(val file: DocumentData) : EudiRqesGetSelectedFilePartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesGetSelectedFilePartialState()
}

internal sealed class EudiRqesGetQtspsPartialState {
    data class Success(val qtsps: List<QtspData>) : EudiRqesGetQtspsPartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesGetQtspsPartialState()
}

internal sealed class EudiRqesSetSelectedQtspPartialState {
    data class Success(val service: RQESService) : EudiRqesSetSelectedQtspPartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesSetSelectedQtspPartialState()
}

internal sealed class EudiRqesGetSelectedQtspPartialState {
    data class Success(val qtsp: QtspData) : EudiRqesGetSelectedQtspPartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesGetSelectedQtspPartialState()
}

internal sealed class EudiRqesGetServiceAuthorizationUrlPartialState {
    data class Success(val authorizationUrl: Uri) : EudiRqesGetServiceAuthorizationUrlPartialState()
    data class Failure(
        val error: EudiRQESUiError
    ) : EudiRqesGetServiceAuthorizationUrlPartialState()
}

internal sealed class EudiRqesAuthorizeServicePartialState {
    data class Success(val authorizedService: Authorized) : EudiRqesAuthorizeServicePartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesAuthorizeServicePartialState()
}

internal sealed class EudiRqesCreateServicePartialState {
    data class Success(val service: RQESService) : EudiRqesCreateServicePartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesCreateServicePartialState()
}

internal sealed class EudiRqesGetCertificatesPartialState {
    data class Success(
        val certificates: List<CertificateData>,
    ) : EudiRqesGetCertificatesPartialState()

    data class Failure(val error: EudiRQESUiError) : EudiRqesGetCertificatesPartialState()
}

internal sealed class EudiRqesGetCredentialAuthorizationUrlPartialState {
    data class Success(
        val authorizationUrl: Uri,
    ) : EudiRqesGetCredentialAuthorizationUrlPartialState()

    data class Failure(
        val error: EudiRQESUiError
    ) : EudiRqesGetCredentialAuthorizationUrlPartialState()
}

internal sealed class EudiRqesAuthorizeCredentialPartialState {
    data class Success(
        val authorizedCredential: RQESService.CredentialAuthorized,
    ) : EudiRqesAuthorizeCredentialPartialState()

    data class Failure(val error: EudiRQESUiError) : EudiRqesAuthorizeCredentialPartialState()
}

internal sealed class EudiRqesSignDocumentsPartialState {
    data class Success(val signedDocuments: SignedDocuments) : EudiRqesSignDocumentsPartialState()
    data class Failure(val error: EudiRQESUiError) : EudiRqesSignDocumentsPartialState()
}

internal sealed class EudiRqesSaveSignedDocumentsPartialState {
    data class Success(
        val savedDocuments: Map<String, Uri>,
        val isRemote: Boolean,
        val redirectUri: Uri?
    ) :
        EudiRqesSaveSignedDocumentsPartialState()

    data class Failure(val error: EudiRQESUiError) : EudiRqesSaveSignedDocumentsPartialState()
}