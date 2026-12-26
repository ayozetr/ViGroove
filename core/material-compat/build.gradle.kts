plugins {
    alias(libs.plugins.android.library)
    // AGP 9 con `android.builtInKotlin=false`: el Kotlin base ya no viene con AGP, hay que
    // aplicarlo. Sin esto, el bloque `kotlin { }` de abajo no resuelve. (Módulo Android puro,
    // no KMP, por eso `kotlin.android` y no `kotlin.multiplatform`.)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.google.android.material"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        minSdk = 21
    }
}

dependencies {
    implementation(projects.core.ui)
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}
