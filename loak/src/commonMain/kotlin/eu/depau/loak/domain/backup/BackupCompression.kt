package eu.depau.loak.domain.backup

/**
 * The container's compression: a small LZ77 with byte-oriented tokens.
 *
 * A token is one control byte and, depending on it, either a literal run or a back-reference:
 * - `0xxxxxxx`: the next `x + 1` bytes (1..128) are literals.
 * - `1xxxxxxx`: copy `x + 3` bytes (3..130) from `distance` bytes back, `distance` being the two
 *   bytes that follow, big-endian (1..65535).
 *
 * It exists instead of DEFLATE because nothing that compresses covers Android, iOS, desktop and
 * Wasm here, and a container only Lo'ak writes and reads needs no outside compatibility. Decoding
 * is bounded by construction: it writes exactly the length the container declares, and refuses a
 * reference to bytes it has not produced yet.
 */
internal object BackupCompression {
	private const val MIN_MATCH = 3
	private const val MAX_MATCH = 130
	private const val MAX_LITERAL_RUN = 128
	private const val MAX_DISTANCE = 0xFFFF
	private const val HASH_BITS = 12
	private const val HASH_SIZE = 1 shl HASH_BITS
	private const val MATCH_FLAG = 0x80
	private const val LENGTH_MASK = 0x7F

	/** Compresses [input]; the result may be longer than it, so the caller compares sizes. */
	fun compress(input: ByteArray): ByteArray {
		var out = ByteArray(maxOf(64, input.size / 2))
		var written = 0
		val lastSeen = IntArray(HASH_SIZE) { -1 }
		var literalFrom = 0
		var at = 0

		fun reserve(extra: Int) {
			if (written + extra > out.size) out = out.copyOf(maxOf(out.size * 2, written + extra))
		}

		fun flushLiterals(upTo: Int) {
			var from = literalFrom
			while (from < upTo) {
				val run = minOf(MAX_LITERAL_RUN, upTo - from)
				reserve(1 + run)
				out[written++] = (run - 1).toByte()
				input.copyInto(out, written, from, from + run)
				written += run
				from += run
			}
		}

		while (at + MIN_MATCH <= input.size) {
			val slot = hash(input, at)
			val candidate = lastSeen[slot]
			lastSeen[slot] = at
			val distance = at - candidate
			if (candidate < 0 || distance > MAX_DISTANCE || !matches(input, candidate, at)) {
				at++
				continue
			}
			var length = MIN_MATCH
			while (length < MAX_MATCH && at + length < input.size &&
				input[candidate + length] == input[at + length]
			) {
				length++
			}
			flushLiterals(at)
			reserve(3)
			out[written++] = (MATCH_FLAG or (length - MIN_MATCH)).toByte()
			out[written++] = (distance shr 8).toByte()
			out[written++] = distance.toByte()
			at += length
			literalFrom = at
		}
		flushLiterals(input.size)
		return out.copyOf(written)
	}

	/**
	 * Expands [input] into exactly [size] bytes. A stream that ends before it can — a literal
	 * run or a distance reaching past the input, or a match reaching before the output's own
	 * start — is [BackupReadReason.Truncated] when the bytes ran out, and
	 * [BackupReadReason.Corrupted] when they disagree with what the container declared.
	 */
	fun decompress(input: ByteArray, size: Int): ByteArray {
		if (size < 0) throw corrupted()
		if (size.toLong() > maxExpandedSize(input.size)) throw truncated()
		val out = ByteArray(size)
		var written = 0
		var at = 0
		while (at < input.size) {
			val control = input[at++].toInt() and 0xFF
			if (control and MATCH_FLAG == 0) {
				val run = control + 1
				if (at + run > input.size) throw truncated()
				if (written + run > size) throw corrupted()
				input.copyInto(out, written, at, at + run)
				at += run
				written += run
			} else {
				val length = (control and LENGTH_MASK) + MIN_MATCH
				if (at + 2 > input.size) throw truncated()
				if (written + length > size) throw corrupted()
				val distance = ((input[at].toInt() and 0xFF) shl 8) or (input[at + 1].toInt() and 0xFF)
				at += 2
				if (distance == 0 || distance > written) throw corrupted()
				var from = written - distance
				repeat(length) { out[written++] = out[from++] }
			}
		}
		if (written != size) throw truncated()
		return out
	}

	// No token produces more than MAX_MATCH bytes from three input bytes.
	fun maxExpandedSize(packedBytes: Int): Long = packedBytes.toLong() * MAX_MATCH / 3

	private fun corrupted(): BackupReadException =
		BackupReadException(BackupReadReason.Corrupted)

	private fun truncated(): BackupReadException =
		BackupReadException(BackupReadReason.Truncated)

	private fun matches(input: ByteArray, a: Int, b: Int): Boolean =
		input[a] == input[b] && input[a + 1] == input[b + 1] && input[a + 2] == input[b + 2]

	private fun hash(input: ByteArray, at: Int): Int {
		val value = ((input[at].toInt() and 0xFF) shl 16) or
			((input[at + 1].toInt() and 0xFF) shl 8) or
			(input[at + 2].toInt() and 0xFF)
		return (value * -1640531535) ushr (32 - HASH_BITS)
	}
}
