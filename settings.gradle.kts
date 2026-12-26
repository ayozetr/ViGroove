@file:Suppress("UnstableApiUsage")

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}

pluginManagement {
    resolutionStrategy {
        repositories {
            google()
            mavenCentral()
            gradlePluginPortal()
        }
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "vigroove"

// `:app` y `:core:material-compat` son **Android puro** (aplican AGP sin gating interno), así que
// no se pueden incluir siempre: en un build de escritorio (sin SDK) su configuración fallaría. Se
// incluyen SOLO cuando se pide Android. El resto de módulos KMP se incluyen siempre y gatean su
// target Android dentro de su build.gradle.kts, por eso no van aquí.
val enableAndroid = providers.gradleProperty("vigroove.enableAndroid").orNull.toBoolean()

// ---------------------------------------------------------------------------
// Módulos JVM puros (Kotlin/ktor) — sirven tanto a Android como a Desktop.
// ---------------------------------------------------------------------------
include(":ktor-client-brotli")
include(":providers:common")
include(":providers:deezer")
include(":providers:github")
include(":providers:innertube")
include(":providers:kugou")
include(":providers:lrclib")
include(":providers:piped")
include(":providers:radiobrowser")
include(":providers:sponsorblock")
include(":providers:translate")

// ---------------------------------------------------------------------------
// Módulos compartidos convertidos a Kotlin Multiplatform (Android + Desktop).
// ---------------------------------------------------------------------------
include(":core:data")
include(":core:database")
// Import de playlists (Spotify/Apple/…): lógica compartida, sin la UI ni el guardado (eso es por plataforma).
include(":core:musicimport")

// App de escritorio (Compose for Desktop).
include(":composeApp")

// ---------------------------------------------------------------------------
// Aparcados hasta su conversión a KMP (o hasta la Fase 5 para :app, que
// requiere Android SDK + NDK + Chaquopy). Se irán reactivando uno a uno.
// ---------------------------------------------------------------------------
include(":core:ui")
include(":compose:persist")
include(":compose:preferences")
include(":compose:reordering")
include(":compose:routing")
if (enableAndroid) include(":core:material-compat")
if (enableAndroid) include(":app")
