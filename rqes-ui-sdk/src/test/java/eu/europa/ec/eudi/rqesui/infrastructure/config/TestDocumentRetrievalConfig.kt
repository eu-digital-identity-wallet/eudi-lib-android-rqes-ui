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

package eu.europa.ec.eudi.rqesui.infrastructure.config

import android.content.Context
import android.content.res.Resources
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.util.mockedCertificatePem
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.io.ByteArrayInputStream

class TestDocumentRetrievalConfig {

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var resources: Resources

    private lateinit var closeable: AutoCloseable

    private val readableCertificate = 1
    private val damagedCertificate = 2

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(context.resources).thenReturn(resources)
        whenever(resources.openRawResource(readableCertificate))
            .thenReturn(ByteArrayInputStream(mockedCertificatePem.toByteArray()))
        whenever(resources.openRawResource(damagedCertificate))
            .thenReturn(ByteArrayInputStream("not a certificate".toByteArray()))
        whenever(resources.getResourceEntryName(damagedCertificate))
            .thenReturn("damaged_certificate")
    }

    @After
    fun after() {
        closeable.close()
    }

    //region X509Certificates
    // Case 1
    // 1. Every certificate can be read.
    // Expected Result:
    // 1. The trust is built, and built only once.
    @Test
    fun `Given Case 1, When impl is read twice, Then the certificates are read once`() {
        // Given
        val config = DocumentRetrievalConfig.X509Certificates(
            context = context,
            certificates = listOf(readableCertificate)
        )

        // When
        val first = config.impl
        val second = config.impl

        // Then
        assertSame(first, second)
        verify(resources, times(1)).openRawResource(readableCertificate)
    }

    // Case 2
    // 1. One of two certificates cannot be read.
    // Expected Result:
    // 1. EudiRQESUiError is thrown, and it names the certificate. The other one is not used alone.
    @Test
    fun `Given Case 2, When impl is read, Then the certificate that cannot be read is named`() {
        // Given
        val config = DocumentRetrievalConfig.X509Certificates(
            context = context,
            certificates = listOf(readableCertificate, damagedCertificate)
        )

        // When
        val error = assertThrows(EudiRQESUiError::class.java) { config.impl }

        // Then
        assertEquals("Unable to read the certificate damaged_certificate", error.message)
    }
    //endregion
}
