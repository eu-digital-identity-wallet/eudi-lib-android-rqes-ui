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
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.IntentCompat
import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqes.core.documentRetrieval.ResolutionOutcome
import eu.europa.ec.eudi.rqesui.domain.controller.EudiRqesSaveSignedDocumentsPartialState
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.domain.helper.FileHelper
import eu.europa.ec.eudi.rqesui.domain.util.Constants.SDK_STATE
import eu.europa.ec.eudi.rqesui.infrastructure.config.EudiRQESUiConfig
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.DocumentData
import eu.europa.ec.eudi.rqesui.infrastructure.config.data.QtspData
import eu.europa.ec.eudi.rqesui.util.CoroutineTestRule
import eu.europa.ec.eudi.rqesui.util.mockedAuthorizationCode
import eu.europa.ec.eudi.rqesui.util.mockedAuthorizationState
import eu.europa.ec.eudi.rqesui.util.mockedDocumentName
import eu.europa.ec.eudi.rqesui.util.mockedLocalFileUri
import eu.europa.ec.eudi.rqesui.util.mockedUri
import eu.europa.ec.eudi.rqesui.util.runFlowTest
import eu.europa.ec.eudi.rqesui.util.runTest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.KoinApplication
import org.koin.core.context.GlobalContext
import org.koin.core.module.Module
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestEudiRQESUi {

    @get:Rule
    val coroutineRule = CoroutineTestRule()

    @Mock
    private lateinit var config: EudiRQESUiConfig

    @Mock
    private lateinit var activity: Activity

    @Mock
    private lateinit var nonActivityContext: Context

    @Mock
    private lateinit var contentResolver: ContentResolver

    @Mock
    private lateinit var cursor: Cursor

    @Mock
    private lateinit var koinApplication: KoinApplication

    @Mock
    private lateinit var rqesService: RQESService

    @Mock
    private lateinit var authorizedService: RQESService.Authorized

    @Mock
    private lateinit var resolutionOutcome: ResolutionOutcome

    @Mock
    private lateinit var qtspData: QtspData

    private lateinit var closeable: AutoCloseable

    private val retrievedDocument =
        DocumentData(documentName = mockedDocumentName, uri = Uri.parse(mockedUri))

    private val savedDocuments = EudiRqesSaveSignedDocumentsPartialState.Success(
        savedDocuments = mapOf(mockedDocumentName to Uri.parse(mockedUri)),
        isRemote = false,
        redirectUri = null
    )

    private val authorizationUri =
        Uri.parse("$mockedUri?state=$mockedAuthorizationState")

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(activity.cacheDir).thenReturn(RuntimeEnvironment.getApplication().cacheDir)
        // Stop any Koin instance that may have been started by another test class.
        GlobalContext.stopKoin()
        // Reset the EudiRQESUi singleton's mutable state so each test starts clean.
        resetEudiRQESUi()
    }

    @After
    fun after() {
        GlobalContext.stopKoin()
        resetEudiRQESUi()
        closeable.close()
    }

    /**
     * EudiRQESUi is a Kotlin `object` (singleton) with mutable state. Tests would leak state
     * into one another without an explicit reset. We use reflection to null-out the lateinit
     * vars (so `::field.isInitialized` returns false again) and to reset the other state fields.
     */
    private fun resetEudiRQESUi() {
        val instance = EudiRQESUi
        val cls = EudiRQESUi.javaClass
        fun setField(name: String, value: Any?) {
            cls.getDeclaredField(name).apply { isAccessible = true }.set(instance, value)
        }
        setField("_eudiRQESUiConfig", null)
        setField("sessionData", null)
        setField("state", EudiRQESUi.State.None)
        setField("rqesService", null)
        setField("authorizedService", null)
        setField("remoteResolutionOutcome", null)
        setField("savedDocuments", null)
        setField("cacheDir", null)
    }

    /** Reads the private `state` field via reflection for assertion in state-machine tests. */
    private fun currentState(): EudiRQESUi.State {
        val field = EudiRQESUi.javaClass.getDeclaredField("state").apply { isAccessible = true }
        return field.get(EudiRQESUi) as EudiRQESUi.State
    }

    /** The steps that the SDK has opened its screen with, in order. */
    private fun launchedStates(): List<EudiRQESUi.State> = argumentCaptor<Intent>()
        .apply { verify(activity, atLeastOnce()).startActivity(capture()) }
        .allValues
        .mapNotNull { intent ->
            IntentCompat.getParcelableExtra(intent, SDK_STATE, EudiRQESUi.State::class.java)
        }

    private fun mockFileNameLookup(context: Context, name: String? = mockedDocumentName) {
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
        ).thenReturn(cursor)
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn(name)
    }

    private fun openSession() {
        mockFileNameLookup(activity)
        EudiRQESUi.initiate(activity, DocumentUri(Uri.parse(mockedLocalFileUri)))
    }

    private fun openAuthorizedSession() {
        openSession()
        EudiRQESUi.setRqesService(rqesService)
        EudiRQESUi.setAuthorizedService(EudiRQESUi.getSessionData(), authorizedService)
        EudiRQESUi.setRetrievedDocument(
            session = EudiRQESUi.getSessionData(),
            document = retrievedDocument,
            resolutionOutcome = resolutionOutcome
        )
        EudiRQESUi.setSavedDocuments(EudiRQESUi.getSessionData(), savedDocuments)
    }

    private fun openSessionWithFiles(): List<File> {
        openAuthorizedSession()
        return createSessionFiles(activity.cacheDir)
    }

    private fun getApplication(
        mainProcess: String = Application.getProcessName()
    ): Application = RuntimeEnvironment.getApplication().apply {
        applicationInfo.processName = mainProcess
    }

    private fun createSessionFiles(cacheDir: File): List<File> = listOf(
        FileHelper.getDocumentsFolder(cacheDir),
        FileHelper.getDownloadsFolder(cacheDir),
        FileHelper.getSignedDocumentsFolder(cacheDir),
    ).map { folder ->
        folder.resolve(mockedDocumentName).apply { writeText("content") }
    }

    private fun assertSessionForgotten() {
        assertThrows(EudiRQESUiError::class.java) { EudiRQESUi.getSessionData() }
        assertNull(EudiRQESUi.getRqesService())
        assertNull(EudiRQESUi.getAuthorizedService())
        assertNull(EudiRQESUi.getRemoteResolutionOutcome())
        assertNull(EudiRQESUi.getSavedDocuments())
        assertTrue(currentState() is EudiRQESUi.State.None)
    }

    //region setup
    // Case 1
    // 1. Provide a real Application from Robolectric and a config where printLogs = false.
    // Expected Result:
    // 1. Koin is started globally (without androidLogger) and the config is retrievable.
    @Test
    fun `Given Case 1, When setup is called with null koinApplication and printLogs false, Then Koin is started and config is set`() {
        // Given
        val realApp = RuntimeEnvironment.getApplication()
        whenever(config.printLogs).thenReturn(false)

        // When
        EudiRQESUi.setup(application = realApp, config = config)

        // Then
        assertEquals(config, EudiRQESUi.getEudiRQESUiConfig())
        assertNotNull(GlobalContext.getKoinApplicationOrNull())
    }

    // Case 2
    // 1. Provide a real Application from Robolectric and a config where printLogs = true.
    // Expected Result:
    // 1. Koin is started globally (with androidLogger) and the config is retrievable.
    @Test
    fun `Given Case 2, When setup is called with printLogs true, Then Koin is started with androidLogger`() {
        // Given
        val realApp = RuntimeEnvironment.getApplication()
        whenever(config.printLogs).thenReturn(true)

        // When
        EudiRQESUi.setup(application = realApp, config = config)

        // Then
        assertEquals(config, EudiRQESUi.getEudiRQESUiConfig())
        assertNotNull(GlobalContext.getKoinApplicationOrNull())
    }

    // Case 3
    // 1. Provide a non-null KoinApplication so the SDK should use it instead of calling startKoin.
    // Expected Result:
    // 1. The supplied KoinApplication.modules(...) is invoked with the SDK modules list.
    //    (We can't reliably assert on global Koin state here because it's a static singleton
    //    that leaks across tests in spite of the @After cleanup.)
    @Test
    fun `Given Case 3, When setup is called with a koinApplication, Then it is used instead of startKoin`() {
        // Given
        whenever(koinApplication.modules(any<List<Module>>())).thenReturn(koinApplication)
        val realApp = RuntimeEnvironment.getApplication()

        // When
        EudiRQESUi.setup(
            application = realApp,
            config = config,
            koinApplication = koinApplication,
        )

        // Then
        assertEquals(config, EudiRQESUi.getEudiRQESUiConfig())
        verify(koinApplication).modules(any<List<Module>>())
    }
    //endregion

    //region getEudiRQESUiConfig
    // Case 1
    // 1. setup() has not been called.
    // Expected Result:
    // 1. getEudiRQESUiConfig throws EudiRQESUiError.
    @Test
    fun `Given setup was not called, When getEudiRQESUiConfig is called, Then EudiRQESUiError is thrown`() {
        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.getEudiRQESUiConfig()
        }
        assertEquals("EudiRQESUi Error", error.title)
    }
    //endregion

    //region initiate(documentUri)
    // Case 1
    // 1. Activity context with a valid document URI whose filename can be resolved.
    // Expected Result:
    // 1. sessionData is populated with the document data.
    // 2. State transitions from None to Initial.
    // 3. activity.startActivity is invoked with an EudiRQESContainer intent carrying the state.
    @Test
    fun `Given Case 1, When initiate is called with documentUri and Activity, Then sessionData is set and SDK launches`() {
        // Given
        mockFileNameLookup(activity)
        val uri = Uri.parse(mockedLocalFileUri)

        // When
        EudiRQESUi.initiate(activity, DocumentUri(uri))

        // Then
        val sessionData = EudiRQESUi.getSessionData()
        assertNotNull(sessionData.file)
        assertEquals(mockedDocumentName, sessionData.file?.documentName)
        assertEquals(uri, sessionData.file?.uri)
        assertNull(sessionData.remoteUrl)
        assertNull(sessionData.qtsp)
        assertNull(sessionData.authorizationCode)
        assertTrue(currentState() is EudiRQESUi.State.Initial)
        verify(activity).startActivity(any<Intent>())
    }

    // Case 2
    // 1. Non-Activity context with a valid document URI.
    // Expected Result:
    // 1. EudiRQESUiError with title "Context Error" is thrown.
    @Test
    fun `Given Case 2, When initiate is called with documentUri and non-Activity context, Then Context Error is thrown`() {
        // Given
        mockFileNameLookup(nonActivityContext)
        val uri = Uri.parse(mockedLocalFileUri)

        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(nonActivityContext, DocumentUri(uri))
        }
        assertEquals("Context Error", error.title)
    }

    // Case 3
    // 1. Activity context but the URI cannot resolve a filename (contentResolver.query returns null).
    // Expected Result:
    // 1. EudiRQESUiError (from getFileName) is thrown.
    @Test
    fun `Given Case 3, When initiate is called with documentUri and no filename can be extracted, Then error is thrown`() {
        // Given
        whenever(activity.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(any(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
        ).thenReturn(null)
        val uri = Uri.parse(mockedLocalFileUri)

        // Then
        assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(activity, DocumentUri(uri))
        }
    }

    // Case 4
    // 1. A signing session is open.
    // 2. initiate() is called with a non-Activity context, for a local and for a remote document.
    // Expected Result:
    // 1. EudiRQESUiError with title "Context Error" is thrown and the open session is kept.
    @Test
    fun `Given Case 4, When initiate is called with a non-Activity context, Then the open session is kept`() {
        // Given
        mockFileNameLookup(activity)
        mockFileNameLookup(nonActivityContext)
        val uri = Uri.parse(mockedLocalFileUri)
        EudiRQESUi.initiate(activity, DocumentUri(uri))
        val openSession = EudiRQESUi.getSessionData()

        // When
        val localError = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(nonActivityContext, DocumentUri(uri))
        }
        val remoteError = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(nonActivityContext, RemoteUri(uri))
        }

        // Then
        assertEquals("Context Error", localError.title)
        assertEquals("Context Error", remoteError.title)
        assertSame(openSession, EudiRQESUi.getSessionData())
    }

    // Case 5
    // 1. A session is open and the name of the next document cannot be read.
    // Expected Result:
    // 1. The error is thrown and the open session is kept.
    @Test
    fun `Given Case 5, When initiate is called with a document without a name, Then the open session is kept`() {
        // Given
        openSession()
        val openSession = EudiRQESUi.getSessionData()
        mockFileNameLookup(activity, name = null)

        // When
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(activity, DocumentUri(Uri.parse(mockedLocalFileUri)))
        }

        // Then
        assertEquals("File Error", error.title)
        assertSame(openSession, EudiRQESUi.getSessionData())
    }
    //endregion

    //region initiate(remoteUri)
    // Case 1
    // 1. Activity context with a valid remote URI.
    // Expected Result:
    // 1. sessionData.remoteUrl is set; sessionData.file is null.
    // 2. State transitions from None to Initial.
    // 3. activity.startActivity is invoked.
    @Test
    fun `Given Case 1, When initiate is called with remoteUri and Activity, Then sessionData is set and SDK launches`() {
        // Given
        val uri = Uri.parse("https://example.org/remote-doc")

        // When
        EudiRQESUi.initiate(activity, RemoteUri(uri))

        // Then
        val sessionData = EudiRQESUi.getSessionData()
        assertNull(sessionData.file)
        assertNotNull(sessionData.remoteUrl)
        assertEquals(uri.toString(), sessionData.remoteUrl?.toString())
        assertTrue(currentState() is EudiRQESUi.State.Initial)
        verify(activity).startActivity(any<Intent>())
    }

    // Case 2
    // 1. Non-Activity context with a valid remote URI.
    // Expected Result:
    // 1. EudiRQESUiError with title "Context Error" is thrown.
    @Test
    fun `Given Case 2, When initiate is called with remoteUri and non-Activity context, Then Context Error is thrown`() {
        // Given
        val uri = Uri.parse("https://example.org/remote-doc")

        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.initiate(nonActivityContext, RemoteUri(uri))
        }
        assertEquals("Context Error", error.title)
    }

    // Case 3
    // 1. Activity context with a link whose request_uri has its own encoded query.
    // Expected Result:
    // 1. The link is kept as it was received, so request_uri is read in full.
    @Test
    fun `Given Case 3, When initiate is called with an encoded request_uri, Then the link is not decoded`() {
        // Given
        val requestUri = "https://example.org/request?id=1&part=2"
        val uri = Uri.parse(
            "eudi-rqes://example.org?request_uri=${Uri.encode(requestUri)}&client_id=example.org"
        )

        // When
        EudiRQESUi.initiate(activity, RemoteUri(uri))

        // Then
        val remoteUrl = EudiRQESUi.getSessionData().remoteUrl
        assertEquals(uri, remoteUrl)
        assertEquals(requestUri, remoteUrl?.getQueryParameter("request_uri"))
    }
    //endregion

    //region resume
    // Case 1
    // 1. resume() is called before any successful initiate().
    // Expected Result:
    // 1. EudiRQESUiError is thrown because sessionData is not initialized.
    @Test
    fun `Given Case 1, When resume is called before initiate, Then EudiRQESUiError is thrown`() {
        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        }
        assertEquals("EudiRQESUi Error", error.title)
    }

    // Case 2
    // 1. sessionData is initialized but the context is not an Activity.
    // Expected Result:
    // 1. EudiRQESUiError with title "Context Error" is thrown.
    // 2. The session and the state are not changed, so the host can call resume() again.
    @Test
    fun `Given Case 2, When resume is called with non-Activity context, Then Context Error is thrown`() {
        // Given
        val docData =
            DocumentData(documentName = mockedDocumentName, uri = Uri.parse(mockedLocalFileUri))
        EudiRQESUi.setSessionData(
            EudiRQESUi.SessionData(
                file = docData,
                remoteUrl = null,
                qtsp = null,
                authorizationCode = null,
                authorizationState = null,
            )
        )

        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.resume(nonActivityContext, mockedAuthorizationCode, mockedAuthorizationState)
        }
        assertEquals("Context Error", error.title)
        assertNull(EudiRQESUi.getSessionData().authorizationCode)
        assertTrue(currentState() is EudiRQESUi.State.None)
    }

    // Case 3
    // 1. sessionData is initialized; resume() is called for each redirect that the SDK waits for.
    // Expected Result:
    // 1. State transitions are None -> Initial -> Certificate -> Success -> Success.
    // 2. sessionData.authorizationCode and authorizationState are updated each time.
    // 3. startActivity is invoked once per resume call.
    /**
     * Each resume call is one transition: None to Initial, Initial to Certificate, Certificate
     * to Success, and Success to Success (stable).
     */
    @Test
    fun `Given Case 3, When resume is called for each redirect it waits for, Then state transitions correctly`() {
        // Given
        val docData =
            DocumentData(documentName = mockedDocumentName, uri = Uri.parse(mockedLocalFileUri))
        EudiRQESUi.setSessionData(
            EudiRQESUi.SessionData(
                file = docData,
                remoteUrl = null,
                qtsp = null,
                authorizationCode = null,
                authorizationState = null,
            )
        )
        assertTrue(currentState() is EudiRQESUi.State.None)

        // When
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        assertTrue(currentState() is EudiRQESUi.State.Initial)
        assertEquals(mockedAuthorizationCode, EudiRQESUi.getSessionData().authorizationCode)
        assertEquals(mockedAuthorizationState, EudiRQESUi.getSessionData().authorizationState)

        // When
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        assertTrue(currentState() is EudiRQESUi.State.Certificate)

        // When
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        assertTrue(currentState() is EudiRQESUi.State.Success)

        // When
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        assertTrue(currentState() is EudiRQESUi.State.Success)

        verify(activity, times(4)).startActivity(any<Intent>())
    }

    // Case 4
    // 1. sessionData is initialized but BOTH file and remoteUrl are null.
    // Expected Result:
    // 1. calculateNextState throws EudiRQESUiError ("SDK must be initialized").
    @Test
    fun `Given Case 4, When resume is called with null file and remoteUrl, Then EudiRQESUiError is thrown`() {
        // Given
        EudiRQESUi.setSessionData(
            EudiRQESUi.SessionData(
                file = null,
                remoteUrl = null,
                qtsp = null,
                authorizationCode = null,
                authorizationState = null,
            )
        )
        EudiRQESUi.waitForCallback(authorizationUri)

        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        }
        assertEquals("EudiRQESUi Error", error.title)
    }

    // Case 5
    // 1. sessionData is initialized; resume() is called for the service redirect, then for the
    //    credential redirect.
    // Expected Result:
    // 1. Each call replaces both the authorization code and the state of the previous one.
    /**
     * The first call is the service redirect, the second the credential redirect.
     */
    @Test
    fun `Given Case 5, When resume is called again, Then the code and state of the latest redirect replace the earlier ones`() {
        // Given
        val docData =
            DocumentData(documentName = mockedDocumentName, uri = Uri.parse(mockedLocalFileUri))
        EudiRQESUi.setSessionData(
            EudiRQESUi.SessionData(
                file = docData,
                remoteUrl = null,
                qtsp = null,
                authorizationCode = null,
                authorizationState = null,
            )
        )

        // When
        EudiRQESUi.waitForCallback(Uri.parse("$mockedUri?state=service-state"))
        EudiRQESUi.resume(activity, "service-code", "service-state")

        // Then
        assertEquals("service-code", EudiRQESUi.getSessionData().authorizationCode)
        assertEquals("service-state", EudiRQESUi.getSessionData().authorizationState)

        // When
        EudiRQESUi.waitForCallback(Uri.parse("$mockedUri?state=credential-state"))
        EudiRQESUi.resume(activity, "credential-code", "credential-state")

        // Then
        assertEquals("credential-code", EudiRQESUi.getSessionData().authorizationCode)
        assertEquals("credential-state", EudiRQESUi.getSessionData().authorizationState)
    }

    // Case 6
    // 1. A signing session has received a callback (code and state stored).
    // 2. initiate() starts a new signing session.
    // Expected Result:
    // 1. The new session carries neither the earlier code nor the earlier state.
    @Test
    fun `Given Case 6, When initiate starts a new session after a callback, Then the earlier code and state are cleared`() {
        // Given
        mockFileNameLookup(activity)
        val uri = Uri.parse(mockedLocalFileUri)
        EudiRQESUi.initiate(activity, DocumentUri(uri))
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        assertEquals(mockedAuthorizationState, EudiRQESUi.getSessionData().authorizationState)

        // When
        EudiRQESUi.initiate(activity, DocumentUri(uri))

        // Then
        assertNull(EudiRQESUi.getSessionData().authorizationCode)
        assertNull(EudiRQESUi.getSessionData().authorizationState)
    }

    /**
     * 1. The user is in the browser, for the authorization of the service.
     * 2. Another app opens the redirect link with a code and a state of its own.
     * 3. The redirect of the authorization arrives.
     *
     * Expected result:
     * The first link changes nothing, and the second one continues the signing.
     */
    @Test
    fun `Given the SDK waits for a redirect, When one with another state arrives, Then the SDK goes on waiting`() {
        // Given
        openSession()
        EudiRQESUi.waitForCallback(authorizationUri)
        val waitingSession = EudiRQESUi.getSessionData()

        // When
        EudiRQESUi.resume(activity, "other-code", "other-state")

        // Then
        assertEquals(waitingSession, EudiRQESUi.getSessionData())
        assertTrue(currentState() is EudiRQESUi.State.Initial)
        assertEquals(listOf(currentState()), launchedStates())

        // When
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        assertEquals(mockedAuthorizationCode, EudiRQESUi.getSessionData().authorizationCode)
        assertEquals(EudiRQESUi.State.Certificate, launchedStates().last())
    }

    /**
     * 1. The SDK shows the certificates. Its authorization is used, so it waits for no redirect.
     * 2. Any redirect arrives, also the one that was just used, and brings the host activity in
     * front of the SDK.
     *
     * Expected result:
     * The SDK shows the certificates again, with the session as it was.
     */
    @Test
    fun `Given the SDK waits for no redirect, When one arrives, Then it shows its current step again`() {
        // Given
        openSession()
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        val session = EudiRQESUi.getSessionData()

        listOf(
            "other-code" to "other-state",
            mockedAuthorizationCode to mockedAuthorizationState,
        ).forEach { (code, state) ->
            // When
            EudiRQESUi.resume(activity, code, state)

            // Then
            assertEquals(session, EudiRQESUi.getSessionData())
            assertEquals(EudiRQESUi.State.Certificate, launchedStates().last())
        }
        assertEquals(4, launchedStates().size)
    }

    @Test
    fun `Given the session has ended, When the browser opens, Then the SDK does not wait for a redirect`() {
        // When
        EudiRQESUi.waitForCallback(authorizationUri)

        // Then
        assertFalse(EudiRQESUi.isSessionOpen())
    }
    //endregion

    //region showOpenSession
    @Test
    fun `Given a signing at the certificate step, When showOpenSession is called, Then that step opens again`() {
        // Given
        openAuthorizedSession()
        EudiRQESUi.waitForCallback(authorizationUri)
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        val session = EudiRQESUi.getSessionData()

        // When
        val isShown = EudiRQESUi.showOpenSession(activity)

        // Then
        assertTrue(isShown)
        assertEquals(
            listOf(
                EudiRQESUi.State.Initial(file = Uri.parse(mockedLocalFileUri)),
                EudiRQESUi.State.Certificate,
                EudiRQESUi.State.Certificate
            ),
            launchedStates()
        )
        assertEquals(session, EudiRQESUi.getSessionData())
        assertSame(authorizedService, EudiRQESUi.getAuthorizedService())
    }

    @Test
    fun `Given no signing, When showOpenSession is called, Then nothing opens`() {
        // When
        val isShown = EudiRQESUi.showOpenSession(activity)

        // Then
        assertFalse(isShown)
        verify(activity, never()).startActivity(any<Intent>())
    }

    @Test
    fun `Given a context that is no Activity, When showOpenSession is called, Then it is refused`() {
        // Given
        openSession()

        // When
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.showOpenSession(nonActivityContext)
        }

        // Then
        assertEquals("Context Error", error.title)
    }

    /**
     * 1. The user is in the browser, comes back and chooses a service or a certificate again.
     * 2. The user returns to the browser and approves the first request there.
     *
     * Expected result:
     * The new request has replaced the first one, whose code would be refused. So the SDK shows its
     * current step again, and the signing stays open.
     */
    @Test
    fun `Given a new authorization, When the redirect of the earlier one arrives, Then the step stays`() {
        // Given
        val replacements = listOf(
            { EudiRQESUi.setSelectedQtsp(qtspData) },
            { EudiRQESUi.cancelCallback() }
        )

        replacements.forEach { replaceAuthorization ->
            openSession()
            EudiRQESUi.waitForCallback(authorizationUri)
            replaceAuthorization()

            // When
            EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

            // Then
            assertNull(EudiRQESUi.getSessionData().authorizationCode)
            assertEquals(
                EudiRQESUi.State.Initial(file = Uri.parse(mockedLocalFileUri)),
                launchedStates().last()
            )
        }
    }

    @Test
    fun `Given a signing, When setSelectedQtsp is called, Then the session keeps the service`() {
        // Given
        openSession()

        // When
        EudiRQESUi.setSelectedQtsp(qtspData)

        // Then
        assertEquals(qtspData, EudiRQESUi.getSessionData().qtsp)
    }

    @Test
    fun `Given an ended signing, When setSelectedQtsp is called, Then the session stays closed`() {
        // Given
        openSession()
        EudiRQESUi.reset()

        // Then
        assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.setSelectedQtsp(qtspData)
        }
        assertFalse(EudiRQESUi.isSessionOpen())
    }
    //endregion

    //region runInSession
    /**
     * 1. The user has approved the signing, and the SDK signs the document.
     * 2. A link brings the host to the front, so Android closes the screen of the SDK.
     * 3. The SDK shows this step again.
     *
     * Expected result:
     * The signing goes on, and the new screen waits for it. The two never run at the same time.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Given a running step, When its screen closes, Then it goes on and the next screen waits for it`() =
        coroutineRule.runTest {
            // Given
            openSession()
            val response = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            val closedScreen = launch {
                EudiRQESUi.runInSession {
                    events += "started"
                    response.await()
                    events += "finished"
                }
            }
            coroutineRule.testScope.runCurrent()

            // When
            closedScreen.cancel()
            val nextScreen = async { EudiRQESUi.runInSession { events += "next screen" } }
            coroutineRule.testScope.runCurrent()
            response.complete(Unit)
            nextScreen.await()

            // Then
            assertEquals(listOf("started", "finished", "next screen"), events)
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Given a running step, When the session ends, Then it is cancelled and the next session does not wait`() =
        coroutineRule.runTest {
            // Given
            openSession()
            val response = CompletableDeferred<Unit>()
            val events = mutableListOf<String>()
            val endedStep = launch {
                EudiRQESUi.runInSession {
                    withContext(NonCancellable) { response.await() }
                    currentCoroutineContext().ensureActive()
                    events += "ended session"
                }
            }
            coroutineRule.testScope.runCurrent()

            // When
            EudiRQESUi.endSession()
            openSession()
            val nextStep = launch { EudiRQESUi.runInSession { events += "next session" } }
            coroutineRule.testScope.runCurrent()
            val eventsBeforeTheAnswer = events.toList()
            response.complete(Unit)
            joinAll(endedStep, nextStep)

            // Then
            assertEquals(listOf("next session"), eventsBeforeTheAnswer)
            assertEquals(listOf("next session"), events)
        }
    //endregion

    //region saved documents
    @Test
    fun `Given a signed document, When its session is open, Then it is kept until the session ends`() {
        // Given
        openSession()

        // When
        EudiRQESUi.setSavedDocuments(EudiRQESUi.getSessionData(), savedDocuments)

        // Then
        assertEquals(savedDocuments, EudiRQESUi.getSavedDocuments())

        // When
        EudiRQESUi.endSession()

        // Then
        assertNull(EudiRQESUi.getSavedDocuments())
    }

    @Test
    fun `Given a signed document, When a new session has started in the meantime, Then it is not kept`() {
        // Given
        openSession()
        val endedSession = EudiRQESUi.getSessionData().copy(
            authorizationCode = mockedAuthorizationCode
        )

        // When
        EudiRQESUi.setSavedDocuments(endedSession, savedDocuments)

        // Then
        assertNull(EudiRQESUi.getSavedDocuments())
    }
    //endregion

    //region reset
    // Case 1
    // 1. A signing session is open, with an authorized service.
    // 2. The host calls reset().
    // Expected Result:
    // 1. The session, the services and the outcome are forgotten and the state is None.
    // 2. The SDK screen is told to close.
    @Test
    fun `Given Case 1, When reset is called, Then the session is forgotten and the screen is told to close`() =
        coroutineRule.runTest {
            // Given
            openAuthorizedSession()

            EudiRQESUi.resetFlow.runFlowTest {
                // When
                EudiRQESUi.reset()

                // Then
                awaitItem()
                assertSessionForgotten()
            }
        }

    // Case 2
    // 1. The host has called reset().
    // 2. The redirect of the browser arrives afterwards.
    // Expected Result:
    // 1. resume() throws EudiRQESUiError and does not start the SDK screen.
    @Test
    fun `Given Case 2, When resume is called after reset, Then EudiRQESUiError is thrown`() {
        // Given
        openAuthorizedSession()
        EudiRQESUi.reset()

        // When
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)
        }

        // Then
        assertEquals("EudiRQESUi Error", error.title)
        verify(activity, times(1)).startActivity(any<Intent>())
    }

    // Case 3
    // 1. A signing session is open.
    // 2. The user leaves the SDK, so the SDK ends the session itself.
    // Expected Result:
    // 1. The session is forgotten.
    // 2. The SDK screen is not told to close: it is closing already.
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `Given Case 3, When endSession is called, Then the session is forgotten without a reset signal`() =
        coroutineRule.runTest {
            // Given
            openAuthorizedSession()

            EudiRQESUi.resetFlow.runFlowTest {
                // When
                EudiRQESUi.endSession()

                // Then
                assertSessionForgotten()
                coroutineRule.testScope.runCurrent()
                expectNoEvents()
            }
        }

    // Case 4
    // 1. setup() was called and no session is open.
    // Expected Result:
    // 1. reset() has no effect on the configuration.
    @Test
    fun `Given Case 4, When reset is called without a session, Then the configuration is kept`() {
        // Given
        whenever(config.printLogs).thenReturn(false)
        EudiRQESUi.setup(application = RuntimeEnvironment.getApplication(), config = config)

        // When
        EudiRQESUi.reset()

        // Then
        assertEquals(config, EudiRQESUi.getEudiRQESUiConfig())
    }

    // Case 5
    // 1. The host has called reset() while the SDK waits for the QTSP or the relying party.
    // 2. The answers arrive afterwards.
    // Expected Result:
    // 1. They are not kept.
    @Test
    fun `Given Case 5, When results arrive after reset, Then they are not kept`() {
        // Given
        openAuthorizedSession()
        val session = EudiRQESUi.getSessionData()
        EudiRQESUi.reset()

        // When
        EudiRQESUi.setAuthorizedService(session, authorizedService)
        EudiRQESUi.setRetrievedDocument(session, retrievedDocument, resolutionOutcome)

        // Then
        assertFalse(EudiRQESUi.isSessionOpen())
        assertNull(EudiRQESUi.getAuthorizedService())
        assertNull(EudiRQESUi.getRemoteResolutionOutcome())
    }

    // Case 6
    // 1. A new session starts while the document of the earlier one is retrieved or its service is
    //    authorized.
    // Expected Result:
    // 1. The new session keeps its own document and has no authorization.
    @Test
    fun `Given Case 6, When results arrive after initiate, Then the new session does not get them`() {
        // Given
        EudiRQESUi.initiate(activity, RemoteUri(Uri.parse(mockedUri)))
        val session = EudiRQESUi.getSessionData()
        openSession()

        // When
        EudiRQESUi.setRetrievedDocument(session, retrievedDocument, resolutionOutcome)
        EudiRQESUi.setAuthorizedService(session, authorizedService)

        // Then
        assertNull(EudiRQESUi.getAuthorizedService())
        assertEquals(mockedDocumentName, EudiRQESUi.getSessionData().file?.documentName)
        assertNull(EudiRQESUi.getRemoteResolutionOutcome())
    }
    //endregion

    //region files of the session
    // Case 1
    // 1. The files of an earlier session are left, because the app was closed.
    // Expected Result:
    // 1. setup() deletes them, except the signed document, which another app may still have to read.
    @Test
    fun `Given Case 1, When setup is called, Then the files of the earlier session are deleted`() {
        // Given
        val application = getApplication()
        val sessionFiles = createSessionFiles(application.cacheDir)

        // When
        EudiRQESUi.setup(application = application, config = config)

        // Then
        assertEquals(listOf(sessionFiles.last()), sessionFiles.filter { it.exists() })
    }

    // Case 2
    // 1. The host has a second process, which runs setup() too.
    // Expected Result:
    // 1. The files stay, because they can belong to a session of the main process.
    @Test
    fun `Given Case 2, When setup is called in another process, Then the files are kept`() {
        // Given
        val application = getApplication(mainProcess = "main")
        val sessionFiles = createSessionFiles(application.cacheDir)

        // When
        EudiRQESUi.setup(application = application, config = config)

        // Then
        assertEquals(sessionFiles, sessionFiles.filter { it.exists() })
    }

    // Case 3
    // 1. A session is open and the host calls setup() again.
    // Expected Result:
    // 1. The files stay, because the session still needs them.
    @Test
    fun `Given Case 3, When setup is called during a session, Then the files are kept`() {
        // Given
        openAuthorizedSession()
        val application = getApplication()
        val sessionFiles = createSessionFiles(application.cacheDir)

        // When
        EudiRQESUi.setup(application = application, config = config)

        // Then
        assertEquals(sessionFiles, sessionFiles.filter { it.exists() })
    }

    // Case 4
    // 1. The user has shared the signed document and finishes.
    // 2. A new session starts, and another one a day later.
    // Expected Result:
    // 1. Only the signed document stays when the session ends.
    // 2. The session a day later deletes it.
    @Test
    fun `Given Case 4, When the document was shared, Then it stays for a day`() {
        // Given
        val sessionFiles = openSessionWithFiles()
        EudiRQESUi.setSignedDocumentShared()

        // When
        EudiRQESUi.endSession()

        // Then
        assertEquals(listOf(sessionFiles.last()), sessionFiles.filter { it.exists() })

        // When
        EudiRQESUi.endSession()

        // Then
        assertTrue(sessionFiles.last().exists())

        // When
        EudiRQESUi.initiate(activity, DocumentUri(Uri.parse(mockedLocalFileUri)))

        // Then
        assertTrue(sessionFiles.last().exists())
        assertFalse(EudiRQESUi.getSessionData().isSignedDocumentShared)

        // When
        sessionFiles.last()
            .setLastModified(System.currentTimeMillis() - 25.hours.inWholeMilliseconds)
        EudiRQESUi.initiate(activity, DocumentUri(Uri.parse(mockedLocalFileUri)))

        // Then
        assertFalse(sessionFiles.last().exists())
    }

    // Case 5
    // 1. The user finishes without sharing the signed document.
    // Expected Result:
    // 1. Every file of the session is deleted.
    @Test
    fun `Given Case 5, When the document was not shared, Then every file is deleted at the end`() {
        // Given
        val sessionFiles = openSessionWithFiles()

        // When
        EudiRQESUi.endSession()

        // Then
        assertEquals(emptyList<File>(), sessionFiles.filter { it.exists() })
    }

    // Case 6
    // 1. The user has shared the signed document, and the host ends the session.
    // Expected Result:
    // 1. Every file of the session is deleted, the shared document too.
    @Test
    fun `Given Case 6, When reset is called, Then the shared document is deleted too`() {
        // Given
        val sessionFiles = openSessionWithFiles()
        EudiRQESUi.setSignedDocumentShared()

        // When
        EudiRQESUi.reset()

        // Then
        assertEquals(emptyList<File>(), sessionFiles.filter { it.exists() })
    }

    // Case 7
    // 1. The host has ended the session while the user taps Share.
    // Expected Result:
    // 1. Nothing happens: there is no session to change.
    @Test
    fun `Given Case 7, When setSignedDocumentShared is called without a session, Then no session is created`() {
        // When
        EudiRQESUi.setSignedDocumentShared()

        // Then
        assertThrows(EudiRQESUiError::class.java) { EudiRQESUi.getSessionData() }
    }
    //endregion

    //region internal getters and setters
    @Test
    fun `Given no service, When setRqesService is called, Then getRqesService returns the service`() {
        // Given
        assertNull(EudiRQESUi.getRqesService())

        // When
        EudiRQESUi.setRqesService(rqesService)

        // Then
        assertEquals(rqesService, EudiRQESUi.getRqesService())
    }

    @Test
    fun `Given no authorized service, When setAuthorizedService is called, Then getAuthorizedService returns the service`() {
        // Given
        openSession()
        assertNull(EudiRQESUi.getAuthorizedService())

        // When
        EudiRQESUi.setAuthorizedService(EudiRQESUi.getSessionData(), authorizedService)

        // Then
        assertEquals(authorizedService, EudiRQESUi.getAuthorizedService())
    }

    @Test
    fun `Given an open session, When setRetrievedDocument is called, Then the document and the outcome are kept`() {
        // Given
        openSession()
        assertNull(EudiRQESUi.getRemoteResolutionOutcome())

        // When
        EudiRQESUi.setRetrievedDocument(
            session = EudiRQESUi.getSessionData(),
            document = retrievedDocument,
            resolutionOutcome = resolutionOutcome
        )

        // Then
        assertEquals(retrievedDocument, EudiRQESUi.getSessionData().file)
        assertEquals(resolutionOutcome, EudiRQESUi.getRemoteResolutionOutcome())
    }

    @Test
    fun `Given no session was set, When getSessionData is called, Then EudiRQESUiError is thrown`() {
        // Then
        val error = assertThrows(EudiRQESUiError::class.java) {
            EudiRQESUi.getSessionData()
        }
        assertEquals("EudiRQESUi Error", error.title)
    }

    @Test
    fun `Given session data, When setSessionData is called, Then getSessionData returns it`() {
        // Given
        val session = EudiRQESUi.SessionData(
            file = DocumentData(
                documentName = mockedDocumentName,
                uri = Uri.parse(mockedLocalFileUri)
            ),
            remoteUrl = Uri.parse("https://example.org/remote"),
            qtsp = qtspData,
            authorizationCode = mockedAuthorizationCode,
            authorizationState = mockedAuthorizationState,
        )

        // When
        EudiRQESUi.setSessionData(session)

        // Then
        assertEquals(session, EudiRQESUi.getSessionData())
    }
    //endregion

    //region value classes
    @Test
    fun `Given a Uri, When DocumentUri is created, Then it exposes the Uri`() {
        // Given
        val uri = Uri.parse(mockedLocalFileUri)

        // When
        val wrapped = DocumentUri(uri)

        // Then
        assertEquals(uri, wrapped.uri)
    }

    @Test
    fun `Given a Uri, When RemoteUri is created, Then it exposes the Uri`() {
        // Given
        val uri = Uri.parse("https://example.org/remote-doc")

        // When
        val wrapped = RemoteUri(uri)

        // Then
        assertEquals(uri, wrapped.uri)
    }
    //endregion

    //region sealed State subclasses
    // The synthetic `State.Initial` $default constructor has a branch for each default
    // parameter. The production code always passes `file` explicitly (sometimes as null), so
    // the "use default for file" branch is otherwise unreachable. Constructing an Initial
    // with no arguments exercises it.
    @Test
    fun `Given no arguments, When State Initial is constructed, Then file and remoteUri are null`() {
        // When
        val initial = EudiRQESUi.State.Initial()

        // Then
        assertNull(initial.file)
        assertNull(initial.remoteUri)
    }

    // Parcelable.describeContents is auto-generated by @Parcelize but never invoked in normal
    // code paths. Call it directly to keep its bytecode covered.
    @Test
    fun `Given a State Initial, When describeContents is called, Then 0 is returned`() {
        // Then
        assertEquals(0, EudiRQESUi.State.Initial().describeContents())
    }
    //endregion

    //region calculateNextState branches not exercised by Case 3
    // The state-transition test (resume Case 3) uses a sessionData with `file` set and
    // `remoteUrl` null. To cover the symmetric branches of `calculateNextState` (file = null,
    // remoteUrl != null, which produces an Initial(file = null, remoteUri = non-null)), we
    // run a second resume scenario with sessionData populated only via `remoteUrl`.
    @Test
    fun `Given only remoteUrl set, When resume is called from None, Then state is Initial with null file`() {
        // Given
        val remote = Uri.parse("https://example.org/remote")
        EudiRQESUi.setSessionData(
            EudiRQESUi.SessionData(
                file = null,
                remoteUrl = remote,
                qtsp = null,
                authorizationCode = null,
                authorizationState = null,
            )
        )
        EudiRQESUi.waitForCallback(authorizationUri)

        // When
        EudiRQESUi.resume(activity, mockedAuthorizationCode, mockedAuthorizationState)

        // Then
        val state = currentState()
        assertTrue(state is EudiRQESUi.State.Initial)
        val initial = state as EudiRQESUi.State.Initial
        assertNull(initial.file)
        assertNotNull(initial.remoteUri)
        assertEquals(remote.toString(), initial.remoteUri?.toString())
    }
    //endregion

    //region SessionData copy variants
    // SessionData is mutated through `sessionData.copy(...)` from various controller paths
    // (with `file`, `qtsp`, or `authorizationCode`), but never with `remoteUrl`. Exercising
    // that copy variant covers the corresponding default-arg mask branch.
    @Test
    fun `Given session data, When it is copied with a remoteUrl, Then remoteUrl is set and the other fields are kept`() {
        // Given
        val original = EudiRQESUi.SessionData(
            file = DocumentData(
                documentName = mockedDocumentName,
                uri = Uri.parse(mockedLocalFileUri)
            ),
            remoteUrl = null,
            qtsp = qtspData,
            authorizationCode = null,
            authorizationState = null,
        )

        // When
        val updated = original.copy(remoteUrl = Uri.parse("https://example.org/remote"))

        // Then
        assertEquals(original.file, updated.file)
        assertEquals(original.qtsp, updated.qtsp)
        assertEquals("https://example.org/remote", updated.remoteUrl?.toString())
    }
    //endregion
}
