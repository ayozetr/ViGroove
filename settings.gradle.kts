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

// ---------------------------------------------------------------------------
// Módulos JVM puros (Kotlin/ktor) — sirven tanto a Android como a Desktop.
// ---------------------------------------------------------------------------
include(":ktor-client-brotli")
include(":providers:common")
include(":providers:github")
include(":providers:innertube")
include(":providers:kugou")
include(":providers:lrclib")
include(":providers:piped")
include(":providers:sponsorblock")
include(":providers:translate")

// ---------------------------------------------------------------------------
// Módulos compartidos convertidos a Kotlin Multiplatform (Android + Desktop).
// ---------------------------------------------------------------------------
include(":core:data")
include(":core:database")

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
// include(":core:material-compat")
// include(":app")
