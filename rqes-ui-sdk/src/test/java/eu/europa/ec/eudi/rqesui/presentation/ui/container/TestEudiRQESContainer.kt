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

package eu.europa.ec.eudi.rqesui.presentation.ui.container

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import eu.europa.ec.eudi.rqesui.infrastructure.EudiRQESUi
import eu.europa.ec.eudi.rqesui.presentation.extension.finish
import eu.europa.ec.eudi.rqesui.presentation.extension.openIntentChooser
import eu.europa.ec.eudi.rqesui.presentation.extension.openUrl
import eu.europa.ec.eudi.rqesui.presentation.extension.pause
import eu.europa.ec.eudi.rqesui.util.mockedAuthorizationCode
import eu.europa.ec.eudi.rqesui.util.mockedAuthorizationState
import eu.europa.ec.eudi.rqesui.util.mockedUri
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestEudiRQESContainer {

    private lateinit var activityController: ActivityController<EudiRQESContainer>

    private val onOpened: () -> Unit = mock()
    private val onNotOpened: () -> Unit = mock()

    private val sessionData = EudiRQESUi.SessionData(
        file = null,
        remoteUrl = Uri.parse(mockedUri),
        qtsp = null,
        authorizationCode = null,
        authorizationState = null,
    )

    @Before
    fun setUp() {
        EudiRQESUi.setSessionData(sessionData)
        activityController = Robolectric.buildActivity(EudiRQESContainer::class.java).create()
    }

    @After
    fun after() {
        if (!activityController.get().isDestroyed) {
            activityController.destroy()
        }
        EudiRQESUi.reset()
    }

    //region manifest
    @Test
    fun `Given the library manifest, When the EudiRQESContainer declaration is read, Then it is not exported`() {
        // Given
        val manifest = File("src/main/AndroidManifest.xml")
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(manifest)

        // When
        val activities = document.getElementsByTagName("activity")
        val container = (0 until activities.length)
            .map { activities.item(it) as Element }
            .single { EudiRQESContainer::class.java.name.endsWith(it.getAttribute("android:name")) }

        // Then
        assertEquals("false", container.getAttribute("android:exported"))
    }
    //endregion

    //region onCreate
    @Test
    fun `Given no session, When the activity is created, Then it closes`() {
        // Given
        EudiRQESUi.reset()

        // When
        activityController = Robolectric.buildActivity(EudiRQESContainer::class.java).create()

        // Then
        assertTrue(activityController.get().isFinishing)
    }
    //endregion

    //region onNewIntent
    @Test
    fun `Given an open screen, When the host starts another signing, Then a new screen shows it`() {
        // Given
        val intent = Intent(activityController.get(), EudiRQESContainer::class.java)

        // When
        activityController.newIntent(intent)

        // Then
        val activity = activityController.get()
        assertTrue(activity.isFinishing)
        assertEquals(intent, shadowOf(activity).nextStartedActivity)
        assertTrue(EudiRQESUi.isSessionOpen())
    }
    //endregion

    //region finish and pause
    @Test
    fun `Given a session, When finish is called, Then the session is over`() {
        // Given
        val context: Context = activityController.get()

        // When
        context.finish()

        // Then
        assertTrue(activityController.get().isFinishing)
        assertFalse(EudiRQESUi.isSessionOpen())
    }

    @Test
    fun `Given a session, When pause is called, Then the session is kept for resume`() {
        // Given
        val context: Context = activityController.get()

        // When
        context.pause(Uri.parse("$mockedUri?state=$mockedAuthorizationState"))

        // Then
        assertTrue(activityController.get().isFinishing)
        assertEquals(
            sessionData.copy(expectedState = mockedAuthorizationState),
            EudiRQESUi.getSessionData()
        )

        // When
        EudiRQESUi.resume(
            context = Robolectric.buildActivity(Activity::class.java).get(),
            authorizationCode = mockedAuthorizationCode,
            authorizationState = mockedAuthorizationState
        )

        // Then
        assertEquals(mockedAuthorizationCode, EudiRQESUi.getSessionData().authorizationCode)
    }
    //endregion

    //region openUrl
    @Test
    fun `Given a session, When openUrl is called, Then the browser opens`() {
        // Given
        val context: Context = activityController.get()

        // When
        context.openUrl(Uri.parse(mockedUri), onOpened, onNotOpened)

        // Then
        val intent = shadowOf(activityController.get()).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals(mockedUri, intent.dataString)
        verify(onOpened, times(1)).invoke()
        verify(onNotOpened, never()).invoke()
    }

    @Test
    fun `Given a session that was reset, When openUrl is called, Then nothing happens`() {
        // Given
        val context: Context = activityController.get()
        EudiRQESUi.reset()

        // When
        context.openUrl(Uri.parse(mockedUri), onOpened, onNotOpened)

        // Then
        assertNull(shadowOf(activityController.get()).nextStartedActivity)
        verify(onOpened, never()).invoke()
        verify(onNotOpened, never()).invoke()
    }

    @Test
    fun `Given a device without a browser, When openUrl is called, Then it says so`() {
        // Given
        val context: Context = activityController.get()
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)

        // When
        context.openUrl(Uri.parse(mockedUri), onOpened, onNotOpened)

        // Then
        verify(onOpened, never()).invoke()
        verify(onNotOpened, times(1)).invoke()
    }

    @Test
    fun `Given the SDK closes after the first tap, When openUrl is called twice, Then the browser opens once`() {
        // Given
        val context: Context = activityController.get()

        // When
        repeat(2) {
            context.openUrl(
                uri = Uri.parse(mockedUri),
                onOpened = { context.pause(Uri.parse(mockedUri)) },
                onNotOpened = onNotOpened
            )
        }

        // Then
        val shadowActivity = shadowOf(activityController.get())
        assertEquals(mockedUri, shadowActivity.nextStartedActivity.dataString)
        assertNull(shadowActivity.nextStartedActivity)
        verify(onNotOpened, never()).invoke()
    }
    //endregion

    //region openIntentChooser
    @Test
    fun `Given a document to share, When openIntentChooser is called, Then the share sheet opens`() {
        // Given
        val context: Context = activityController.get()

        // When
        context.openIntentChooser(Intent(Intent.ACTION_SEND), mockedUri, onNotOpened)

        // Then
        val intent = shadowOf(activityController.get()).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, intent.action)
        verify(onNotOpened, never()).invoke()
    }

    @Test
    fun `Given the share sheet cannot open, When openIntentChooser is called, Then it says so`() {
        // Given
        val context: Context = activityController.get()
        shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)

        // When
        context.openIntentChooser(Intent(Intent.ACTION_SEND), mockedUri, onNotOpened)

        // Then
        verify(onNotOpened, times(1)).invoke()
    }
    //endregion

    //region reset
    @Test
    fun `Given a session, When the host calls reset, Then the activity finishes`() {
        // Given
        val activity = activityController.get()
        assertFalse(activity.isFinishing)

        // When
        EudiRQESUi.reset()

        // Then
        assertTrue(activity.isFinishing)
    }
    //endregion
}
