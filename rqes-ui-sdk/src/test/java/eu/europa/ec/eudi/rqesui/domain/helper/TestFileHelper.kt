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

package eu.europa.ec.eudi.rqesui.domain.helper

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import eu.europa.ec.eudi.rqesui.util.mockedDocumentName
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.time.Duration.Companion.hours

class TestFileHelper {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var contentResolver: ContentResolver

    @Mock
    private lateinit var uri: Uri

    private lateinit var closeable: AutoCloseable

    private val content = "content of the document".toByteArray()

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(context.contentResolver).thenReturn(contentResolver)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region uriToFile
    @Test
    fun `Given a document, When uriToFile is called, Then the content is copied`() {
        // Given
        val destination = temporaryFolder.root.resolve(mockedDocumentName)
        whenever(contentResolver.openInputStream(uri)).thenReturn(ByteArrayInputStream(content))

        // When
        val result = FileHelper.uriToFile(context, uri, destination)

        // Then
        assertEquals(destination, result.getOrThrow())
        assertArrayEquals(content, destination.readBytes())
    }

    @Test
    fun `Given a provider without content, When uriToFile is called, Then failure is returned and no file is written`() {
        // Given
        val destination = temporaryFolder.root.resolve(mockedDocumentName)
        whenever(contentResolver.openInputStream(uri)).thenReturn(null)

        // When
        val result = FileHelper.uriToFile(context, uri, destination)

        // Then
        assertTrue(result.exceptionOrNull() is FileNotFoundException)
        assertFalse(destination.exists())
    }
    //endregion

    //region deleteSessionFiles
    @Test
    fun `Given a file of the app, When deleteSessionFiles is called, Then only the files of the session are deleted`() {
        // Given
        val sessionFiles = createSessionFiles()
        val appFile = temporaryFolder.newFile(mockedDocumentName)

        // When
        FileHelper.deleteSessionFiles(temporaryFolder.root, shouldKeepSignedDocuments = false)

        // Then
        assertEquals(emptyList<File>(), sessionFiles.filter { it.exists() })
        assertTrue(appFile.exists())
    }

    @Test
    fun `Given a shared document, When deleteSessionFiles is called, Then the signed document stays`() {
        // Given
        val sessionFiles = createSessionFiles()

        // When
        FileHelper.deleteSessionFiles(temporaryFolder.root, shouldKeepSignedDocuments = true)

        // Then
        assertEquals(listOf(sessionFiles.last()), sessionFiles.filter { it.exists() })
    }
    //endregion

    //region deleteLeftoverFiles
    @Test
    fun `Given a signed document of 23 hours, When deleteLeftoverFiles is called, Then only that document stays`() {
        // Given
        val sessionFiles = createSessionFiles()
        sessionFiles.last()
            .setLastModified(System.currentTimeMillis() - 23.hours.inWholeMilliseconds)

        // When
        FileHelper.deleteLeftoverFiles(temporaryFolder.root)

        // Then
        assertEquals(listOf(sessionFiles.last()), sessionFiles.filter { it.exists() })
    }

    @Test
    fun `Given a signed document of 25 hours, When deleteLeftoverFiles is called, Then every file is deleted`() {
        // Given
        val sessionFiles = createSessionFiles()
        sessionFiles.last()
            .setLastModified(System.currentTimeMillis() - 25.hours.inWholeMilliseconds)

        // When
        FileHelper.deleteLeftoverFiles(temporaryFolder.root)

        // Then
        assertEquals(emptyList<File>(), sessionFiles.filter { it.exists() })
    }

    @Test
    fun `Given no earlier session, When deleteLeftoverFiles is called, Then no folder is created`() {
        // When
        FileHelper.deleteLeftoverFiles(temporaryFolder.root)

        // Then
        assertEquals(emptyList<File>(), temporaryFolder.root.listFiles().orEmpty().toList())
    }
    //endregion

    //region rqes_provider_paths
    /**
     * The FileProvider can only hand out files of the folders that its paths name.
     */
    @Test
    fun `Given the provider paths, When they are read, Then they name the folders that are shared`() {
        // Given
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/xml/rqes_provider_paths.xml"))
        val paths = document.getElementsByTagName("cache-path")

        // When
        val folders = (0 until paths.length)
            .map { (paths.item(it) as Element).getAttribute("path") }
            .map { temporaryFolder.root.resolve(it) }

        // Then
        assertEquals(
            setOf(
                FileHelper.getSignedDocumentsFolder(temporaryFolder.root),
                FileHelper.getDownloadsFolder(temporaryFolder.root)
            ),
            folders.toSet()
        )
    }
    //endregion

    //region helper functions
    private fun createSessionFiles(): List<File> = listOf(
        FileHelper.getDocumentsFolder(temporaryFolder.root),
        FileHelper.getDownloadsFolder(temporaryFolder.root),
        FileHelper.getSignedDocumentsFolder(temporaryFolder.root),
    ).map { folder ->
        folder.resolve(mockedDocumentName).apply { writeBytes(content) }
    }
    //endregion
}
