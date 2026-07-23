plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.lint)
}

dependencies {
    implementation(projects.providers.common)
    // Empareja cada tema importado con su equivalente en YouTube Music.
    implementation(projects.providers.innertube)

    implementation(libs.kotlin.coroutines)
    // Parseo JSON en árbol (parseToJsonElement) del HTML/JSON scrapeado de las plataformas.
    implementation(libs.kotlin.serialization.json)

    // HTTP con Ktor (multiplataforma) en vez de java.net.http, que no existe en Android.
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())
}
