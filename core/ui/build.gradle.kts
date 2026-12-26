plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

val enableAndroid = providers.gradleProperty("vigroove.enableAndroid").orNull.toBoolean()
if (enableAndroid) pluginManager.apply("com.android.library")

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())

    jvm("desktop")
    if (enableAndroid) androidTarget()

    sourceSets {
        commonMain.dependencies {
            implementation(projects.core.data)

            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            implementation(compose.ui)
            implementation(compose.material3)
            implementation(libs.compose.shimmer)
        }

        named("desktopTest") {
            dependencies { implementation(libs.kotlin.test.junit) }
        }

        if (enableAndroid) {
            androidMain.dependencies {
                implementation(libs.core.ktx)
                implementation(libs.palette)
                implementation(libs.compose.ui.fonts)
            }
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.core.ui"
        compileSdk = 37
        compileSdkMinor = 1

        defaultConfig {
            minSdk = 21
        }
    }
}
