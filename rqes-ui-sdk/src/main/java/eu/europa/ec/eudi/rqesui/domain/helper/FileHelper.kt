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

package eu.europa.ec.eudi.rqesui.domain.helper

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import kotlin.time.Duration.Companion.days

/**
 * The files of a signing session. They are all in one folder of the app's cache, so that nothing of
 * a session is left when the folder is deleted.
 */
internal object FileHelper {

    private const val SESSION_FOLDER = "rqes_ui"
    private const val DOCUMENTS_FOLDER = "documents"
    private const val DOWNLOADS_FOLDER = "downloads"
    private const val SIGNED_DOCUMENTS_FOLDER = "signed_pdfs"

    private val SHARED_DOCUMENT_LIFETIME = 1.days

    /**
     * The folder with the copy of the document that is signed.
     */
    internal fun getDocumentsFolder(cacheDir: File): File =
        getSessionFolder(cacheDir, DOCUMENTS_FOLDER)

    /**
     * The folder with the document that was retrieved from a relying party.
     */
    internal fun getDownloadsFolder(cacheDir: File): File =
        getSessionFolder(cacheDir, DOWNLOADS_FOLDER)

    /**
     * The folder with the signed document.
     */
    internal fun getSignedDocumentsFolder(cacheDir: File): File =
        getSessionFolder(cacheDir, SIGNED_DOCUMENTS_FOLDER)

    /**
     * Deletes the files of the session.
     *
     * @param cacheDir The cache directory of the app.
     * @param shouldKeepSignedDocuments Whether the signed document stays, because another app may still
     * have to read it.
     */
    internal fun deleteSessionFiles(cacheDir: File, shouldKeepSignedDocuments: Boolean) {
        File(cacheDir, SESSION_FOLDER)
            .listFiles()
            .orEmpty()
            .filterNot { shouldKeepSignedDocuments && it.name == SIGNED_DOCUMENTS_FOLDER }
            .forEach { it.deleteRecursively() }
    }

    /**
     * Deletes the files that an earlier session left, because Android closed the app. A signed
     * document stays for a day: the user may have shared it, and the app that then reads it can be
     * the reason why this app starts.
     *
     * @param cacheDir The cache directory of the app.
     */
    internal fun deleteLeftoverFiles(cacheDir: File) {
        val oldestToKeep =
            System.currentTimeMillis() - SHARED_DOCUMENT_LIFETIME.inWholeMilliseconds
        deleteSessionFiles(cacheDir, shouldKeepSignedDocuments = true)
        File(File(cacheDir, SESSION_FOLDER), SIGNED_DOCUMENTS_FOLDER)
            .listFiles()
            .orEmpty()
            .filter { it.lastModified() < oldestToKeep }
            .forEach { it.deleteRecursively() }
    }

    /**
     * Copies the content of a [Uri] to a file.
     *
     * @param context The application context.
     * @param uri The content [Uri] to copy.
     * @param destination The [File] to write.
     * @return A [Result] with the [destination], or the error if the content cannot be read or
     * written.
     */
    internal fun uriToFile(context: Context, uri: Uri, destination: File): Result<File> {
        return runCatching {
            val inputStream = context.contentResolver.openInputStream(uri)
                ?: throw FileNotFoundException("The provider returned no content for the document")
            inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                }
            }
            return@runCatching destination
        }
    }

    private fun getSessionFolder(cacheDir: File, name: String): File =
        File(File(cacheDir, SESSION_FOLDER), name).apply { mkdirs() }
}
