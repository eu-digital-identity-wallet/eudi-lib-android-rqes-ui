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

package eu.europa.ec.eudi.rqesui.domain.controller

import eu.europa.ec.eudi.rqesui.infrastructure.config.EudiRQESUiConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import timber.log.Timber

class TestLogController {

    @Mock
    private lateinit var config: EudiRQESUiConfig

    private lateinit var closeable: AutoCloseable

    @Before
    fun before() {
        closeable = MockitoAnnotations.openMocks(this)
        Timber.uprootAll()
    }

    @After
    fun after() {
        Timber.uprootAll()
        closeable.close()
    }

    @Test
    fun `Given the host prints its own logs, When the SDK logs a line, Then it is printed once`() {
        // Given
        val hostTree = RecordingTree()
        Timber.plant(hostTree)
        whenever(config.printLogs).thenReturn(true)
        val controller = LogControllerImpl(config)

        // When
        controller.e { "line" }

        // Then
        assertEquals(listOf(hostTree), Timber.forest())
        assertEquals(listOf("line"), hostTree.lines)
    }

    @Test
    fun `Given a host without logs, When the SDK is told to print them, Then one tree is planted`() {
        // Given
        whenever(config.printLogs).thenReturn(true)

        // When
        repeat(2) { LogControllerImpl(config) }

        // Then
        assertEquals(1, Timber.treeCount)
    }

    @Test
    fun `Given logs are off, When the SDK logs a line, Then nothing is printed`() {
        // Given
        whenever(config.printLogs).thenReturn(false)
        val controller = LogControllerImpl(config)
        val treesOfTheSdk = Timber.treeCount
        val hostTree = RecordingTree()
        Timber.plant(hostTree)

        // When
        controller.e { "line" }

        // Then
        assertEquals(0, treesOfTheSdk)
        assertEquals(emptyList<String>(), hostTree.lines)
    }

    private class RecordingTree : Timber.Tree() {
        val lines = mutableListOf<String>()

        override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
            lines += message
        }
    }
}
