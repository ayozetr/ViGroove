import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    alias(libs.plugins.android.application)
    // AGP 9 con `android.builtInKotlin=false` (ver gradle.properties) ya NO trae Kotlin integrado,
    // así que el plugin base de Kotlin para Android hay que aplicarlo explícitamente. Sin esto,
    // `:app` se queda sin la extensión `kotlin { }` (jvmToolchain, compilerOptions).
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.parcelize)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.chaquo)
}

/** El que va dentro del APK. La app se baja otro más nuevo cuando lo hay (ver `YtDlp`). */
val ytDlpVersion = "2026.12.12"

android {
    val appId = "${project.group}.android"

    namespace = appId
    compileSdk = 37
    compileSdkMinor = 1

    /**
     * ABIs que entran en el APK.
     *
     * Por defecto van las dos: `arm64-v8a` (cualquier móvil actual) y `x86_64` (emuladores). Cada una mete
     * ~12 MB de librerías nativas —Python de Chaquopy, QuickJS, SQLite—, así que **un APK con las dos pesa
     * unos 24 MB solo en `lib/`**, y la mitad no sirve en el teléfono.
     *
     * Para una build de andar por casa, se acota con:
     *
     *     ./gradlew :app:assembleDebug -Pvigroove.enableAndroid=true -Pvigroove.abi=arm64-v8a
     *
     * Se deja el valor por defecto con las dos porque una release sí tiene que servir para ambas.
     */
    val abis = providers.gradleProperty("vigroove.abi").orNull
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        ?: listOf("arm64-v8a", "x86_64")
    val cmakeVersion = "4.1.2"
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = appId

        minSdk = 24
        targetSdk = 37

        versionCode = project.version.toString()
            .split('.')
            .map(String::toInt)
            // 1.2.3 -> 10203. Tiene que crecer con cada versión, o Android no la acepta como actualización.
            .let { (major, minor, patch) -> major * 10_000 + minor * 100 + patch }
        versionName = project.version.toString()

        buildConfigField("String", "YT_DLP_VERSION", "\"$ytDlpVersion\"")

        multiDexEnabled = true

        ndk {
            //noinspection ChromeOsAbiSupport
            abiFilters += abis
        }

        @Suppress("UnstableApiUsage")
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_static")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            isUniversalApk = false
        }
    }

    signingConfigs {
        create("ci") {
            storeFile = System.getenv("ANDROID_NIGHTLY_KEYSTORE")?.let { file(it) }
            storePassword = System.getenv("ANDROID_NIGHTLY_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_NIGHTLY_KEYSTORE_ALIAS")
            keyPassword = System.getenv("ANDROID_NIGHTLY_KEYSTORE_PASSWORD")
        }

        // La clave con la que se publica. Android solo actualiza una app si la nueva va firmada con la misma.
        System.getenv("ANDROID_KEYSTORE")?.let { keystore ->
            create("release") {
                storeFile = file(keystore)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEYSTORE_ALIAS")
                keyPassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
            manifestPlaceholders["appName"] = "ViGroove Debug"
        }

        release {
            versionNameSuffix = "-RELEASE"
            isMinifyEnabled = true
            isShrinkResources = true
            manifestPlaceholders["appName"] = "ViGroove"
            // Sin la clave (en local, o en el CI de un PR) se firma con la de depuración, para poder probarla.
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }

        create("nightly") {
            initWith(getByName("release"))
            matchingFallbacks += "release"

            applicationIdSuffix = ".nightly"
            versionNameSuffix = "-NIGHTLY"
            manifestPlaceholders["appName"] = "ViGroove Nightly"
            signingConfig = signingConfigs.findByName("ci")
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
    }

    packaging {
        resources.excludes.add("META-INF/**/*")
        jniLibs.useLegacyPackaging = true
    }

    // Las clases de Android son huecas en los tests de JVM: sin esto, rozar una (un `Log.d`) los tumba.
    testOptions.unitTests.isReturnDefaultValues = true

    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }

    externalNativeBuild {
        cmake {
            version = cmakeVersion
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }
}

afterEvaluate {
    val jniLibs = file("${layout.projectDirectory}/src/main/jniLibs").also { it.mkdirs() }
    android.buildTypes.forEach { type ->
        val typeCapitalized = type.name.let {
            it.first().uppercase() + it.substring(1)
        }

        // Entre compilar lo nativo y recoger las `jniLibs`. Colgado de `assemble` se copiaba DESPUÉS de
        // empaquetar: en un checkout limpio el APK salía sin `libqjs.so`, y solo iba en máquinas con restos
        // de un build anterior.
        val copyQjs = tasks.register("copyQjs$typeCapitalized") {
            dependsOn("externalNativeBuild$typeCapitalized")

            doLast {
                val cxxDir =
                    file("${layout.buildDirectory.get()}/intermediates/cxx/${if (typeCapitalized == "Debug") "Debug" else "RelWithDebInfo"}")

                cxxDir.walkTopDown().forEach cxx@{ f ->
                    if (f.name != "qjs") return@cxx

                    f.copyTo(
                        target = jniLibs
                            .resolve(f.parentFile.name)
                            .also { it.mkdirs() }
                            .resolve("libqjs.so"), // disguise because fuck you
                        overwrite = true
                    )
                }
            }
        }

        tasks.named("merge${typeCapitalized}JniLibFolders").configure { dependsOn(copyQjs) }
    }
}

kotlin {
    jvmToolchain(libs.versions.jvm.get().toInt())

    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_5)

        freeCompilerArgs.addAll(
            "-Xconsistent-data-class-copy-visibility"
        )
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

composeCompiler {
    if (project.findProperty("enableComposeCompilerReports") == "true") {
        val dest = layout.buildDirectory.dir("compose_metrics")
        metricsDestination = dest
        reportsDestination = dest
    }
}

chaquopy {
    defaultConfig {
        version = "3.14"
        pip {
            // Exactas, para que el mismo commit dé siempre el mismo APK. Las dos primeras van a la par: cada
            // yt-dlp pide una versión concreta de yt-dlp-ejs.
            install("yt-dlp==$ytDlpVersion")
            install("yt-dlp-ejs==0.9.0")
        }
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugaring)

    implementation(projects.compose.persist)
    implementation(projects.compose.preferences)
    implementation(projects.compose.routing)
    implementation(projects.compose.reordering)

    implementation(fileTree(projectDir.resolve("vendor")))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.activity)
    implementation(libs.compose.foundation)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.util)
    implementation(libs.compose.shimmer)
    implementation(libs.compose.lottie)
    implementation(libs.compose.material3)

    implementation(libs.coil.compose)
    implementation(libs.coil.ktor)

    implementation(libs.palette)
    implementation(libs.monet)
    runtimeOnly(projects.core.materialCompat)

    implementation(libs.exoplayer)
    implementation(libs.exoplayer.workmanager)
    // HLS: muchas emisoras de radio se sirven como `.m3u8`, y el módulo base de ExoPlayer NO lo soporta —
    // sin esto fallan con un "error de reproducción desconocido" que no dice de qué va. El directorio da
    // varias así (Rock FM, sin ir más lejos, ofrece tres variantes HLS).
    implementation(libs.exoplayer.hls)
    implementation(libs.media3.session)
    implementation(libs.media)

    implementation(libs.workmanager)
    implementation(libs.workmanager.ktx)

    // Detectar cuándo se reproduce por Android Auto (CarConnection), para el desglose por dispositivo del
    // Grooveback (tiempo en el coche).
    implementation("androidx.car.app:app:1.8.0")

    implementation(libs.credentials)
    implementation(libs.credentials.play)

    implementation(libs.kotlin.coroutines)
    implementation(libs.kotlin.immutable)
    implementation(libs.kotlin.datetime)

    implementation(libs.room)
    ksp(libs.room.compiler)

    implementation(libs.log4j)
    implementation(libs.slf4j)
    implementation(libs.logback)

    implementation(projects.providers.deezer)

    implementation(projects.providers.radiobrowser)
    implementation(projects.providers.github)
    implementation(projects.providers.innertube)
    implementation(projects.providers.kugou)
    implementation(projects.providers.lrclib)
    implementation(projects.providers.piped)
    implementation(projects.providers.sponsorblock)
    implementation(projects.providers.translate)
    implementation(projects.core.data)
    implementation(projects.core.musicimport)
    implementation(projects.core.ui)

    testImplementation(libs.kotlin.test.junit)
}
