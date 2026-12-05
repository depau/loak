package eu.depau.loak.domain.backup

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlin.io.encoding.Base64

/** Why a backup cannot be read. The reason never carries anything from the file. */
internal enum class BackupReadReason {
	/** The bytes are not a Lo'ak backup. */
	NotABackup,

	/** A newer container, a flag this version doesn't know, or derivation parameters out of range. */
	Unsupported,

	/** The file ends inside its own header or body. */
	Truncated,

	/** The file, or the payload it declares, is larger than this app will hold. */
	TooLarge,

	/** The file is protected and no passphrase was given. */
	PasswordRequired,

	/** The passphrase is wrong, or the ciphertext was altered: the two cannot be told apart. */
	UnlockFailed,

	/** The container or its JSON is damaged. */
	Corrupted,

	/** The payload parses but is not a usable snapshot. */
	Invalid,
}

internal class BackupReadException(val reason: BackupReadReason) :
	Exception("backup read failed: $reason")

/** Why a backup cannot be written. */
internal enum class BackupWriteReason {
	/** The snapshot is larger than a container may carry. */
	TooLarge,

	/** The snapshot would not survive its own validation. */
	Invalid,
}

internal class BackupWriteException(val reason: BackupWriteReason) :
	Exception("backup write failed: $reason")

/**
 * The backup container: a versioned, bounded envelope around a snapshot's JSON, optionally
 * compressed and optionally sealed under a passphrase.
 *
 * ```
 * "LOAKBK" | version | flags | [iterations | salt] | body
 * ```
 *
 * `flags` bit 0 marks a passphrase-protected file, bit 1 a compressed one. A protected file
 * carries its PBKDF2 round count and salt before the body, and its whole header is authenticated
 * along with the payload, so no field of it can be swapped. The body is the payload itself, or
 * `iv || ciphertext || tag` over it. Either way the payload starts with the uncompressed JSON's
 * length, which is what bounds decoding.
 *
 * The same container, unprotected, is what a QR code carries: a [QR_LINK] link, so a phone
 * camera can hand it to Lo'ak too; see [toQr].
 */
internal object BackupFormat {
	/** The largest file this app reads or writes, in bytes; the platform pickers bound to it. */
	const val maxFileBytes = 16 * 1024 * 1024

	/** The largest JSON a container may declare, so a small file cannot inflate into a huge one. */
	const val maxPayloadBytes = 48 * 1024 * 1024

	/** What a QR code carries: Lo'ak's restore link, the container in its fragment. */
	const val QR_LINK = "loak://restore#"

	/**
	 * The longest text [toQr] returns: what the largest QR code (version 40) holds in byte mode
	 * at low error correction. Past it the caller falls back to a file.
	 */
	const val maxQrChars = 2953
	private const val maxQrBytes = (maxQrChars - QR_LINK.length) * 3 / 4
	private val qrBase64 = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

	/** PBKDF2 rounds for files written now. A reader takes the count from the file, within bounds. */
	const val defaultIterations = 1_300_000
	const val minIterations = 100_000
	const val maxIterations = 4_000_000

	private const val VERSION = 1
	private const val FLAG_PROTECTED = 1
	private const val FLAG_COMPRESSED = 2
	private const val KNOWN_FLAGS = FLAG_PROTECTED or FLAG_COMPRESSED
	private const val SALT_BYTES = 16
	private const val LENGTH_BYTES = 4
	private val MAGIC = "LOAKBK".encodeToByteArray()

	private val json = Json { ignoreUnknownKeys = true }

	suspend fun encode(snapshot: BackupSnapshot, password: String = ""): ByteArray =
		encode(snapshot, password, maxFileBytes)

	private suspend fun encode(snapshot: BackupSnapshot, password: String, byteLimit: Int): ByteArray {
		try {
			snapshot.validate()
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			throw BackupWriteException(BackupWriteReason.Invalid)
		}
		val payload = json.encodeToString(BackupSnapshot.serializer(), snapshot).encodeToByteArray()
		if (payload.size > maxPayloadBytes) throw BackupWriteException(BackupWriteReason.TooLarge)
		if (payload.size.toLong() > BackupCompression.maxExpandedSize(byteLimit)) {
			throw BackupWriteException(BackupWriteReason.TooLarge)
		}
		val packed = BackupCompression.compress(payload)
		val compressed = packed.size < payload.size
		val content = if (compressed) packed else payload
		val overhead = MAGIC.size + 2 + LENGTH_BYTES +
			if (password.isEmpty()) 0 else LENGTH_BYTES + SALT_BYTES + 12 + 16
		if (content.size > byteLimit - overhead) throw BackupWriteException(BackupWriteReason.TooLarge)
		val inner = ByteArray(LENGTH_BYTES + content.size)
		inner.putInt(0, payload.size)
		content.copyInto(inner, LENGTH_BYTES)
		val flags = if (compressed) FLAG_COMPRESSED else 0
		val out = if (password.isEmpty()) {
			val plain = ByteArray(MAGIC.size + 2 + inner.size)
			MAGIC.copyInto(plain)
			plain[MAGIC.size] = VERSION.toByte()
			plain[MAGIC.size + 1] = flags.toByte()
			inner.copyInto(plain, MAGIC.size + 2)
			plain
		} else {
			val salt = BackupCrypto.randomSalt()
			val key = BackupCrypto.deriveKey(password, salt, defaultIterations)
			val header = ByteArray(MAGIC.size + 2 + LENGTH_BYTES + SALT_BYTES)
			MAGIC.copyInto(header)
			header[MAGIC.size] = VERSION.toByte()
			header[MAGIC.size + 1] = (flags or FLAG_PROTECTED).toByte()
			header.putInt(MAGIC.size + 2, defaultIterations)
			salt.copyInto(header, MAGIC.size + 2 + LENGTH_BYTES)
			header + BackupCrypto.encrypt(key, header, inner)
		}
		// what this app writes must be a file it can read back
		if (out.size > byteLimit) throw BackupWriteException(BackupWriteReason.TooLarge)
		return out
	}

	/** Whether [bytes] is a container sealed under a passphrase. Throws when it is not a backup. */
	fun isProtected(bytes: ByteArray): Boolean = parseHeader(bytes).isProtected

	suspend fun decode(bytes: ByteArray, password: String = ""): BackupSnapshot {
		if (bytes.size > maxFileBytes) throw BackupReadException(BackupReadReason.TooLarge)
		val header = parseHeader(bytes)
		val body = bytes.copyOfRange(header.bytes.size, bytes.size)
		val inner = if (header.isProtected) {
			if (password.isEmpty()) throw BackupReadException(BackupReadReason.PasswordRequired)
			val key = BackupCrypto.deriveKey(password, header.salt, header.iterations)
			BackupCrypto.decrypt(key, header.bytes, body)
				?: throw BackupReadException(BackupReadReason.UnlockFailed)
		} else {
			body
		}
		if (inner.size < LENGTH_BYTES) throw BackupReadException(BackupReadReason.Truncated)
		val declared = inner.getInt(0)
		if (declared < 0) throw BackupReadException(BackupReadReason.Corrupted)
		if (declared > maxPayloadBytes) throw BackupReadException(BackupReadReason.TooLarge)
		val data = inner.copyOfRange(LENGTH_BYTES, inner.size)
		val payload = if (header.isCompressed) {
			BackupCompression.decompress(data, declared)
		} else {
			if (data.size != declared) throw BackupReadException(BackupReadReason.Corrupted)
			data
		}
		val snapshot = try {
			json.decodeFromString(BackupSnapshot.serializer(), payload.decodeToString(throwOnInvalidSequence = true))
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			throw BackupReadException(BackupReadReason.Corrupted)
		}
		try {
			snapshot.validate()
		} catch (e: CancellationException) {
			throw e
		} catch (e: Exception) {
			throw BackupReadException(BackupReadReason.Invalid)
		}
		return snapshot
	}

	/**
	 * The snapshot as a QR-safe text, or null when it does not fit in [maxQrChars] — the caller
	 * then offers a file instead, keeping whatever the user selected.
	 */
	suspend fun toQr(snapshot: BackupSnapshot): String? {
		val bytes = try {
			encode(snapshot, "", maxQrBytes)
		} catch (e: BackupWriteException) {
			if (e.reason == BackupWriteReason.TooLarge) return null
			throw e
		}
		return QR_LINK + qrBase64.encode(bytes)
	}

	suspend fun fromQr(text: String): BackupSnapshot {
		// a scanner may hand back line breaks around what it read, but nothing else counts as
		// padding: the link is the code's whole text
		val stripped = text.filter { it != '\r' && it != '\n' }
		if (!stripped.startsWith(QR_LINK)) throw BackupReadException(BackupReadReason.NotABackup)
		if (stripped.length > maxQrChars) throw BackupReadException(BackupReadReason.TooLarge)
		val bytes = try {
			qrBase64.decode(stripped.substring(QR_LINK.length))
		} catch (_: IllegalArgumentException) {
			throw BackupReadException(BackupReadReason.NotABackup)
		}
		if (isProtected(bytes)) throw BackupReadException(BackupReadReason.NotABackup)
		return decode(bytes)
	}

	private class Header(
		val isProtected: Boolean,
		val isCompressed: Boolean,
		val iterations: Int,
		val salt: ByteArray,
		/** The header as the file holds it: exactly what a protected body authenticates. */
		val bytes: ByteArray,
	)

	private fun parseHeader(bytes: ByteArray): Header {
		if (bytes.isEmpty()) throw BackupReadException(BackupReadReason.NotABackup)
		for (i in MAGIC.indices) {
			if (i >= bytes.size) throw BackupReadException(BackupReadReason.Truncated)
			if (bytes[i] != MAGIC[i]) throw BackupReadException(BackupReadReason.NotABackup)
		}
		if (bytes.size < MAGIC.size + 2) throw BackupReadException(BackupReadReason.Truncated)
		if ((bytes[MAGIC.size].toInt() and 0xFF) != VERSION) {
			throw BackupReadException(BackupReadReason.Unsupported)
		}
		val flags = bytes[MAGIC.size + 1].toInt() and 0xFF
		if (flags and KNOWN_FLAGS != flags) throw BackupReadException(BackupReadReason.Unsupported)
		val isProtected = flags and FLAG_PROTECTED != 0
		var size = MAGIC.size + 2
		var iterations = 0
		var salt = ByteArray(0)
		if (isProtected) {
			if (bytes.size < size + LENGTH_BYTES + SALT_BYTES) {
				throw BackupReadException(BackupReadReason.Truncated)
			}
			iterations = bytes.getInt(size)
			size += LENGTH_BYTES
			salt = bytes.copyOfRange(size, size + SALT_BYTES)
			size += SALT_BYTES
			if (iterations !in minIterations..maxIterations) {
				throw BackupReadException(BackupReadReason.Unsupported)
			}
		}
		return Header(isProtected, flags and FLAG_COMPRESSED != 0, iterations, salt, bytes.copyOfRange(0, size))
	}

	private fun ByteArray.putInt(at: Int, value: Int) {
		this[at] = (value shr 24).toByte()
		this[at + 1] = (value shr 16).toByte()
		this[at + 2] = (value shr 8).toByte()
		this[at + 3] = value.toByte()
	}

	private fun ByteArray.getInt(at: Int): Int =
		((this[at].toInt() and 0xFF) shl 24) or
			((this[at + 1].toInt() and 0xFF) shl 16) or
			((this[at + 2].toInt() and 0xFF) shl 8) or
			(this[at + 3].toInt() and 0xFF)
}
