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

package eu.europa.ec.eudi.rqesui.presentation.extension

import android.content.Context
import android.content.Intent
import android.net.Uri
import eu.europa.ec.eudi.rqesui.infrastructure.EudiRQESUi
import eu.europa.ec.eudi.rqesui.presentation.ui.container.EudiRQESContainer

/**
 * Ends the signing session and closes the SDK.
 */
internal fun Context.finish() {
    (this as? EudiRQESContainer)?.let { container ->
        EudiRQESUi.endSession()
        container.finish()
    }
}

/**
 * Closes the SDK while the user is in the browser. The session is kept for [EudiRQESUi.resume].
 *
 * @param authorizationUrl the url that the browser has opened.
 */
internal fun Context.pause(authorizationUrl: Uri) {
    (this as? EudiRQESContainer)?.let { container ->
        EudiRQESUi.waitForCallback(authorizationUrl)
        container.finish()
    }
}

/**
 * Opens [uri] in the app that handles it, such as the browser. Nothing happens if the SDK is closing.
 *
 * @param uri the url to open.
 * @param onOpened called when an app has opened it.
 * @param onNotOpened called when no app could. A device can have no browser, or have it disabled.
 */
internal fun Context.openUrl(
    uri: Uri,
    onOpened: () -> Unit = {},
    onNotOpened: () -> Unit = {},
) {
    if ((this as? EudiRQESContainer)?.isFinishing == true) {
        return
    }
    runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, uri))
    }.fold(
        onSuccess = { onOpened() },
        onFailure = { onNotOpened() }
    )
}

/**
 * Opens an intent chooser with the provided intent and title.
 *
 * This function attempts to start an activity using the provided intent, wrapped in an intent chooser.
 * It handles any exceptions that may occur during the process and silently ignores them.
 *
 * @param intent The intent to be launched.
 * @param title The title to be displayed in the intent chooser dialog.
 */
internal fun Context.openIntentChooser(
    intent: Intent,
    title: String,
) {
    try {
        startActivity(Intent.createChooser(intent, title))
    } catch (_: Exception) {
    }
}
