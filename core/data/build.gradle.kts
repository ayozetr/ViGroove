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
    }
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.core.data"
        compileSdk = 37

        defaultConfig {
            minSdk = 21
        }
    }
}
