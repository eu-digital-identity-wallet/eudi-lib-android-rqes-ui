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

package eu.europa.ec.eudi.rqesui.infrastructure.provider

import android.content.Context
import eu.europa.ec.eudi.rqesui.domain.controller.LocalizationController
import eu.europa.ec.eudi.rqesui.domain.helper.FileHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever

class TestResourceProvider {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var localizationController: LocalizationController

    private lateinit var closeable: AutoCloseable

    private lateinit var resourceProvider: ResourceProvider

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(context.cacheDir).thenReturn(temporaryFolder.root)
        resourceProvider = ResourceProviderImpl(context, localizationController)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region folders of the session
    @Test
    fun `Given the cache of the app, When the folders are read, Then each one has its own purpose`() {
        // When
        val folders = listOf(
            resourceProvider.getDocumentsCache(),
            resourceProvider.getDownloadsCache(),
            resourceProvider.getSignedDocumentsCache()
        )

        // Then
        assertEquals(
            listOf(
                FileHelper.getDocumentsFolder(temporaryFolder.root),
                FileHelper.getDownloadsFolder(temporaryFolder.root),
                FileHelper.getSignedDocumentsFolder(temporaryFolder.root)
            ),
            folders
        )
    }
    //endregion
}
