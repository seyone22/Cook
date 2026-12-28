package com.seyone22.cook.provider

import io.ktor.client.*
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.serialization.json.Json

// Singleton HttpClient
object KtorClientProvider {
    val client: HttpClient by lazy {
        HttpClient(CIO) {
            engine {
                requestTimeout = 90_000L
            }
            install(HttpTimeout) {
                requestTimeoutMillis = 90_000L
                socketTimeoutMillis = 90_000L
                connectTimeoutMillis = 15_000L
            }
            install(ContentNegotiation) {
                json(Json {
                    ignoreUnknownKeys = true // allows extra fields in responses
                    isLenient = true
                })
            }
        }
    }
}
