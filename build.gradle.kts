import dev.detekt.gradle.Detekt

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.androidx.room) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.parcelize) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.lint) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.chaquo) apply false
    alias(libs.plugins.detekt)
}

tasks.register<Delete>("clean") {
    description = "Clean all build files"

    delete(rootProject.layout.buildDirectory.asFile)
}

val topLevelLibs = libs

// Todos los tests de una vez, sin compilar las variantes de release de Android (que es lo que haría un
// `./gradlew test` a secas): `./gradlew -Pvigroove.enableAndroid=true unitTests`.
val unitTests = tasks.register("unitTests") {
    group = "verification"
    description = "Runs the unit tests of every module"
}

allprojects {
    group = "app.vigroove"
    // Versión del proyecto (la usa `:app` como `versionName` de Android). Alineada con la del
    // escritorio (composeApp `packageVersion` = 1.0.0). Era 1.2.2, heredada de ViTune.
    version = "1.0.0"

    apply(plugin = "dev.detekt")

    plugins.withId("org.jetbrains.kotlin.jvm") {
        dependencies.add("testImplementation", topLevelLibs.kotlin.test.junit)
        unitTests.configure { dependsOn(tasks.named("test")) }
    }
    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        unitTests.configure { dependsOn(tasks.matching { it.name == "desktopTest" }) }
    }
    plugins.withId("com.android.application") {
        unitTests.configure { dependsOn(tasks.matching { it.name == "testDebugUnitTest" }) }
    }

    detekt {
        buildUponDefaultConfig = true
        allRules = false
        config.setFrom("$rootDir/detekt.yml")
    }

    tasks.withType<Detekt>().configureEach {
        jvmTarget = "25"
        reports {
            html.required = true
        }
        // Nunca lintar código GENERADO. Al ampliar la cobertura a los source sets de KMP entraron los
        // `*_Impl.kt` que KSP escribe para Room en `build/generated`: avisos sobre código que nadie edita y
        // que se rehace en cada build (`DatabaseAccessor_Impl` tiene 116 funciones y 5.000 líneas).
        // Va como predicado sobre la ruta y no como patrón `**/build/**`: los source sets de KMP añaden esos
        // directorios explícitamente y el patrón no llegaba a filtrarlos.
        exclude { it.file.invariantSeparatorsPath.contains("/build/") }
        // Nota: cada tarea coge sola su `detekt-baseline-<tarea>.xml` si existe. Esas baselines son las que
        // permiten ENCENDER el linter donde nunca había corrido sin reformatear de una sentada miles de
        // líneas heredadas de ViTune: lo viejo queda congelado y lo NUEVO sí falla, que es de lo que se
        // trata. Al tocar un fichero viejo conviene ir limpiando su parte y regenerar con `detektBaseline*`.
    }

    /**
     * `./gradlew detekt` NO analizaba ni el escritorio ni Android.
     *
     * En un módulo KMP la tarea agregada `detekt` solo cubre el source set `main`, y `composeApp` no tiene:
     * son `desktopMain` y compañía. Y `:app` solo existe con `-Pvigroove.enableAndroid=true`. O sea que el
     * linter cubría `core:*`, `compose:*` y `providers:*` — casi nada del código propio del port, que es
     * justo donde más falta hace. Aquí se le cuelgan a `detekt` las tareas por source set/variante, así que
     * un `./gradlew detekt` pasa de verdad por todo lo que hay configurado.
     */
    plugins.withId("dev.detekt") {
        tasks.matching { it.name == "detekt" }.configureEach {
            dependsOn(
                tasks.withType<Detekt>().matching {
                    it.name == "detektDesktopMainSourceSet" ||
                        it.name == "detektCommonMainSourceSet" ||
                        it.name == "detektDebug"
                }
            )
        }
    }

    dependencies {
        detektPlugins(topLevelLibs.detekt.compose)
        detektPlugins(topLevelLibs.detekt.formatting)
    }
}

tasks.named<UpdateDaemonJvm>("updateDaemonJvm") {
    languageVersion = JavaLanguageVersion.of(25)
}
