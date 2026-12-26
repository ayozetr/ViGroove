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
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(libs.kotlin.coroutines)
            api(libs.ktor.serialization.json)
        }
        // Solo en escritorio: `AppDirs` decide dónde vive cada carpeta de la app. Antes este módulo
        // resolvía XDG por su cuenta, que es justo la duplicación que AppDirs vino a eliminar.
        val desktopMain by getting {
            dependencies {
                implementation(projects.core.data)
            }
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.compose.preferences"
        compileSdk = 37
        compileSdkMinor = 1
        defaultConfig { minSdk = 21 }
    }
}
