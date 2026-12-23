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
import android.content.res.Resources
import androidx.annotation.RawRes
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate

/**
 * Retrieves an X.509 certificate from a raw resource.
 *
 * @param resId The resource ID of the certificate file (e.g., R.raw.my_certificate).
 * @return A [Result] containing the loaded [X509Certificate], or an [EudiRQESUiError] that names
 *         the resource which could not be read.
 */
internal fun Context.getCertificate(@RawRes resId: Int): Result<X509Certificate> = try {
    val certificate = resources.openRawResource(resId).use {
        CertificateFactory.getInstance("X509")
            .generateCertificate(it) as X509Certificate
    }
    Result.success(certificate)
} catch (e: Exception) {
    Result.failure(
        EudiRQESUiError(
            title = "Certificate Error",
            message = "Unable to read the certificate ${getResourceName(resId)}",
            cause = e
        )
    )
}

private fun Context.getResourceName(@RawRes resId: Int): String = try {
    resources.getResourceEntryName(resId)
} catch (_: Resources.NotFoundException) {
    resId.toString()
}
