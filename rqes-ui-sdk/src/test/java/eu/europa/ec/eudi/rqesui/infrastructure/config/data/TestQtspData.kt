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

package eu.europa.ec.eudi.rqesui.infrastructure.config.data

import android.os.Parcel
import eu.europa.ec.eudi.rqes.ConformanceLevel
import eu.europa.ec.eudi.rqes.HashAlgorithmOID
import eu.europa.ec.eudi.rqes.SigningAlgorithmOID
import eu.europa.ec.eudi.rqes.core.RQESService
import eu.europa.ec.eudi.rqesui.domain.extension.toUriOrEmpty
import eu.europa.ec.eudi.rqesui.util.mockedClientId
import eu.europa.ec.eudi.rqesui.util.mockedClientSecret
import eu.europa.ec.eudi.rqesui.util.mockedQtspEndpoint
import eu.europa.ec.eudi.rqesui.util.mockedQtspName
import eu.europa.ec.eudi.rqesui.util.mockedTsaUrl
import eu.europa.ec.eudi.rqesui.util.mockedUri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.URI

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class TestQtspData {

    private fun qtspData(
        signingAlgorithm: RQESService.SigningAlgorithm = RQESService.SigningAlgorithm.FirstSupportedByCredential,
        conformanceLevel: ConformanceLevel = ConformanceLevel.ADES_B_B,
        tsaUrl: String? = mockedTsaUrl,
    ) = QtspData(
        name = mockedQtspName,
        endpoint = mockedQtspEndpoint.toUriOrEmpty(),
        tsaUrl = tsaUrl,
        clientId = mockedClientId,
        clientSecret = mockedClientSecret,
        authFlowRedirectionURI = URI.create(mockedUri),
        hashAlgorithm = HashAlgorithmOID.SHA_256,
        signingAlgorithm = signingAlgorithm,
        conformanceLevel = conformanceLevel,
    )

    private fun QtspData.parcelRoundTrip(): QtspData {
        val parcel = Parcel.obtain()
        return try {
            parcel.writeParcelable(this, 0)
            parcel.setDataPosition(0)
            @Suppress("DEPRECATION")
            requireNotNull(parcel.readParcelable(QtspData::class.java.classLoader))
        } finally {
            parcel.recycle()
        }
    }

    //region signingAlgorithm

    // Case 1:
    // QtspData is created without specifying a signing algorithm.
    // Expected: the default is FirstSupportedByCredential, preserving the behavior of letting
    // the selected credential decide.
    @Test
    fun `Given no signing algorithm, When QtspData is created, Then FirstSupportedByCredential is the default`() {
        // When
        val signingAlgorithm = qtspData().signingAlgorithm

        // Then
        assertEquals(
            RQESService.SigningAlgorithm.FirstSupportedByCredential,
            signingAlgorithm
        )
    }

    // Case 2:
    // QtspData holding FirstSupportedByCredential is written to and read back from a Parcel.
    // Expected: the object is restored unchanged.
    @Test
    fun `Given FirstSupportedByCredential, When QtspData is parcelled, Then it round-trips unchanged`() {
        // Given
        val original = qtspData(RQESService.SigningAlgorithm.FirstSupportedByCredential)

        // When
        val restored = original.parcelRoundTrip()

        // Then
        assertEquals(original, restored)
        assertEquals(
            RQESService.SigningAlgorithm.FirstSupportedByCredential,
            restored.signingAlgorithm
        )
    }

    // Case 3:
    // QtspData holding a Specific signing algorithm is written to and read back from a Parcel.
    // Expected: the object is restored unchanged, including the algorithm OID.
    @Test
    fun `Given a Specific signing algorithm, When QtspData is parcelled, Then it round-trips unchanged`() {
        // Given
        val expectedAlgorithm =
            RQESService.SigningAlgorithm.Specific(SigningAlgorithmOID.ECDSA_SHA256)
        val original = qtspData(expectedAlgorithm)

        // When
        val restored = original.parcelRoundTrip()

        // Then
        assertEquals(original, restored)
        assertEquals(expectedAlgorithm, restored.signingAlgorithm)
        assertEquals(
            SigningAlgorithmOID.ECDSA_SHA256.value,
            (restored.signingAlgorithm as RQESService.SigningAlgorithm.Specific).oid.value
        )
    }

    //endregion

    //region conformanceLevel

    // Case 1:
    // QtspData is created without a conformance level and without a timestamp service.
    // Expected: the default is a signature without a timestamp.
    @Test
    fun `Given no conformance level, When QtspData is created, Then ADES_B_B is the default`() {
        // When
        val qtspData = QtspData(
            name = mockedQtspName,
            endpoint = mockedQtspEndpoint.toUriOrEmpty(),
            tsaUrl = null,
            clientId = mockedClientId,
            clientSecret = mockedClientSecret,
            authFlowRedirectionURI = URI.create(mockedUri),
            hashAlgorithm = HashAlgorithmOID.SHA_256,
        )

        // Then
        assertEquals(ConformanceLevel.ADES_B_B, qtspData.conformanceLevel)
    }

    // Case 2:
    // QtspData has a level with a timestamp, but no timestamp service.
    // Expected: it is refused, so the mistake is found before the user signs.
    @Test
    fun `Given no tsaUrl, When QtspData is created with a level that needs a timestamp, Then it is refused`() {
        listOf(
            ConformanceLevel.ADES_B_T,
            ConformanceLevel.ADES_B_LT,
            ConformanceLevel.ADES_B_LTA,
        ).forEach { level ->
            listOf(null, "", " ").forEach { tsaUrl ->
                // Then
                assertThrows(IllegalArgumentException::class.java) {
                    qtspData(conformanceLevel = level, tsaUrl = tsaUrl)
                }
            }
        }
    }

    // Case 3:
    // QtspData has a level that the signing library knows but cannot create.
    // Expected: it is refused.
    @Test
    fun `Given a level that cannot be created, When QtspData is created, Then it is refused`() {
        // Then
        assertThrows(IllegalArgumentException::class.java) {
            qtspData(conformanceLevel = ConformanceLevel.ADES_T, tsaUrl = mockedTsaUrl)
        }
    }

    // Case 4:
    // QtspData holding a conformance level is written to and read back from a Parcel.
    // Expected: the object is restored unchanged.
    @Test
    fun `Given a conformance level, When QtspData is parcelled, Then it round-trips unchanged`() {
        // Given
        val original = qtspData(
            conformanceLevel = ConformanceLevel.ADES_B_LTA,
            tsaUrl = mockedTsaUrl
        )

        // When
        val restored = original.parcelRoundTrip()

        // Then
        assertEquals(original, restored)
    }

    //endregion
}
