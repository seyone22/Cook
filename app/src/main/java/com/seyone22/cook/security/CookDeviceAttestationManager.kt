package com.seyone22.cook.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.seyone22.cook.provider.KtorClientProvider
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.ECGenParameterSpec

@Serializable
private data class ChallengeResponse(
    val challenge: String,
    val expiresAt: Long = 0L
)

@Serializable
private data class AttestRequest(
    val challenge: String,
    val certificateChain: List<String>
)

@Serializable
private data class AttestResponse(
    val deviceGrant: String,
    val expiresAt: Long
)

data class SignedRequestHeaders(
    val deviceGrant: String,
    val timestamp: String,
    val nonce: String,
    val signatureBase64: String
)

/**
 * Manages hardware-backed Android Keystore EC P-256 key attestation and per-request
 * ECDSA signing for Cook AI backend calls. Even if static API keys are extracted
 * from the APK, requests without a hardware-attested key bound to this app's
 * package name and signing certificate are rejected by the server.
 */
object CookDeviceAttestationManager {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "cook_chat_hw_ec_key_v1"
    private const val PREFS_NAME = "cook_device_attest_prefs"
    private const val KEY_GRANT = "device_grant"
    private const val KEY_EXPIRES_AT = "device_grant_expires_at"

    private const val CHALLENGE_URL = "https://food.seyone.dev/api/cook-chat/challenge"
    private const val ATTEST_URL = "https://food.seyone.dev/api/cook-chat/attest"

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    fun clearGrant(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_GRANT)
            .remove(KEY_EXPIRES_AT)
            .apply()
    }

    suspend fun signRequest(
        context: Context,
        effectiveAppKey: String,
        rawBody: String
    ): SignedRequestHeaders {
        val appContext = context.applicationContext
        val grant = ensureDeviceGrant(appContext, effectiveAppKey)

        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val privateKey = keyStore.getKey(KEY_ALIAS, null) as? PrivateKey
            ?: throw IllegalStateException("Hardware signing key missing after attestation")

        val ts = System.currentTimeMillis().toString()
        val nonceBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
        val nonce = nonceBytes.joinToString("") { "%02x".format(it) }
        val bodyHash = sha256(rawBody.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

        val messageToSign = "$ts.$nonce.$bodyHash".toByteArray(Charsets.UTF_8)
        val sigBytes = Signature.getInstance("SHA256withECDSA").run {
            initSign(privateKey)
            update(messageToSign)
            sign()
        }

        return SignedRequestHeaders(
            deviceGrant = grant,
            timestamp = ts,
            nonce = nonce,
            signatureBase64 = Base64.encodeToString(sigBytes, Base64.NO_WRAP)
        )
    }

    private suspend fun ensureDeviceGrant(
        context: Context,
        effectiveAppKey: String
    ): String = mutex.withLock {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val cachedGrant = prefs.getString(KEY_GRANT, null)
        val expiresAt = prefs.getLong(KEY_EXPIRES_AT, 0L)
        val now = System.currentTimeMillis()

        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val hasKey = keyStore.containsAlias(KEY_ALIAS)

        // Reuse grant if still valid for at least 1 hour and hardware key exists
        if (!cachedGrant.isNullOrBlank() && hasKey && expiresAt - now > 3_600_000L) {
            return@withLock cachedGrant
        }

        // 1. Fetch fresh server-signed challenge
        val challengeRespText = KtorClientProvider.client.get(CHALLENGE_URL).bodyAsText()
        val challenge = json.decodeFromString<ChallengeResponse>(challengeRespText).challenge

        // 2. Generate non-exportable EC P-256 keypair in AndroidKeyStore with challenge
        val kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .setDigests(KeyProperties.DIGEST_SHA256)
            .setAttestationChallenge(sha256(challenge.toByteArray(Charsets.UTF_8)))
            .build()
        kpg.initialize(spec)
        kpg.generateKeyPair()

        // 3. Extract X.509 attestation certificate chain
        keyStore.load(null)
        val chain = keyStore.getCertificateChain(KEY_ALIAS)
            ?: throw IllegalStateException("Hardware key attestation certificate chain unavailable")
        val chainB64 = chain.map { cert ->
            Base64.encodeToString(cert.encoded, Base64.NO_WRAP)
        }

        // 4. Exchange attestation chain for a server-signed Device Grant
        val attestResp = KtorClientProvider.client.post(ATTEST_URL) {
            contentType(ContentType.Application.Json)
            if (effectiveAppKey.isNotBlank()) {
                header("x-cook-app-key", effectiveAppKey)
            }
            setBody(json.encodeToString(AttestRequest(challenge, chainB64)))
        }
        val attestText = attestResp.bodyAsText()
        if (attestResp.status.value !in 200..299) {
            throw SecurityException("Device attestation failed (${attestResp.status.value}): $attestText")
        }

        val parsed = json.decodeFromString<AttestResponse>(attestText)
        prefs.edit()
            .putString(KEY_GRANT, parsed.deviceGrant)
            .putLong(KEY_EXPIRES_AT, parsed.expiresAt)
            .apply()

        return@withLock parsed.deviceGrant
    }

    private fun sha256(bytes: ByteArray): ByteArray {
        return MessageDigest.getInstance("SHA-256").digest(bytes)
    }
}
