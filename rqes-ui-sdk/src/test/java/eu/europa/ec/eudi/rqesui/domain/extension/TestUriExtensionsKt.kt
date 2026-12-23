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

package eu.europa.ec.eudi.rqesui.domain.extension

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.provider.OpenableColumns
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.util.mockedDocumentName
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestUriExtensionsKt {

    @Mock
    private lateinit var fileUri: Uri

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var contentResolver: ContentResolver

    @Mock
    private lateinit var cursor: Cursor

    private lateinit var closeable: AutoCloseable

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getFileName
    @Test
    fun `Given a Uri with a file name, When getFileName is called, Then the expected file name is returned`() {
        // Given
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(
                fileUri, null, null, null, null
            )
        ).thenReturn(cursor)

        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn(mockedDocumentName)

        // When
        val fileNameResult = fileUri.getFileName(context).getOrThrow()

        // Then
        assertEquals(mockedDocumentName, fileNameResult)
        verify(cursor).close()
    }

    @Test
    fun `Given the file name is null, When getFileName is called, Then failure result is returned`() {
        // Given
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(
                fileUri, null, null, null, null
            )
        ).thenReturn(cursor)

        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn(null)

        // When
        val fileNameResult = fileUri.getFileName(context)

        // Then
        assertTrue(fileNameResult.isFailure)
        val exception = fileNameResult.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        verify(cursor).close()
    }

    @Test
    fun `Given contentResolver query returns a null cursor, When getFileName is called, Then failure result is returned`() {
        // Given
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(
            contentResolver.query(
                fileUri, null, null, null, null
            )
        ).thenReturn(null)

        // When
        val fileNameResult = fileUri.getFileName(context)

        // Then
        assertTrue(fileNameResult.isFailure)
        val exception = fileNameResult.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
    }

    @Test
    fun `Given the provider returns no row, When getFileName is called, Then failure result is returned`() {
        // Given
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.query(fileUri, null, null, null, null)).thenReturn(cursor)
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(false)
        whenever(cursor.getString(0)).thenThrow(mockedExceptionWithMessage)

        // When
        val fileNameResult = fileUri.getFileName(context)

        // Then
        val exception = fileNameResult.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        assertNull(exception?.cause)
        verify(cursor).close()
    }

    @Test
    fun `Given the provider has no name column, When getFileName is called, Then failure result is returned`() {
        // Given
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.query(fileUri, null, null, null, null)).thenReturn(cursor)
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(-1)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(-1)).thenThrow(mockedExceptionWithMessage)

        // When
        val fileNameResult = fileUri.getFileName(context)

        // Then
        val exception = fileNameResult.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        assertNull(exception?.cause)
        verify(cursor).close()
    }

    @Test
    fun `Given the provider refuses the request, When getFileName is called, Then failure result keeps the cause`() {
        // Given
        val refusal = SecurityException("Permission denied")
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.query(fileUri, null, null, null, null)).thenThrow(refusal)

        // When
        val fileNameResult = fileUri.getFileName(context)

        // Then
        val exception = fileNameResult.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        assertEquals(refusal, exception?.cause)
    }

    @Test
    fun `Given a name with a path, When getFileName is called, Then only its last part is returned`() {
        listOf("../../databases/$mockedDocumentName", "/data/$mockedDocumentName").forEach { name ->
            // Given
            mockName(name)

            // When
            val fileNameResult = fileUri.getFileName(context)

            // Then
            assertEquals(mockedDocumentName, fileNameResult.getOrThrow())
        }
    }

    @Test
    fun `Given a name that is only a path, When getFileName is called, Then failure result is returned`() {
        listOf(".", "..", "documents/..", "/").forEach { name ->
            // Given
            mockName(name)

            // When
            val fileNameResult = fileUri.getFileName(context)

            // Then
            assertTrue(name, fileNameResult.exceptionOrNull() is EudiRQESUiError)
        }
    }
    //endregion

    //region helper functions
    private fun mockName(name: String) {
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.query(fileUri, null, null, null, null)).thenReturn(cursor)
        whenever(cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)).thenReturn(0)
        whenever(cursor.moveToFirst()).thenReturn(true)
        whenever(cursor.getString(0)).thenReturn(name)
    }
    //endregion
}
