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

package eu.europa.ec.eudi.rqesui.infrastructure

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Parcelable
import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqes.core.documentRetrieval.ResolutionOutcome
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesSaveSignedDocumentsPartialState
import eu.europa.ec.eudi.rqesui.domain.di.base.eudiRqesUiModules
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.domain.extension.getFileName
import eu.europa.ec.eudi.rqesui.domain.helper.FileHelper
import eu.europa.ec.eudi.rqesui.domain.util.Constants.SDK_STATE
import eu.europa.ec.eudi.rqesui.infrastructure.config.EudiRQESUiConfig
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.DocumentData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.QtspData
import eu.europa.ec.eudi.rqesui.presentation.ui.container.EudiRQESContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.parcelize.Parcelize
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.KoinApplication
import org.koin.core.context.GlobalContext.startKoin
import java.io.File

@JvmInline
value class RemoteUri(val uri: Uri)

@JvmInline
value class DocumentUri(val uri: Uri)

object EudiRQESUi {

    private const val SDK_NOT_INITIALIZED_TITLE =
        "EudiRQESUi Error"

    private const val SDK_NOT_INITIALIZED_MESSAGE =
        "SDK is not initialized. Ensure EudiRQESUi.setup() and EudiRQESUi.initiate() have been called first."

    private const val STATE_PARAMETER = "state"

    private var _eudiRQESUiConfig: EudiRQESUiConfig? = null

    @Volatile
    private var sessionData: SessionData? = null

    private var state: State = State.None
    private var rqesService: RQESService? = null
    private var authorizedService: RQESService.Authorized? = null
    private var remoteResolutionOutcome: ResolutionOutcome? = null
    private var savedDocuments: EudiRqesSaveSignedDocumentsPartialState.Success? = null
    private var cacheDir: File? = null

    private var sessionJob: Job = SupervisorJob()
    private var stepLock = Mutex()

    /** Used for each change of the session, so that a late one cannot reopen an ended session. */
    private val sessionLock = Any()

    private val _resetFlow = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    /**
     * Emits when the host ends the session with [reset], so that the SDK closes its screen.
     */
    internal val resetFlow: SharedFlow<Unit> = _resetFlow.asSharedFlow()

    fun setup(
        application: Application,
        config: EudiRQESUiConfig,
        koinApplication: KoinApplication? = null
    ) {
        _eudiRQESUiConfig = config
        cacheDir = application.cacheDir
        if (!isSessionOpen() && isMainProcess(application)) {
            FileHelper.deleteLeftoverFiles(application.cacheDir)
        }
        setupKoin(application, koinApplication)
    }

    /**
     * Starts the SDK with the provided remote [RemoteUri].
     *
     * This function initializes the SDK with the given remote [RemoteUri]. Pass the link exactly
     * as it was received: the SDK shows its error screen if it cannot retrieve the document.
     *
     * @param context The Activity [Context] used to launch the SDK.
     * @param remoteUri The remote url [RemoteUri] for document retrieval.
     * @throws EudiRQESUiError If a non-Activity context is provided. The current session is kept.
     */
    @Throws(EudiRQESUiError::class)
    fun initiate(
        context: Context,
        remoteUri: RemoteUri,
    ) {
        initializeSDK(
            context = context,
            remoteUri = remoteUri.uri
        )
    }

    /**
     * Starts the SDK with the provided document [DocumentUri].
     *
     * This function initializes the SDK with the given document [DocumentUri].
     * If the filename cannot be determined throws [EudiRQESUiError].
     *
     * @param context The Activity [Context] used to launch the SDK.
     * @param documentUri The [DocumentUri] of the document to be loaded.
     * @throws EudiRQESUiError If a non-Activity context is provided or the filename cannot be
     * extracted from the [DocumentUri]. The current session is kept.
     */
    @Throws(EudiRQESUiError::class)
    fun initiate(
        context: Context,
        documentUri: DocumentUri,
    ) {
        initializeSDK(
            context = context,
            documentUri = documentUri.uri
        )
    }

    /**
     * Resumes the SDK flow and automatically calculates the next state.
     *
     * This function should be called after the user has successfully authenticated
     * with their identity provider and you have received the `code` and `state` query
     * parameters of the OAuth redirect. The SDK will then use them to proceed with the
     * request process. Both are required: call this function only for a redirect that
     * carries both, and pass the `state` exactly as received with the code.
     *
     * Any app or web page can open the redirect link, so the SDK continues only with the
     * redirect it waits for, and only once. While the user is in the browser, a redirect with
     * another `state` changes nothing. When no authorization is open, the SDK shows its current
     * step again, because the link has brought the host Activity in front of it.
     *
     * **Important:**
     * -  This function must be called with an Activity context. Passing a non-Activity context
     *    will result in an [EudiRQESUiError] being thrown.
     * - Ensure that the SDK has been previously initialized using one of the `initiate()` methods
     *   before calling this function.
     *
     * @param context The Activity [Context] used to launch the SDK.
     * @param authorizationCode The authorization code (the `code` query parameter) obtained after
     *                           successful authentication with the user's identity provider.
     * @param authorizationState The `state` query parameter received with the authorization code.
     *
     * @throws [EudiRQESUiError] if the SDK has not been initialized or if a non-Activity context
     * is provided.
     */
    @Throws(EudiRQESUiError::class)
    fun resume(
        context: Context,
        authorizationCode: String,
        authorizationState: String
    ) {
        val activity = requireActivity(context)
        synchronized(sessionLock) {
            val currentSession = getSessionData()
            currentSession.expectedState?.let { expectedState ->
                if (expectedState != authorizationState) {
                    return
                }
                val updatedSession = currentSession.copy(
                    authorizationCode = authorizationCode,
                    authorizationState = authorizationState,
                    expectedState = null
                )
                sessionData = updatedSession
                setState(calculateNextState(updatedSession))
            }
        }
        launchSDK(activity)
    }

    /**
     * Shows the current step of the open signing session again. Android closes the SDK's screen,
     * for example, when the user leaves the host app during a signing and comes back through its
     * launcher icon.
     *
     * An authorization or a signing that is still running goes on, and nothing is authorized or
     * signed a second time. If your app has a lock of its own, call this function only after the
     * user has unlocked it, because the SDK opens its screen in front of yours.
     *
     * @param context The Activity [Context] used to launch the SDK.
     * @return Whether there is an open session. Without one, nothing happens.
     * @throws EudiRQESUiError If a non-Activity context is provided.
     */
    @Throws(EudiRQESUiError::class)
    fun showOpenSession(context: Context): Boolean {
        val activity = requireActivity(context)
        if (!isSessionOpen()) {
            return false
        }
        launchSDK(activity)
        return true
    }

    /**
     * Lets [resume] continue this session once, with the redirect of this authorization request.
     *
     * @param authorizationUrl The url that the user has just opened in the browser.
     */
    internal fun waitForCallback(authorizationUrl: Uri) = synchronized(sessionLock) {
        sessionData = sessionData?.copy(
            expectedState = authorizationUrl.getQueryParameter(STATE_PARAMETER)
        )
    }

    /**
     * Stops waiting for the redirect of an earlier authorization request. A new request replaces
     * it, so its code would be refused and the signing would end in an error.
     */
    internal fun cancelCallback() = synchronized(sessionLock) {
        sessionData = sessionData?.copy(expectedState = null)
    }

    /**
     * Ends the signing session, for example when the user logs out of the host app.
     *
     * The SDK closes its screen and forgets the document, the authorization with the QTSP and the
     * signed document. A redirect that arrives later is refused: [resume] throws an
     * [EudiRQESUiError] until one of the `initiate()` methods starts a new session.
     *
     * The SDK does the same by itself when the user finishes or cancels the signing. It then keeps
     * a signed document that the user has shared, because the app that receives it may read it
     * later. [setup] or the next session deletes it once it is a day old. This function deletes
     * that document too.
     */
    fun reset() {
        clearSession()
        deleteSessionFiles()
        _resetFlow.tryEmit(Unit)
    }

    /**
     * Ends the session because the user finished or cancelled the signing.
     */
    internal fun endSession() {
        val currentSession = sessionData ?: return
        clearSession()
        deleteSessionFiles(shouldKeepSignedDocuments = currentSession.isSignedDocumentShared)
    }

    /**
     * Runs a [step] that uses the code of a redirect, which works only once. The step belongs to
     * the session and not to the screen that asked for it: it goes on when Android closes that
     * screen, and it is cancelled when the session ends. A screen that asks for the step again
     * waits until the running one has finished.
     */
    internal suspend fun <T> runInSession(step: suspend () -> T): T {
        val (job, lock) = synchronized(sessionLock) { sessionJob to stepLock }
        return CoroutineScope(currentCoroutineContext() + job)
            .async { lock.withLock { step() } }
            .await()
    }

    /**
     * Cancels the running step first, so that it cannot reach the data of the next session. That
     * session gets its own lock, because a request that is under way ends only with its answer.
     */
    private fun clearSession() = synchronized(sessionLock) {
        sessionJob.cancel()
        sessionJob = SupervisorJob()
        stepLock = Mutex()
        sessionData = null
        rqesService = null
        authorizedService = null
        remoteResolutionOutcome = null
        savedDocuments = null
        setState(State.None)
    }

    /**
     * Retrieves the configuration for the EudiRQESUi.
     *
     * This function throws an [EudiRQESUiError] if the EudiRQESUi has not been initialized
     * by calling [EudiRQESUi.setup] prior to invoking this function.
     *
     * @return The [EudiRQESUiConfig] instance containing the configuration.
     * @throws EudiRQESUiError If the EudiRQESUi has not been initialized.
     */
    @Throws(EudiRQESUiError::class)
    internal fun getEudiRQESUiConfig(): EudiRQESUiConfig {
        return _eudiRQESUiConfig ?: throw EudiRQESUiError(
            title = SDK_NOT_INITIALIZED_TITLE,
            message = SDK_NOT_INITIALIZED_MESSAGE
        )
    }

    internal fun setRqesService(rqesService: RQESService) {
        this.rqesService = rqesService
    }

    internal fun getRqesService(): RQESService? {
        return rqesService
    }

    /**
     * Keeps the authorization with the QTSP, unless its session has ended in the meantime.
     *
     * @param session The session that the service was authorized for.
     * @param authorizedService The authorization, whose code works only once.
     */
    internal fun setAuthorizedService(
        session: SessionData,
        authorizedService: RQESService.Authorized
    ) = synchronized(sessionLock) {
        if (sessionData == session) {
            this.authorizedService = authorizedService
        }
    }

    internal fun getAuthorizedService(): RQESService.Authorized? {
        return authorizedService
    }

    /**
     * Keeps the document that was retrieved, unless its session has ended in the meantime.
     *
     * @param session The session that the document was retrieved for.
     * @param document The document to sign.
     * @param resolutionOutcome The outcome of the retrieval, which receives the signed document.
     */
    internal fun setRetrievedDocument(
        session: SessionData,
        document: DocumentData,
        resolutionOutcome: ResolutionOutcome
    ) = synchronized(sessionLock) {
        if (sessionData == session) {
            this.sessionData = session.copy(file = document)
            this.remoteResolutionOutcome = resolutionOutcome
        }
    }

    internal fun getRemoteResolutionOutcome(): ResolutionOutcome? {
        return remoteResolutionOutcome
    }

    /**
     * Keeps the result of the signing, unless its session has ended in the meantime. The
     * authorization of a signing works only once, so its screen cannot sign again.
     *
     * @param session The session that the document was signed in.
     * @param savedDocuments The signed document and where it was sent.
     */
    internal fun setSavedDocuments(
        session: SessionData,
        savedDocuments: EudiRqesSaveSignedDocumentsPartialState.Success
    ) = synchronized(sessionLock) {
        if (sessionData == session) {
            this.savedDocuments = savedDocuments
        }
    }

    internal fun getSavedDocuments(): EudiRqesSaveSignedDocumentsPartialState.Success? {
        return savedDocuments
    }

    internal fun setSessionData(sessionData: SessionData) = synchronized(sessionLock) {
        this.sessionData = sessionData
    }

    /**
     * Keeps the QTSP that the user has chosen. Its authorization replaces an earlier one.
     */
    internal fun setSelectedQtsp(qtsp: QtspData) = synchronized(sessionLock) {
        sessionData = getSessionData().copy(qtsp = qtsp, expectedState = null)
    }

    /**
     * Keeps the signed document when the session ends.
     */
    internal fun setSignedDocumentShared() = synchronized(sessionLock) {
        sessionData = sessionData?.copy(isSignedDocumentShared = true)
    }

    internal fun isSessionOpen(): Boolean = sessionData != null

    internal fun getSessionData(): SessionData {
        return sessionData ?: throw EudiRQESUiError(
            title = SDK_NOT_INITIALIZED_TITLE,
            message = SDK_NOT_INITIALIZED_MESSAGE
        )
    }

    /**
     * Initializes the SDK with the provided context, document URI, and remote URL.
     *
     * This function sets up the necessary session data, including the document file information (name and URI)
     * if a document URI is provided, the remote URI if provided, and initializes other session-related fields.
     * It also resets the RQES service and authorized service instances and sets the initial state of the SDK.
     * Finally, it triggers the launch of the SDK's core functionality.
     *
     * @param context The context used to launch the SDK. Must be an Activity.
     * @param documentUri Optional URI of the document to be processed.  If provided, the document's filename is extracted.
     * @param remoteUri Optional URI representing a remote location for the document or related data.
     * @throws EudiRQESUiError If the provided context is not an Activity, or if an error occurs
     * while extracting the document filename from the provided URI. Nothing is changed then.
     */
    @Throws(EudiRQESUiError::class)
    private fun initializeSDK(
        context: Context,
        documentUri: Uri? = null,
        remoteUri: Uri? = null
    ) {
        val activity = requireActivity(context)
        val documentData = documentUri?.let {
            DocumentData(
                documentName = it.getFileName(context).getOrThrow(),
                uri = it
            )
        }

        clearSession()
        cacheDir = activity.cacheDir
        FileHelper.deleteLeftoverFiles(activity.cacheDir)

        synchronized(sessionLock) {
            setSessionData(
                SessionData(
                    file = documentData,
                    remoteUrl = remoteUri,
                    qtsp = null,
                    authorizationCode = null,
                    authorizationState = null,
                )
            )
            setState(
                State.Initial(
                    file = documentUri,
                )
            )
        }

        launchSDK(activity)
    }

    /**
     * Launches the EudiRQES SDK.
     *
     * This function starts the EudiRQESContainer activity, which hosts the SDK's UI.
     * It passes the current state of the SDK to the activity using an intent extra.
     *
     * @param activity The [Activity] used to launch the SDK.
     */
    private fun launchSDK(activity: Activity) {
        val intent = Intent(activity, EudiRQESContainer::class.java).apply {
            putExtra(SDK_STATE, getState())
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
    }

    @Throws(EudiRQESUiError::class)
    private fun requireActivity(context: Context): Activity {
        return context as? Activity ?: throw EudiRQESUiError(
            title = "Context Error",
            message = "Context passed is not an Activity."
        )
    }

    /**
     * Calculates the next state in the flow based on the current state.
     *
     * This function uses the current state and the selected file or remote uri to determine the next state.
     * If a file is selected or a remote uri is provided, it transitions through the states: None -> Initial -> Certificate -> Success.
     * If no file is selected or remote uri is not provided, it throws an [EudiRQESUiError] indicating that the SDK is not initialized.
     *
     * @return The next state in the flow.
     * @throws EudiRQESUiError If the SDK is not initialized (no file selected or remote uri provided).
     */
    private fun calculateNextState(session: SessionData): State {

        val fileUri = session.file?.uri
        val remoteUri = session.remoteUrl

        if (fileUri == null && remoteUri == null) {
            throw EudiRQESUiError(
                title = SDK_NOT_INITIALIZED_TITLE,
                message = SDK_NOT_INITIALIZED_MESSAGE
            )
        }

        return when (getState()) {
            is State.None -> {
                State.Initial(
                    file = fileUri,
                    remoteUri = remoteUri
                )
            }

            is State.Initial -> {
                State.Certificate
            }

            is State.Certificate -> {
                State.Success
            }

            is State.Success -> {
                State.Success
            }
        }
    }

    private fun deleteSessionFiles(shouldKeepSignedDocuments: Boolean = false) {
        cacheDir?.let { safeCacheDir ->
            FileHelper.deleteSessionFiles(
                cacheDir = safeCacheDir,
                shouldKeepSignedDocuments = shouldKeepSignedDocuments
            )
        }
    }

    /**
     * Whether this is the process with the screens of the host app. The other processes of the host
     * run [setup] too, and must not delete the files of a session that is open here.
     */
    private fun isMainProcess(application: Application): Boolean =
        Application.getProcessName() == application.applicationInfo.processName

    private fun setState(state: State) {
        this.state = state
    }

    private fun getState(): State = this.state

    private fun setupKoin(application: Application, koinApplication: KoinApplication?) {
        koinApplication?.modules(eudiRqesUiModules) ?: startKoin {
            androidContext(application)
            if (getEudiRQESUiConfig().printLogs) {
                androidLogger()
            }
            modules(eudiRqesUiModules)
        }
    }

    @Parcelize
    internal sealed class State : Parcelable {
        data object None : State()
        data class Initial(
            val file: Uri? = null,
            val remoteUri: Uri? = null
        ) : State()

        data object Certificate : State()
        data object Success : State()
    }

    internal data class SessionData(
        val file: DocumentData?,
        val remoteUrl: Uri?,
        val qtsp: QtspData?,
        val authorizationCode: String?,
        val authorizationState: String?,
        val expectedState: String? = null,
        val isSignedDocumentShared: Boolean = false,
    )
}