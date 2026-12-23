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

package eu.europa.ec.eudi.rqesui.domain.extension

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import java.io.File

/**
 * Retrieves the file name from a given [Uri].
 *
 * The name is read from the provider of the [Uri], through the content resolver. Only its last part
 * is used, because the provider belongs to another app and the name becomes the name of a file.
 *
 * @param context The [Context] used to access the content resolver.
 * @return A [Result] containing the file name, or an [EudiRQESUiError] if the provider refuses the
 *         request or gives no name.
 */
internal fun Uri.getFileName(context: Context): Result<String> = try {
    val fileName = context.contentResolver.query(this, null, null, null, null)?.use { cursor ->
        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIndex >= 0 && cursor.moveToFirst()) cursor.getString(nameIndex) else null
    }?.let { File(it).name }
    if (fileName.isNullOrEmpty() || fileName == "." || fileName == "..") {
        Result.failure(createFileNameError())
    } else {
        Result.success(fileName)
    }
} catch (e: Exception) {
    Result.failure(createFileNameError(cause = e))
}

private fun createFileNameError(cause: Throwable? = null) = EudiRQESUiError(
    title = "File Error",
    message = "Unable to determine file name",
    cause = cause
)
