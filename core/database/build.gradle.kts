plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.ksp)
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
            "-Xconsistent-data-class-copy-visibility",
            "-Xexpect-actual-classes"
        )
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.room.runtime)
            implementation(libs.sqlite.bundled)
            api(libs.kotlin.coroutines)
            api(libs.ktor.http)
            api(projects.core.data)
        }

        val desktopTest by getting {
            dependencies { implementation(libs.kotlin.test.junit) }
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    add("kspDesktop", libs.room.compiler)
    if (enableAndroid) add("kspAndroid", libs.room.compiler)
}

if (enableAndroid) {
    configure<com.android.build.gradle.LibraryExtension> {
        namespace = "app.vigroove.core.database"
        compileSdk = 37
        compileSdkMinor = 1
        defaultConfig { minSdk = 21 }
    }
}
