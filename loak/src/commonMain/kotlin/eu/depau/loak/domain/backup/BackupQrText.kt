package eu.depau.loak.domain.backup

/**
 * Marks a scanned text as a Lo'ak backup and pins the transport's version. Every character is in
 * the QR alphanumeric set, so the prefix costs nothing in the QR's own encoding.
 */
internal const val QR_PREFIX = "LOAKQR1:"

/**
 * Base45 (RFC 9285): the densest encoding whose every character a QR code can carry in
 * alphanumeric mode, which is what [BackupFormat.toQr] needs.
 */
internal object BackupBase45 {
	private const val ALPHABET = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ \$%*+-./:"

	fun encode(bytes: ByteArray): String {
		val out = StringBuilder(bytes.size / 2 * 3 + 2)
		var at = 0
		while (at + 1 < bytes.size) {
			val pair = ((bytes[at].toInt() and 0xFF) shl 8) or (bytes[at + 1].toInt() and 0xFF)
			out.append(ALPHABET[pair % 45])
			out.append(ALPHABET[pair / 45 % 45])
			out.append(ALPHABET[pair / 2025])
			at += 2
		}
		if (at < bytes.size) {
			val single = bytes[at].toInt() and 0xFF
			out.append(ALPHABET[single % 45])
			out.append(ALPHABET[single / 45])
		}
		return out.toString()
	}

	/** The bytes [text] encodes, or null when it is not well-formed base45. */
	fun decode(text: String): ByteArray? {
		val out = ByteArray(text.length / 3 * 2 + 1)
		var written = 0
		var at = 0
		while (at + 2 < text.length) {
			val a = ALPHABET.indexOf(text[at])
			val b = ALPHABET.indexOf(text[at + 1])
			val c = ALPHABET.indexOf(text[at + 2])
			if (a < 0 || b < 0 || c < 0) return null
			val pair = a + b * 45 + c * 2025
			if (pair > 0xFFFF) return null
			out[written++] = (pair shr 8).toByte()
			out[written++] = pair.toByte()
			at += 3
		}
		when (text.length - at) {
			0 -> Unit
			2 -> {
				val a = ALPHABET.indexOf(text[at])
				val b = ALPHABET.indexOf(text[at + 1])
				if (a < 0 || b < 0) return null
				val single = a + b * 45
				if (single > 0xFF) return null
				out[written++] = single.toByte()
			}
			// a lone trailing character encodes nothing
			else -> return null
		}
		return out.copyOf(written)
	}
}
