package com.seyone22.atproto_auth2

import com.seyone22.atproto_auth2.network.DIDFetcher.fetchDIDDocument
import com.seyone22.atproto_auth2.network.DIDFetcher.fetchDIDFromHandle
import com.seyone22.atproto_auth2.network.MetadataFetcher.fetchOAuthServerMetadata
import com.seyone22.atproto_auth2.network.MetadataFetcher.fetchPDSMetadata
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AtProtoAuthTest {

    private lateinit var client: HttpClient

    @BeforeTest
    fun setup() {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    when (request.url.parameters["handle"]) {
                        "madrilenyer.bsky.social" -> {
                            respond(
                                """{"did": "did:plc:123456"}""",
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json")
                            )
                        }

                        else -> {
                            respondError(HttpStatusCode.NotFound) // Simulating an error case
                        }
                    }
                }
            }
        }
    }

    @Test
    fun `test resolveHandle returns correct DID`() = runBlocking {
        val result = fetchDIDFromHandle("madrilenyer.bsky.social", "https://bsky.social", client)
        assertEquals("did:plc:123456", result)
    }

    @Test
    fun `test resolveHandle returns null on error`() = runBlocking {
        val result = fetchDIDFromHandle("", "https://bsky.social", client)
        assertNull(result)
    }

    @Test
    fun `test fetchDIDDocument returns correct document`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    when (request.url.toString()) {
                        "https://plc.directory/did:plc:tjc27aje4uwxtw5ab6wwm4km" -> {
                            respond(
                                """
                            {
                                "id": "did:plc:tjc27aje4uwxtw5ab6wwm4km",
                                "alsoKnownAs": ["at://madrilenyer.bsky.social"],
                                "service": [
                                    {
                                        "id": "#atproto_pds",
                                        "type": "AtprotoPersonalDataServer",
                                        "serviceEndpoint": "https://velvetfoot.us-east.host.bsky.network"
                                    }
                                ]
                            }
                            """,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json")
                            )
                        }
                        else -> {
                            respondError(HttpStatusCode.NotFound)
                        }
                    }
                }
            }
        }

        val result = fetchDIDDocument("did:plc:tjc27aje4uwxtw5ab6wwm4km", client)
        assertEquals("https://velvetfoot.us-east.host.bsky.network", result?.service?.firstOrNull()?.serviceEndpoint)
    }

    @Test
    fun `test fetchDIDDocument returns empty service array when missing`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    respond(
                        """
                        {
                            "id": "did:plc:tjc27aje4uwxtw5ab6wwm4km",
                            "alsoKnownAs": ["at://madrilenyer.bsky.social"],
                            "service": []
                        }
                        """,
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            }
        }

        val result = fetchDIDDocument("did:plc:tjc27aje4uwxtw5ab6wwm4km", client)
        assertEquals(0, result?.service?.size ?: 0)
    }

    @Test
    fun `test fetchDIDDocument returns null on error`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    respondError(HttpStatusCode.BadRequest) // Simulating an error case
                }
            }
        }

        val result = fetchDIDDocument("did:plc:tjc27aje4uwxtw5ab6wwm4km", client)
        assertNull(result)
    }

    @Test
    fun `test fetchAuthorizationServer returns correct server`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    when (request.url.toString()) {
                        "https://velvetfoot.us-east.host.bsky.network/.well-known/oauth-protected-resource" -> {
                            respond(
                                """
                            {
                                "resource": "https://velvetfoot.us-east.host.bsky.network",
                                "authorization_servers": ["https://bsky.social"],
                                "scopes_supported": [],
                                "bearer_methods_supported": ["header"],
                                "resource_documentation": "https://atproto.com"
                            }
                            """,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json")
                            )
                        }
                        else -> {
                            respondError(HttpStatusCode.NotFound)
                        }
                    }
                }
            }
        }

        val result = fetchPDSMetadata("https://velvetfoot.us-east.host.bsky.network", client)
        assertEquals("https://bsky.social", result?.authorizationServers?.firstOrNull())
    }

    @Test
    fun `test fetchAuthorizationServer returns null on missing field`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    respond(
                        """{ "resource": "https://velvetfoot.us-east.host.bsky.network" }""", // Missing auth_servers
                        HttpStatusCode.OK,
                        headersOf(HttpHeaders.ContentType, "application/json")
                    )
                }
            }
        }

        val result = fetchPDSMetadata("https://velvetfoot.us-east.host.bsky.network", client)
        assertEquals(0, result?.authorizationServers?.size ?: 0)
    }

    @Test
    fun `test fetchAuthorizationServer returns null on error`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    respondError(HttpStatusCode.InternalServerError) // Simulating an error
                }
            }
        }

        val result = fetchPDSMetadata("https://velvetfoot.us-east.host.bsky.network", client)
        assertNull(result)
    }

    @Test
    fun `test fetchOAuthServerMetadata returns correct metadata`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    when (request.url.toString()) {
                        "https://bsky.social/.well-known/oauth-authorization-server" -> {
                            respond(
                                """
                            {
                                "issuer": "https://bsky.social",
                                "code_challenge_methods_supported": ["S256"],
                                "authorization_endpoint": "https://bsky.social/oauth/authorize",
                                "token_endpoint": "https://bsky.social/oauth/token",
                                "pushed_authorization_request_endpoint": "https://bsky.social/oauth/par"
                            }
                            """,
                                HttpStatusCode.OK,
                                headersOf(HttpHeaders.ContentType, "application/json")
                            )
                        }
                        else -> {
                            respondError(HttpStatusCode.NotFound)
                        }
                    }
                }
            }
        }

        val result = fetchOAuthServerMetadata("https://bsky.social", client)
        assertEquals("https://bsky.social/oauth/authorize", result?.authorizationEndpoint)
        assertEquals("https://bsky.social/oauth/token", result?.tokenEndpoint)
        assertEquals("https://bsky.social/oauth/par", result?.pushedAuthorizationRequestEndpoint)
    }

    @Test
    fun `test fetchOAuthServerMetadata returns null on error`() = runBlocking {
        client = HttpClient(MockEngine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            engine {
                addHandler { request ->
                    respondError(HttpStatusCode.InternalServerError) // Simulating a failure
                }
            }
        }

        val result = fetchOAuthServerMetadata("https://bsky.social", client)
        assertNull(result)
    }


}
