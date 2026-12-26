plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val enableAndroid = providers.gradleProperty("vigroove.enableAndroid").orNull.toBoolean()
if (enableAndroid) pluginManager.apply("com.android.library")

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())

    jvm("desktop")
    if (enableAndroid) androidTarget()

    compilerOptions {
        freeCompilerArgs.addAll(
            "-Xnon-local-break-continue",
            "-Xconsistent-data-class-copy-visibility"
        )
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlin.datetime)
        }

        val desktopTest by getting {
            dependencies { implementation(libs.kotlin.test.junit) }
        }
        // El código Android (CallValidator, etc.) usa anotaciones de recursos como `@XmlRes`
        // (androidx.annotation), que en el ViTune original venían transitivas. `core-ktx` las
        // arrastra. Gateado: `androidMain` solo existe cuando el target Android está activo.
        if (enableAndroid) {
            val androidMain by getting {
                dependencies {
                    implementation(libs.core.ktx)
                }
            }
        }
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.core.data"
        compileSdk = 37
        compileSdkMinor = 1

        defaultConfig {
            minSdk = 21
        }
    }
}
