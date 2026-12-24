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

package eu.europa.ec.eudi.rqesui.util

const val mockedPlainFailureMessage = "Failure message"
const val mockedGenericErrorTitle = "resourceProvider's genericErrorTitle"
const val mockedGenericErrorMessage = "resourceProvider's genericErrorMessage"
const val mockedGenericServiceErrorMessage = "resourceProvider's genericServiceErrorMessage"
const val mockedAuthorizationUrl = "https://endpoint.com/mockedAuthorizationUrl"
const val mockedDocumentName = "Document.pdf"
const val mockedLocalizedText = "Localized text"
const val mockedPreferencesKey = "preferences_key"
const val mockedPreferenceStringValue = "preference value"
const val mockedDefaultPreferenceValue = "default value"
const val mockedQtspName = "mocked QTSP name"
const val mockedQtspNotFound = "mocked QTSP not found message"
const val mockedTsaUrl = "https://timestamp.endpoint.com"
const val mockedClientId = "mocked_client_id"
const val mockedClientSecret = "mocked_client_secret"
const val mockedAuthorizationCode = "mockedAuthorizationCode"
const val mockedAuthorizationState = "mockedAuthorizationState"
const val mockedCertificatesNotFoundMessage = "No certificates found"
const val mockedBrowserErrorMessage = "Unable to open browser"
const val mockedCertificateName = "Certificate 1"
const val mockedUri = "https://mocked.uri.com"
const val mockedLocalFileUri = "content://mocked.provider/signed_pdfs/Document.pdf"
const val mockedInvalidUri = "mocked_invalid_uri_string"
const val mockedQtspEndpoint = "https://qtsp.endpoint.com"
const val mockedAuthorizationHttpsUrl = "https://rqes.com/authorization"
const val mockedDocumentNotFoundMessage = "mocked document not found message"
const val mockedFetchCertificatesFailureMessage = "mocked failed to fetch certificates message"
const val mockedSerializedConfig = "mockedSerializedConfig"

val mockedExceptionWithMessage = RuntimeException("Exception to test interactor.")
val mockedExceptionWithNoMessage = RuntimeException()

/**
 * A self-signed test certificate, widely used in open-source tests (e.g., the Go standard library).
 */
val mockedCertificatePem = """
    -----BEGIN CERTIFICATE-----
    MIIBhTCCASugAwIBAgIQIRi6zePL6mKjOipn+dNuaTAKBggqhkjOPQQDAjASMRAw
    DgYDVQQKEwdBY21lIENvMB4XDTE3MTAyMDE5NDMwNloXDTE4MTAyMDE5NDMwNlow
    EjEQMA4GA1UEChMHQWNtZSBDbzBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABD0d
    7VNhbWvZLWPuj/RtHFjvtJBEwOkhbN/BnnE8rnZR8+sbwnc/KhCk3FhnpHZnQz7B
    5aETbbIgmuvewdjvSBSjYzBhMA4GA1UdDwEB/wQEAwICpDATBgNVHSUEDDAKBggr
    BgEFBQcDATAPBgNVHRMBAf8EBTADAQH/MCkGA1UdEQQiMCCCDmxvY2FsaG9zdDo1
    NDUzgg4xMjcuMC4wLjE6NTQ1MzAKBggqhkjOPQQDAgNIADBFAiEA2zpJEPQyz6/l
    Wf86aX6PepsntZv2GYlA5UpabfT2EZICICpJ5h/iI+i341gBmLiAFQOyTDT+/wQc
    6MF9+Yw1Yy0t
    -----END CERTIFICATE-----
""".trimIndent()
