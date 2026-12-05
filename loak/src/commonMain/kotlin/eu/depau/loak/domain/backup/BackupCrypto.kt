package eu.depau.loak.domain.backup

import dev.whyoleg.cryptography.BinarySize.Companion.bytes
import dev.whyoleg.cryptography.CryptographyProvider
import dev.whyoleg.cryptography.DelicateCryptographyApi
import dev.whyoleg.cryptography.algorithms.AES
import dev.whyoleg.cryptography.algorithms.PBKDF2
import dev.whyoleg.cryptography.algorithms.SHA1
import dev.whyoleg.cryptography.algorithms.SHA256
import dev.whyoleg.cryptography.random.CryptographyRandom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The container's passphrase protection, on the platform's own cryptography: JCA on Android and
 * desktop, CommonCrypto/CryptoKit on iOS, WebCrypto on the web. Nothing here implements a
 * primitive.
 *
 * The key is PBKDF2-HMAC-SHA1 rather than SHA-256 because Android only gained
 * `PBKDF2WithHmacSHA256` in API 26 and this app supports 24: one derivation, usable on every
 * device that can write or read a protected backup.
 */
internal object BackupCrypto {
	private const val KEY_BYTES = 32
	private const val SALT_BYTES = 16
	private val HEX = "0123456789abcdef".encodeToByteArray()

	private val provider get() = CryptographyProvider.Default

	fun randomSalt(): ByteArray = CryptographyRandom.Default.nextBytes(SALT_BYTES)

	/**
	 * The passphrase as key material. The SHA-256 of its UTF-8 bytes, hex-encoded, is what every
	 * provider derives from: the JDK turns its input back into text, CommonCrypto takes a C
	 * string, WebCrypto takes raw bytes, and all three agree only on ASCII. Pre-hashing also caps
	 * what a very long passphrase can cost.
	 */
	@OptIn(DelicateCryptographyApi::class)
	suspend fun deriveKey(password: String, salt: ByteArray, iterations: Int): ByteArray =
		withContext(Dispatchers.Default) {
			val digest = provider.get(SHA256).hasher().hash(password.encodeToByteArray())
			provider.get(PBKDF2)
				.secretDerivation(SHA1, iterations, KEY_BYTES.bytes, salt)
				.deriveSecretToByteArray(hex(digest))
		}

	/** `iv || ciphertext || tag`, with [associatedData] authenticated but not encrypted. */
	suspend fun encrypt(key: ByteArray, associatedData: ByteArray, plaintext: ByteArray): ByteArray =
		withContext(Dispatchers.Default) {
			provider.get(AES.GCM).keyDecoder()
				.decodeFromByteArray(AES.Key.Format.RAW, key)
				.cipher()
				.encrypt(plaintext, associatedData)
		}

	/**
	 * The plaintext, or null when the tag does not verify — a wrong passphrase and an altered
	 * file look the same here, and the caller says so.
	 */
	suspend fun decrypt(key: ByteArray, associatedData: ByteArray, body: ByteArray): ByteArray? =
		withContext(Dispatchers.Default) {
			try {
				provider.get(AES.GCM).keyDecoder()
					.decodeFromByteArray(AES.Key.Format.RAW, key)
					.cipher()
					.decrypt(body, associatedData)
			} catch (e: CancellationException) {
				throw e
			} catch (_: Throwable) {
				null
			}
		}

	private fun hex(bytes: ByteArray): ByteArray {
		val out = ByteArray(bytes.size * 2)
		for (i in bytes.indices) {
			val value = bytes[i].toInt() and 0xFF
			out[i * 2] = HEX[value shr 4]
			out[i * 2 + 1] = HEX[value and 0xF]
		}
		return out
	}
}
