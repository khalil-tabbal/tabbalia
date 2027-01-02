package io.github.khaliltabbal.tabbalia

import com.google.crypto.tink.Aead
import com.google.crypto.tink.Configuration
import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.InsecureSecretKeyAccess
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.aead.AesGcmKey
import com.google.crypto.tink.aead.AesGcmParameters
import com.google.crypto.tink.aead.PredefinedAeadParameters
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HybridConfig
import com.google.crypto.tink.util.SecretBytes
import java.util.Base64

/*
 * Encryption of what the phones of a family tell each other: see docs/family-tracking.md.
 * Everything comes from Tink. Each message names its purpose, its family and its author: the
 * server cannot pass one off as another.
 */

private val ALGORITHMS: Configuration by lazy {
    AeadConfig.register()
    HybridConfig.register()
    RegistryConfiguration.get()
}

/** Key shared by the family. It keeps its last versions, to read phones that are behind. */
class FamilyKey private constructor(private val keyset: KeysetHandle) {
    private val aead = keyset.getPrimitive(ALGORITHMS, Aead::class.java)

    fun seal(text: String, purpose: String): String = aead.encrypt(text.toByteArray(), purpose.toByteArray()).encoded()

    /** Fails when the message was changed, or written for another purpose. */
    fun open(sealed: String, purpose: String): String = String(aead.decrypt(sealed.decoded(), purpose.toByteArray()))

    /** From now on, messages use a new key. */
    fun renewed(): FamilyKey {
        val fresh = KeysetHandle.generateEntryFromParameters(PredefinedAeadParameters.AES256_GCM).withRandomId().makePrimary()
        val keys = KeysetHandle.newBuilder(keyset).addEntry(fresh)
        // Without a limit, the keys would end up too long for the server.
        while (keys.size() > KEPT) keys.deleteAt(0)
        return FamilyKey(keys.build())
    }

    fun export(): String = keyset.exportSecret()

    companion object {
        private const val KEPT = 3

        fun create() = FamilyKey(KeysetHandle.generateNew(PredefinedAeadParameters.AES256_GCM, ALGORITHMS))

        fun import(text: String) = FamilyKey(importSecret(text))
    }
}

/** Key pair of one phone: the others use its public half to send it a new family key. */
class PhoneKey private constructor(private val keyset: KeysetHandle) {
    val public: String
        get() = TinkProtoKeysetFormat.serializeKeysetWithoutSecret(keyset.publicKeysetHandle, ALGORITHMS).encoded()

    fun open(sealed: String, purpose: String): String =
        String(keyset.getPrimitive(ALGORITHMS, HybridDecrypt::class.java).decrypt(sealed.decoded(), purpose.toByteArray()))

    fun export(): String = keyset.exportSecret()

    companion object {
        private val PARAMETERS = HpkeParameters.builder()
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .setVariant(HpkeParameters.Variant.TINK)
            .build()

        fun create() = PhoneKey(KeysetHandle.generateNew(PARAMETERS, ALGORITHMS))

        fun import(text: String) = PhoneKey(importSecret(text))

        fun sealFor(public: String, text: String, purpose: String): String =
            TinkProtoKeysetFormat.parseKeysetWithoutSecret(public.decoded(), ALGORITHMS)
                .getPrimitive(ALGORITHMS, HybridEncrypt::class.java)
                .encrypt(text.toByteArray(), purpose.toByteArray())
                .encoded()
    }
}

/** Key of a single invitation. It travels in the QR code or the link, never through the server. */
class InviteKey(val text: String) {
    private val aead: Aead

    init {
        val parameters = AesGcmParameters.builder()
            .setKeySizeBytes(32).setIvSizeBytes(12).setTagSizeBytes(16)
            .setVariant(AesGcmParameters.Variant.NO_PREFIX)
            .build()
        val key = AesGcmKey.builder()
            .setParameters(parameters)
            .setKeyBytes(SecretBytes.copyFrom(text.decoded(), InsecureSecretKeyAccess.get()))
            .build()
        aead = KeysetHandle.newBuilder()
            .addEntry(KeysetHandle.importKey(key).withRandomId().makePrimary())
            .build()
            .getPrimitive(ALGORITHMS, Aead::class.java)
    }

    fun seal(text: String): String = aead.encrypt(text.toByteArray(), PURPOSE).encoded()

    fun open(sealed: String): String = String(aead.decrypt(sealed.decoded(), PURPOSE))

    companion object {
        private val PURPOSE = "invite".toByteArray()

        fun create() = InviteKey(SecretBytes.randomBytes(32).toByteArray(InsecureSecretKeyAccess.get()).encoded())
    }
}

// Kept in the app's private storage, like the doses these keys protect: see SECURITY.md.
private fun KeysetHandle.exportSecret() = TinkProtoKeysetFormat.serializeKeyset(this, InsecureSecretKeyAccess.get(), ALGORITHMS).encoded()

private fun importSecret(text: String) = TinkProtoKeysetFormat.parseKeyset(text.decoded(), InsecureSecretKeyAccess.get(), ALGORITHMS)

private fun ByteArray.encoded(): String = Base64.getUrlEncoder().withoutPadding().encodeToString(this)

private fun String.decoded(): ByteArray = Base64.getUrlDecoder().decode(this)
