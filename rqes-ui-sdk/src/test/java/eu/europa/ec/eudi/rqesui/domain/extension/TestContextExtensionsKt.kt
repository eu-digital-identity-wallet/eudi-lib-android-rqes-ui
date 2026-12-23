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

import android.content.Context
import android.content.res.Resources
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.util.mockedCertificatePem
import eu.europa.ec.eudi.rqesui.util.mockedExceptionWithMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.whenever
import java.io.ByteArrayInputStream

class TestContextExtensionsKt {

    @Mock
    private lateinit var context: Context

    @Mock
    private lateinit var resources: Resources

    private lateinit var closeable: AutoCloseable

    @Before
    fun setUp() {
        closeable = MockitoAnnotations.openMocks(this)
        whenever(context.resources).thenReturn(resources)
    }

    @After
    fun after() {
        closeable.close()
    }

    //region getCertificate
    // Case 1
    // 1. Provide a valid X.509 certificate as a stream from the raw resource.
    // Expected Result:
    // 1. The function should return a successful Result containing an X509Certificate.
    @Test
    fun `Given valid certificate bytes, When getCertificate is called, Then success result with X509Certificate is returned`() {
        // Given
        whenever(resources.openRawResource(certRawResId))
            .thenReturn(ByteArrayInputStream(mockedCertificatePem.toByteArray()))

        // When
        val result = context.getCertificate(certRawResId)

        // Then
        assertTrue(result.isSuccess)
        val cert = result.getOrThrow()
        assertNotNull(cert)
    }

    // Case 2
    // 1. The openRawResource call throws an exception.
    // Expected Result:
    // 1. The function should return a failure Result with an EudiRQESUiError that names the
    //    resource and keeps the cause.
    @Test
    fun `Given openRawResource throws, When getCertificate is called, Then failure names the resource and keeps the cause`() {
        // Given
        whenever(resources.getResourceEntryName(certRawResId)).thenReturn(certResourceName)
        whenever(resources.openRawResource(certRawResId))
            .thenThrow(mockedExceptionWithMessage)

        // When
        val result = context.getCertificate(certRawResId)

        // Then
        val exception = result.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        assertEquals("Certificate Error", (exception as EudiRQESUiError).title)
        assertEquals("Unable to read the certificate $certResourceName", exception.message)
        assertEquals(mockedExceptionWithMessage, exception.cause)
    }

    // Case 3
    // 1. The resource does not exist, so it has no name either.
    // Expected Result:
    // 1. The function should return a failure Result with an EudiRQESUiError that gives the
    //    resource id.
    @Test
    fun `Given the resource does not exist, When getCertificate is called, Then failure gives the resource id`() {
        // Given
        val notFound = Resources.NotFoundException()
        whenever(resources.getResourceEntryName(certRawResId)).thenThrow(notFound)
        whenever(resources.openRawResource(certRawResId)).thenThrow(notFound)

        // When
        val result = context.getCertificate(certRawResId)

        // Then
        val exception = result.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
        assertEquals("Unable to read the certificate $certRawResId", exception?.message)
        assertEquals(notFound, exception?.cause)
    }

    // Case 4
    // 1. Provide an invalid byte stream that cannot be parsed as a certificate.
    // Expected Result:
    // 1. The function should return a failure Result with an EudiRQESUiError.
    @Test
    fun `Given invalid certificate bytes, When getCertificate is called, Then failure result is returned`() {
        // Given
        whenever(resources.getResourceEntryName(certRawResId)).thenReturn(certResourceName)
        whenever(resources.openRawResource(certRawResId))
            .thenReturn(ByteArrayInputStream("not a certificate".toByteArray()))

        // When
        val result = context.getCertificate(certRawResId)

        // Then
        assertTrue(result.isFailure)
        val exception = result.exceptionOrNull()
        assertTrue(exception is EudiRQESUiError)
    }
    //endregion

    //region mock data
    private val certRawResId = 1234
    private val certResourceName = "trusted_certificate"
    //endregion
}
