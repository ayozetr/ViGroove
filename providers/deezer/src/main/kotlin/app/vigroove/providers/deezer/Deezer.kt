package app.vigroove.providers.deezer

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.accept
import io.ktor.http.ContentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * API **keyless** de Deezer (`api.deezer.com`). Se usa solo para conseguir la carátula del álbum en alta
 * resolución (`cover_xl`, 1000×1000), que suele verse mucho mejor que la miniatura de YouTube. No requiere
 * clave ni cuenta.
 */
object Deezer {
    internal val httpClient by lazy {
        HttpClient(CIO) {
            install(ContentNegotiation) {
                json(
                    Json {
                        ignoreUnknownKeys = true
                    }
                )
            }

            // Timeouts explícitos: una respuesta lenta de Deezer no debe dejar colgada la resolución de la
            // portada (que corre en la carga de la notificación/player) indefinidamente.
            install(HttpTimeout) {
                connectTimeoutMillis = 5_000
                requestTimeoutMillis = 15_000
                socketTimeoutMillis = 10_000
            }

            defaultRequest {
                url("https://api.deezer.com")
                accept(ContentType.Application.Json)
            }

            expectSuccess = true
        }
    }
}
