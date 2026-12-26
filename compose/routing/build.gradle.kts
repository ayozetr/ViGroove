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

    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            implementation(libs.kotlin.coroutines)
        }
        if (enableAndroid) {
            val androidMain by getting {
                dependencies {
                    implementation(libs.compose.activity)
                }
            }
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.compose.routing"
        compileSdk = 37
        compileSdkMinor = 1
        defaultConfig { minSdk = 21 }
    }
}
