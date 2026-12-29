package dev.caraalink.carphone

import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What two linked phones remember about each other. Never write this to a log. */
data class LinkedPhone(
    /** The Wi-Fi Direct network that the car phone opens on every drive. */
    val network: String,
    val password: String,
    /** Base64. Both sides prove that they know it before anything else is said. */
    val key: String,
    /** The other phone's name. */
    val name: String,
) {
    fun toJson(): String = JSONObject().put("network", network).put("password", password).put("key", key).put("name", name).toString()

    override fun toString() = "LinkedPhone($name)"

    companion object {
        fun fromJson(text: String?): LinkedPhone? = runCatching {
            JSONObject(text!!).run { LinkedPhone(getString("network"), getString("password"), getString("key"), getString("name")) }
        }.getOrNull()

        fun create(name: String): LinkedPhone =
            LinkedPhone("DIRECT-MS-${LinkKeys.randomText(8)}", LinkKeys.randomText(24), LinkKeys.encode(LinkKeys.randomBytes(32)), name)
    }
}

/** The small amount of cryptography behind the link. Only standard Java parts, so it can be tested on a computer. */
object LinkKeys {
    private const val LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"
    private val random = SecureRandom()

    fun randomBytes(count: Int) = ByteArray(count).also(random::nextBytes)
    fun randomText(count: Int) = String(CharArray(count) { LETTERS[random.nextInt(LETTERS.length)] })
    fun randomCode(): String = String.format(java.util.Locale.ROOT, "%04d", random.nextInt(10_000))

    fun encode(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun decode(text: String): ByteArray = Base64.getDecoder().decode(text)

    fun newPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1"), random) }.generateKeyPair()

    /** Both phones get the same 32 bytes, and somebody who only listens doesn't. */
    fun shared(mine: KeyPair, theirs: ByteArray, carPublic: ByteArray, ownPublic: ByteArray): ByteArray {
        val public = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(theirs))
        val secret = KeyAgreement.getInstance("ECDH").apply { init(mine.private); doPhase(public, true) }.generateSecret()
        return MessageDigest.getInstance("SHA-256").run { update(secret); update(carPublic); update(ownPublic); digest() }
    }

    fun proof(key: ByteArray, vararg words: String): String =
        encode(Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.doFinal(words.joinToString("|").toByteArray()))

    fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())

    fun seal(key: ByteArray, text: String): String {
        val iv = randomBytes(12)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv)) }
        return encode(iv + cipher.doFinal(text.toByteArray()))
    }

    fun open(key: ByteArray, sealed: String): String {
        val bytes = decode(sealed)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, bytes, 0, 12)) }
        return String(cipher.doFinal(bytes, 12, bytes.size - 12))
    }
}
