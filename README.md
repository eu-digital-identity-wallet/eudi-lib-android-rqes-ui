# EUDI Remote Qualified Electronic Signature (RQES) UI library for Android

[![License: Apache 2.0](https://img.shields.io/badge/License-Apache_2.0-blue.svg)](https://opensource.org/licenses/Apache-2.0)
[![Maven Central](https://img.shields.io/maven-central/v/eu.europa.ec.eudi/eudi-lib-android-rqes-ui.svg)](https://central.sonatype.com/artifact/eu.europa.ec.eudi/eudi-lib-android-rqes-ui)

:heavy_exclamation_mark: **Important!** Before you proceed, please read
the [EUDI Wallet Reference Implementation project description](https://github.com/eu-digital-identity-wallet/.github/blob/main/profile/reference-implementation.md)

----

## Table of contents

* [Overview](#overview)
  * [What the SDK shows the user](#what-the-sdk-shows-the-user)
  * [High-level flow](#high-level-flow)
* [Requirements](#requirements)
* [Installation](#installation)
* [How to use](#how-to-use)
  * [Quick start](#quick-start)
  * [1. Configuration](#1-configuration)
    * [QtspData fields](#qtspdata-fields)
    * [Signing algorithm](#signing-algorithm)
    * [Signature level](#signature-level)
    * [Document retrieval trust](#document-retrieval-trust)
    * [Optional signing logs](#optional-signing-logs)
  * [2. Setup](#2-setup)
  * [3. Deep link registration](#3-deep-link-registration)
  * [4. Host Activity setup](#4-host-activity-setup)
  * [5. Initialization](#5-initialization)
  * [6. Ending a session](#6-ending-a-session)
* [Theming and rebranding](#theming-and-rebranding)
  * [Colors and typography](#colors-and-typography)
  * [Header logo](#header-logo)
  * [Text and labels](#text-and-labels)
* [Error handling](#error-handling)
* [Sample app](#sample-app)
* [How to contribute](#how-to-contribute)
* [License](#license)

## Overview

This module provides core and UI functionality for the EUDI Wallet, focused on the
**Remote Qualified Electronic Signature (RQES)** service. RQES allows users to sign
documents using a qualified certificate held remotely by a Qualified Trust Service
Provider (QTSP).

The SDK supports two flows:

- **Local file flow** — your app already has a local document (PDF) selected and
  asks the SDK to sign it.
- **Remote URL flow** — your app receives a remote URL (typically via a deep link
  or QR code) which the SDK resolves to a document and then signs.

It ships ready-made Jetpack Compose screens for QTSP selection, certificate selection,
document preview, and a success/sharing screen, plus the orchestration around OAuth
authorization, credential authorization, signing, and sharing the signed document.

You configure the SDK at compile time via the `EudiRQESUiConfig` interface and drive
it at runtime through the `EudiRQESUi` object.

### What the SDK shows the user

- **Options selection screen** — pick the QTSP and signing certificate.
- **View document screen** — preview the original or signed PDF.
- **Success screen** — confirm the signed document and share it.

### High-level flow

```mermaid
sequenceDiagram
    participant App as Your app
    participant SDK as EudiRQESUi
    participant Browser as System browser
    participant QTSP

    App->>SDK: setup(application, config)
    App->>SDK: initiate(documentUri | remoteUri)
    SDK-->>App: launches signing UI
    SDK->>Browser: opens the service authorization URL
    Browser->>QTSP: user authenticates
    QTSP-->>App: deep link with code and state (via browser redirect)
    App->>SDK: resume(authorizationCode, authorizationState)
    SDK-->>App: user selects the signing certificate
    SDK->>Browser: opens the credential authorization URL
    Browser->>QTSP: user approves the signature
    QTSP-->>App: deep link with a new code and state
    App->>SDK: resume(authorizationCode, authorizationState)
    SDK->>QTSP: sign document
    QTSP-->>SDK: signed document
    SDK-->>App: Success screen
```

## Requirements

- Android 10 (API level 29) or higher
- Java 17 bytecode (the SDK is compiled with `JvmTarget.JVM_17`). The RQES Core library
  it depends on is built for Java 21: JVM unit tests that load its classes need a Java 21
  runtime, and a host app written in Java must be built with JDK 21.
- A Kotlin app is recommended — the public API uses Kotlin `value class` types
  (`DocumentUri`, `RemoteUri`). The SDK ships its own Jetpack Compose UI, so your app
  does **not** need to use Compose itself.

## Installation

The library is published on Maven Central. Add the dependency to your app's
`build.gradle.kts`:

```kotlin
dependencies {
    implementation("eu.europa.ec.eudi:eudi-lib-android-rqes-ui:$version")
}
```

Replace `$version` with the latest released version from
[Maven Central](https://central.sonatype.com/artifact/eu.europa.ec.eudi/eudi-lib-android-rqes-ui)
or the [GitHub releases](https://github.com/eu-digital-identity-wallet/eudi-lib-android-rqes-ui/releases) page.

## How to use

### Quick start

1. Add the [dependency](#installation).
2. Implement `EudiRQESUiConfig` with the data that your QTSP gave you ([section 1](#1-configuration)).
3. Call `EudiRQESUi.setup(...)` in your `Application` ([section 2](#2-setup)).
4. Register the callback link of the QTSP and pass its `code` and `state` to `EudiRQESUi.resume(...)`
   ([sections 3](#3-deep-link-registration) and [4](#4-host-activity-setup)).
5. Call `EudiRQESUi.initiate(...)` with the PDF to sign ([section 5](#5-initialization)).

The [sample app](#sample-app) does all of this and runs as it is.

### 1. Configuration

Implement `EudiRQESUiConfig` to supply runtime configuration to the SDK.

| Property                  | Required | Default                            | Purpose                                                                |
|---------------------------|----------|------------------------------------|------------------------------------------------------------------------|
| `qtsps`                   | Yes      | —                                  | List of Qualified Trust Service Providers the user can pick from.      |
| `documentRetrievalConfig` | Yes      | —                                  | Certificate-trust policy for resolving remote documents (required even for local-only flows). |
| `translations`            | No       | English defaults built into the SDK | Override or extend localized strings.                                  |
| `themeManager`            | No       | Built-in light/dark theme          | Customize colors and typography (see [Theming](#theming-and-rebranding)). |
| `printLogs`               | No       | `false`                            | Print logs with Timber. If your app has planted trees, only those get the logs. |
| `signingLogger`           | No       | `null`                             | Receive signing results (see [Optional signing logs](#optional-signing-logs)). |

Example (mirrors the [`:test-app`](test-app/) reference implementation):

```kotlin
class RQESConfigImpl(val context: Context) : EudiRQESUiConfig {

    override val qtsps: List<QtspData>
        get() = listOf(
            QtspData(
                // Human-readable name shown in the QTSP picker.
                name = "Wallet-Centric",
                // QTSP CSC v2 endpoint.
                endpoint = "https://walletcentric.signer.eudiw.dev/csc/v2".toUriOrEmpty(),
                // Timestamp Authority URL. Used only by a conformanceLevel with a timestamp.
                tsaUrl = "https://timestamp.sectigo.com/qualified",
                // OAuth2 client credentials issued by the QTSP. These are public demo values.
                clientId = "wallet-client",
                clientSecret = "somesecret2",
                // Deep link the QTSP redirects to after authorization.
                // Must match your app's intent filter (see section 3).
                authFlowRedirectionURI = URI.create("rqes://oauth/callback"),
                // Algorithm used to hash the document before signing.
                hashAlgorithm = HashAlgorithmOID.SHA_256,
                // Optional — algorithm used to sign the document hash.
                // Defaults to FirstSupportedByCredential (see below).
                signingAlgorithm = RQESService.SigningAlgorithm.FirstSupportedByCredential,
                // Optional — level of the signature. Defaults to ADES_B_B, without a timestamp.
                conformanceLevel = ConformanceLevel.ADES_B_T,
            )
        )

    override val documentRetrievalConfig: DocumentRetrievalConfig
        get() = DocumentRetrievalConfig.X509Certificates(
            context = context,
            certificates = listOf(R.raw.my_certificate),
            shouldLog = BuildConfig.DEBUG,
        )

    // Optional — overrides for individual localized strings.
    override val translations: Map<String, Map<LocalizableKey, String>>
        get() = mapOf(
            "en" to mapOf(LocalizableKey.View to "VIEW")
        )

    override val printLogs: Boolean
        get() = BuildConfig.DEBUG
}
```

You can supply multiple `QtspData` entries; the user selects one in the options screen.

#### QtspData fields

| Property                 | Required | Default                     | Purpose                                                                          |
|--------------------------|----------|-----------------------------|----------------------------------------------------------------------------------|
| `name`                   | Yes      | —                           | Human-readable name shown in the QTSP picker.                                    |
| `endpoint`               | Yes      | —                           | QTSP CSC v2 endpoint.                                                            |
| `tsaUrl`                 | Yes      | — (nullable)                | Timestamp Authority URL. Used only by a `conformanceLevel` with a timestamp, and required for one. |
| `clientId`               | Yes      | —                           | OAuth2 client id issued by the QTSP.                                             |
| `clientSecret`           | Yes      | —                           | OAuth2 client secret issued by the QTSP.                                         |
| `authFlowRedirectionURI` | Yes      | —                           | Deep link the QTSP redirects to after authorization (see [section 3](#3-deep-link-registration)). |
| `hashAlgorithm`          | Yes      | —                           | Algorithm used to hash the document before signing.                              |
| `signingAlgorithm`       | No       | `FirstSupportedByCredential` | Algorithm used to sign the document hash (see below).                           |
| `conformanceLevel`       | No       | `ADES_B_B`                  | Level of the signature (see [Signature level](#signature-level)).                |

> **The client secret is not a secret.** Anyone can read a value that is shipped inside an app.
> Do not put a confidential `clientSecret` here: agree with the QTSP on a client whose secret may
> be public.

#### Signing algorithm

`signingAlgorithm` controls which algorithm the QTSP uses to sign the document hash. It
takes an `RQESService.SigningAlgorithm`, which has two variants:

```kotlin
// Default — use the first algorithm advertised by the credential the user selects.
// Always supported by that credential, but you don't control which one is picked.
signingAlgorithm = RQESService.SigningAlgorithm.FirstSupportedByCredential

// Pin a specific algorithm.
signingAlgorithm = RQESService.SigningAlgorithm.Specific(SigningAlgorithmOID.ECDSA_SHA256)
```

The algorithm is resolved when the user selects a credential. A `Specific` algorithm
**must** be one that credential supports — otherwise signing fails and the SDK shows its
error screen (see [Error handling](#error-handling)). Prefer `FirstSupportedByCredential`
unless you have a concrete reason to pin one, such as a policy that mandates a particular
algorithm.

`SigningAlgorithmOID` provides constants for the common OIDs (`RSA_SHA256`, `RSA_SHA384`,
`RSA_SHA512`, `ECDSA_SHA256`, `ECDSA_SHA384`, `ECDSA_SHA512`, and others); you can also
construct one from a raw OID string.

Because the setting lives on `QtspData`, it is configured per QTSP — different providers
in your `qtsps` list can use different algorithms.

#### Signature level

`conformanceLevel` sets how long the signature can be validated. It takes a
`ConformanceLevel` and is configured per QTSP:

| Level        | The signature contains                                          | Needs `tsaUrl` |
|--------------|-----------------------------------------------------------------|----------------|
| `ADES_B_B`   | The signature and the signing certificate. This is the default. | No             |
| `ADES_B_T`   | Also a timestamp.                                               | Yes            |
| `ADES_B_LT`  | Also the revocation information of the certificates.            | Yes            |
| `ADES_B_LTA` | Also an archive timestamp over all of it.                       | Yes            |

A level that needs a `tsaUrl` and has none, or any other `ConformanceLevel`, is refused with
an `IllegalArgumentException` when the `QtspData` is created.

For the last two levels the SDK downloads the revocation information while it signs: the CRL of
the signing certificates and the OCSP response of the timestamp certificate, from the addresses
that the certificates name. If a CRL cannot be downloaded, the signing fails. If a certificate names
no address, or the OCSP response cannot be downloaded, the document is signed without that
information and the SDK does not report it, so validate a signed document before you rely on these
levels.

These addresses, and often the `tsaUrl`, start with `http://`. Android blocks such connections by
default, so allow the hosts that your QTSP uses in the network security configuration of your app.

#### Document retrieval trust

`documentRetrievalConfig` is required even if you only use the local-file flow, although
it only takes effect when resolving *remote* documents. Besides
`DocumentRetrievalConfig.X509Certificates` (shown above — trusts certificates bundled as
raw resources, all of which must be readable), you can pass
`DocumentRetrievalConfig.X509CertificateImpl` with your own `X509CertificateTrust`, or
`DocumentRetrievalConfig.NoValidation` to skip certificate validation (useful for local-only
integrations or testing).

#### Optional signing logs

Override `signingLogger` in your `EudiRQESUiConfig` to receive signing results for
both local-file and remote-URL flows. The default is `null` (disabled), independently
of `printLogs`.

Add the following property to your configuration:

```kotlin
import eu.europa.ec.eudi.rqes.core.RqesSigningLogger

override val signingLogger: RqesSigningLogger = RqesSigningLogger { record ->
    signingHistory.enqueue(record)
}
```

Here `signingHistory` represents your application's recorder. The SDK forwards
callbacks directly, without switching threads. Keep callback work brief, and manage
background storage and errors in your application. The SDK does not store signing history.

The callback receives a `RqesSigningRecord` with the following fields:

- `outcome`: `Completed` or `Failed`, with an optional failure reason.
- `certificateSerialNumber`: the signing certificate serial number, when available.
- `documents`: document labels, optional DTBS/R digests and optional byte sizes.
- `serviceName`: the record's nonblank name and language tag, when available. Otherwise,
  the SDK uses the selected QTSP's nonblank name with `languageTag = "und"`
  (undetermined), since `QtspData.name` has no declared language. If neither name
  is usable, this field is `null`.

The SDK forwards the records it receives. It does not create additional records for
authorization, navigation, saving, sharing or document dispatch.

### 2. Setup

Call `setup()` once, typically from your `Application.onCreate()`. This wires the
SDK's Koin modules and applies your config.

```kotlin
class MyApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        EudiRQESUi.setup(
            application = this,
            config = RQESConfigImpl(this),
            // Optional: if your app already uses Koin, pass it here so the
            // SDK adds its modules to your application instead of starting its own.
            koinApplication = null,
        )
    }
}
```

### 3. Deep link registration

The SDK relies on the system browser for OAuth and (optionally) a deep link for
same-device document retrieval. Register the corresponding intent filters on the
Activity that should receive them.

#### OAuth callback

This must match the `authFlowRedirectionURI` set in `QtspData`. For
`URI.create("rqes://oauth/callback")`:

```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />

    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />

    <!-- scheme is the literal scheme without "://" -->
    <data
        android:scheme="rqes"
        android:host="oauth"
        android:path="/callback" />
</intent-filter>
```

Alternatively, you can use [Android App Links](https://developer.android.com/studio/write/app-link-indexing).

#### Document retrieval (same-device flow)

Only needed if you support the remote-URL flow. Your app receives the remote
URL via this deep link and passes it to `EudiRQESUi.initiate(remoteUri = ...)`.

```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />

    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />

    <data
        android:scheme="your_scheme"
        android:host="your_host" />
</intent-filter>
```

### 4. Host Activity setup

The Activity that hosts the deep-link filters needs two things, otherwise the
return from OAuth will not work:

- **`android:launchMode="singleTask"`** in the manifest so the existing instance
  receives the deep link instead of launching a new one.
- An **`onNewIntent` override** that extracts the `code` and `state` query
  parameters from the OAuth callback and, when both are present, forwards them to
  `EudiRQESUi.resume(...)`. Pass the `state` exactly as received: the SDK checks it
  against the state of the authorization request. A signing has two such redirects, one
  for the service authorization and one for the credential authorization, each with its
  own `state`: forward each callback as it arrives and do not keep a state from an
  earlier one.

Any app or web page can open the callback link. The SDK continues only with the callback it
waits for. While the user is in the browser, a callback with another `state` changes nothing.
When no authorization is open, `resume` shows the current step of the signing again, because
the link has brought your Activity in front of the SDK. A signing that has already started goes
on meanwhile.

If the user declines at the signing service, the link carries an `error` and no `code`. Do not
forward it. The signing stays open: show it again with `showOpenSession`, or end it with `reset()`
(see [Ending a session](#6-ending-a-session)).

Without a signing session, for example because Android has closed your app while the user was
in the browser, `resume` throws `EudiRQESUiError`, so catch it and tell the user to start the
signing again.

```kotlin
import eu.europa.ec.eudi.rqesui.domain.entities.error.EudiRQESUiError
import eu.europa.ec.eudi.rqesui.domain.util.safeLet

class HostActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            checkIntent(intent)
        }
        // ... your normal setContent { } here
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        checkIntent(intent)
    }

    private fun checkIntent(intent: Intent) {
        safeLet(
            intent.data?.getQueryParameter("code"),
            intent.data?.getQueryParameter("state")
        ) { code, state ->
            try {
                EudiRQESUi.resume(
                    context = this,
                    authorizationCode = code,
                    authorizationState = state,
                )
            } catch (_: EudiRQESUiError) {
                Toast.makeText(this, "Please start the signing again", Toast.LENGTH_LONG).show()
            }
        }
    }
}
```

### 5. Initialization

#### Local file

Start the signing process with the URI of a local PDF (for example, one returned
by `ActivityResultContracts.OpenDocument`).

```kotlin
EudiRQESUi.initiate(
    context = activity,
    documentUri = DocumentUri(fileUri),
)
```

#### Remote URL for document retrieval

Start the signing process with a remote URL (for example, extracted from a QR
code or the document-retrieval deep link above).

```kotlin
EudiRQESUi.initiate(
    context = activity,
    remoteUri = RemoteUri(remoteUri),
)
```

Pass the link exactly as you received it, without decoding it.

In both cases, the SDK opens its own Activity (`EudiRQESContainer`) and drives the
flow until either the success screen completes or the user cancels.

### 6. Ending a session

The SDK ends the signing session when the user finishes or cancels. To end it from your app,
for example when the user logs out, call:

```kotlin
EudiRQESUi.reset()
```

This closes the SDK's screen, forgets the authorization with the QTSP and deletes the SDK's copies
of the documents. A session also stays open while the user is in the browser, or if your app closes
the SDK's screen in another way, so call `reset()` if the signing must not continue.

Android closes the SDK's screen when the user leaves your app during a signing and comes back
through its launcher icon, because your Activity is `singleTask`. To show the current step again,
call `showOpenSession` when that intent arrives. It returns `false` if no signing is open. If your
app has a lock of its own, call it only after the user has unlocked your app, because the SDK opens
its screen in front of yours. In the Activity of [section 4](#4-host-activity-setup):

```kotlin
override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    checkIntent(intent)
    if (intent.action == Intent.ACTION_MAIN) {
        EudiRQESUi.showOpenSession(context = this)
    }
}
```

The SDK keeps its copies in the cache of your app and deletes them when the session ends. A signed
document that the user has shared stays, because the app that receives it may read it later.
`setup()` or the next session deletes it once it is a day old, and `reset()` deletes it at once.

## Theming and rebranding

The SDK renders its screens with **its own Material 3 Compose theme** — your
app's theme is not applied to them. It automatically follows the system light/dark
setting and shows the matching color set (Material You dynamic color is not used).

You can rebrand the SDK along three independent axes, all wired through your
`EudiRQESUiConfig`:

| What you change      | How                                                  | Types / resources                                          |
|----------------------|------------------------------------------------------|------------------------------------------------------------|
| Colors & typography  | Override `themeManager`                              | `ThemeManager.Builder`, `ThemeColorsTemplate`, `ThemeTypographyTemplate` |
| Header logo          | Shadow the SDK drawable in your app module           | `ic_logo_icon_and_text`                                    |
| Text & labels        | Override `translations`                              | `LocalizableKey` (see [Configuration](#1-configuration))   |

> The public theming types live under `eu.europa.ec.eudi.rqesui.infrastructure.theme`
> (and its `templates` / `templates.structures` sub-packages). The SDK's built-in
> palette and typography are `internal`, so you build your own templates rather than
> tweaking the defaults.

### Colors and typography

Override the `themeManager` property and assemble a `ThemeManager` with the builder.
Colors are passed as a `ThemeColorsTemplate` (one for light, optionally one for dark);
fonts and text styles as a `ThemeTypographyTemplate`.

```kotlin
override val themeManager: ThemeManager
    get() = ThemeManager.Builder()
        .withLightColors(brandLightColors)
        .withDarkColors(brandDarkColors)   // optional — light colors are reused if omitted
        .withTypography(brandTypography)
        .build()
```

**Colors.** Every Material 3 role is required (there are no per-field defaults). Values
are ARGB `Long` literals, e.g. `0xFF2A5FD9`:

```kotlin
private val brandLightColors = ThemeColorsTemplate(
    primary = 0xFF2A5FD9,
    onPrimary = 0xFFFFFFFF,
    primaryContainer = 0xFFEADDFF,
    onPrimaryContainer = 0xFF21005D,
    secondary = 0xFFD6D9F9,
    // … provide every remaining role: the secondary/tertiary/error families,
    // background, surface and the surface*/surfaceContainer* slots, outline, scrim,
    // the inverse* roles and the *Fixed accent roles.
)
// private val brandDarkColors = ThemeColorsTemplate( … )
```

See `ThemeColorsTemplate` for the full list of roles to fill in.

**Typography.** All 15 text styles must be supplied. Each `ThemeTextStyle` field is
optional and falls back to Compose defaults when omitted. Bundle your font files under
`res/font` and reference them via `ThemeFont`:

```kotlin
private val brandFont = ThemeFont(
    res = R.font.my_brand_font,
    weight = ThemeFontWeight.W400,
    style = ThemeFontStyle.Normal,
)

private val brandTypography = ThemeTypographyTemplate(
    headlineSmall = ThemeTextStyle(
        fontFamily = listOf(brandFont),
        fontSize = 24,
        lineHeight = 32,
        letterSpacing = 0f,
        textAlign = ThemeTextAlign.Start,
    ),
    // … provide the remaining styles: display{Large,Medium,Small},
    // headline{Large,Medium}, title{Large,Medium,Small},
    // body{Large,Medium,Small} and label{Large,Medium,Small}.
)
```

> A few internal accent colors (success, warning, divider) are not part of
> `ThemeColorsTemplate` and cannot currently be themed.

### Header logo

The header/success area shows a single logo drawable, `ic_logo_icon_and_text`, which
combines the mark and the wordmark. It is not exposed through config — rebrand it by
**shadowing the resource**: declare a drawable with the same name in your app module and
it overrides the SDK's at resource-merge time.

```
your-app/src/main/res/drawable/ic_logo_icon_and_text.xml
```

Within the drawable, the wordmark paths use `?colorOnSurface`, so the text adapts to
light/dark automatically, while the mark carries its own brand colors. Optionally
override the `content_description_logo_icon_and_text` string for accessibility.

### Text and labels

All user-facing copy is overridden through `translations` (shown in
[Configuration](#1-configuration)): map any `LocalizableKey` to your own wording. For
keys that take runtime arguments, keep the `@arg` placeholder (the `ARGUMENTS_SEPARATOR`
token) where the value should be inserted — for example
`LocalizableKey.Certificate to "Cert @arg"`.

## Error handling

The SDK exposes errors via `EudiRQESUiError`, a subclass of `Exception`. Methods
that can throw it are annotated with `@Throws(EudiRQESUiError::class)`:

- `EudiRQESUi.initiate(...)` — thrown if the supplied `context` is not an Activity, or if
  the name of the local document cannot be read. A session that is already open is kept.
- `EudiRQESUi.resume(...)` — thrown if there is no signing session (`initiate(...)` was
  not called, the session has ended, or Android closed your app in the meantime), or if
  the supplied `context` is not an Activity.
- `EudiRQESUi.showOpenSession(...)` — thrown if the supplied `context` is not an Activity.

Failures that happen *inside* the SDK's UI (network errors during OAuth,
certificate listing, signing, etc.) are surfaced on the in-SDK error screen and
do not propagate out to your app.

## Sample app

The [`:test-app`](test-app/) module is a complete, runnable application that
demonstrates the main integration points: a configured `EudiRQESUiConfig`, deep-link
registration, Activity wiring, and both local-file and remote-URL flows. It is
the canonical reference if anything in this README is ambiguous.

## How to contribute

We welcome contributions to this project. To ensure that the process is smooth for everyone
involved, follow the guidelines found in [CONTRIBUTING.md](CONTRIBUTING.md).

## License

Copyright (c) 2026 European Commission

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
