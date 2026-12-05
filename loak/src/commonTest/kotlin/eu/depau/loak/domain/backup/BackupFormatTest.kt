package eu.depau.loak.domain.backup

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BackupFormatTest {
	// shared parts of a valid snapshot; each test adds what it exercises
	private val origin = BackupOrigin("https://example.com", "user")
	private val server = BackupServer("https://example.com", "user", "pass")

	private fun snapshot(
		downloads: BackupDownloads = BackupDownloads(),
		history: List<BackupPlay> = emptyList(),
		appSettings: JsonObject = JsonObject(emptyMap()),
	): BackupSnapshot = BackupSnapshot(
		origin = origin,
		server = server,
		integrations = null,
		appSettings = appSettings,
		downloads = downloads,
		history = history,
	)

	// a small container is built by hand, so tests about damaged files don't depend on encode()
	private fun container(
		flags: Int,
		vararg body: ByteArray,
	): ByteArray {
		val out = ByteArray(8)
		"LOAKBK".encodeToByteArray().copyInto(out)
		out[6] = 1
		out[7] = flags.toByte()
		return out + body.fold(ByteArray(0)) { acc, part -> acc + part }
	}

	private fun int4(value: Int): ByteArray =
		byteArrayOf(
			(value shr 24).toByte(),
			(value shr 16).toByte(),
			(value shr 8).toByte(),
			value.toByte(),
		)

	private fun jsonContainer(json: String, flags: Int = 0): ByteArray =
		container(flags, int4(json.length) + json.encodeToByteArray())

	@Test
	fun roundTripsWithoutProtection() = runTest {
		val original = snapshot(
			downloads = BackupDownloads(songIds = listOf("s1", "s2")),
			history = listOf(BackupPlay("s1", 1_000_000_000L)),
		)
		val bytes = BackupFormat.encode(original)
		assertFalse(BackupFormat.isProtected(bytes))
		assertEquals(original, BackupFormat.decode(bytes))
	}

	@Test
	fun roundTripsUnderProtection() = runTest {
		val original = snapshot(downloads = BackupDownloads(songIds = listOf("s1")))
		val bytes = BackupFormat.encode(original, "correct horse battery staple")
		assertTrue(BackupFormat.isProtected(bytes))
		assertEquals(original, BackupFormat.decode(bytes, "correct horse battery staple"))
	}

	@Test
	fun wrongPasswordFailsToUnlock() = runTest {
		val bytes = BackupFormat.encode(snapshot(), "correct horse battery staple")
		val error = assertFailsWith<BackupReadException> {
			BackupFormat.decode(bytes, "wrong password")
		}
		assertEquals(BackupReadReason.UnlockFailed, error.reason)
		// the message is the reason alone: nothing from the file or the passphrase is in it
		assertEquals("backup read failed: UnlockFailed", error.message)
	}

	@Test
	fun emptyPasswordOnProtectedFileAsksForOne() = runTest {
		val bytes = BackupFormat.encode(snapshot(), "correct horse battery staple")
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(bytes) }
		assertEquals(BackupReadReason.PasswordRequired, error.reason)
	}

	@Test
	fun tamperedProtectedFileFailsToUnlock() = runTest {
		val bytes = BackupFormat.encode(snapshot(), "correct horse battery staple")

		// a flipped byte in the ciphertext: the tag does not verify
		val body = bytes.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0x40).toByte() }
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(body, "correct horse battery staple") }
		assertEquals(BackupReadReason.UnlockFailed, error.reason)

		// a flipped byte in the salt: a different key, the tag still does not verify
		val salt = bytes.copyOf().also { it[14] = (it[14].toInt() xor 0x01).toByte() }
		val saltError = assertFailsWith<BackupReadException> { BackupFormat.decode(salt, "correct horse battery staple") }
		assertEquals(BackupReadReason.UnlockFailed, saltError.reason)
	}

	@Test
	fun tamperedPlainFileIsCorrupted() = runTest {
		// an uncompressed container, built by hand, so the flip can't land in a length or a flag
		val json = """
			{"origin":{"url":"https://example.com","username":"user"},
			"server":{"url":"https://example.com","username":"user","password":"pass"},
			"integrations":null,"appSettings":{},
			"downloads":{"songIds":[],"collections":[]},"history":[]}
		""".trimIndent().replace("\n", "")
		val bytes = jsonContainer(json)
		assertEquals(snapshot(), BackupFormat.decode(bytes))

		// replace a quote with a byte that cannot be in JSON: parsing cannot survive it
		val tampered = jsonContainer(json.replaceFirst("\"origin", "\u0001origin"))
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(tampered) }
		assertEquals(BackupReadReason.Corrupted, error.reason)
	}

	@Test
	fun truncatedFileIsTruncated() = runTest {
		val bytes = BackupFormat.encode(snapshot())
		val error = assertFailsWith<BackupReadException> {
			BackupFormat.decode(bytes.copyOf(bytes.size / 2))
		}
		assertEquals(BackupReadReason.Truncated, error.reason)
	}

	@Test
	fun foreignBytesAreNotABackup() = runTest {
		for (bytes in listOf(
			ByteArray(0),
			"not a backup at all".encodeToByteArray(),
			ByteArray(1000) { (it % 251).toByte() },
		)) {
			val error = assertFailsWith<BackupReadException> { BackupFormat.decode(bytes) }
			assertEquals(BackupReadReason.NotABackup, error.reason)
		}
	}

	@Test
	fun unknownVersionOrFlagIsUnsupported() = runTest {
		val newer = BackupFormat.encode(snapshot()).let { bytes ->
			bytes.copyOf().also { it[6] = 2 }
		}
		assertEquals(
			BackupReadReason.Unsupported,
			assertFailsWith<BackupReadException> { BackupFormat.decode(newer) }.reason,
		)

		val flagged = BackupFormat.encode(snapshot()).let { bytes ->
			bytes.copyOf().also { it[7] = (it[7].toInt() or 0x04).toByte() }
		}
		assertEquals(
			BackupReadReason.Unsupported,
			assertFailsWith<BackupReadException> { BackupFormat.decode(flagged) }.reason,
		)
	}

	@Test
	fun oversizedFileIsTooLarge() = runTest {
		val bytes = ByteArray(BackupFormat.maxFileBytes + 1)
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(bytes) }
		assertEquals(BackupReadReason.TooLarge, error.reason)
	}

	@Test
	fun inflatedPayloadIsTooLarge() = runTest {
		// a tiny file that declares more than a container may hold
		val bytes = container(0, int4(BackupFormat.maxPayloadBytes + 1) + "x".encodeToByteArray())
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(bytes) }
		assertEquals(BackupReadReason.TooLarge, error.reason)
	}

	@Test
	fun handCraftedInvalidSnapshotIsInvalid() = runTest {
		// decodes to a snapshot, but the server's url is not a url
		val json = """
			{"origin":{"url":"https://example.com","username":"user"},
			"server":{"url":"nope","username":"user","password":"pass"},
			"integrations":null,"appSettings":{},
			"downloads":{"songIds":[],"collections":[]},"history":[]}
		""".trimIndent().replace("\n", "")
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(jsonContainer(json)) }
		assertEquals(BackupReadReason.Invalid, error.reason)
	}

	@Test
	fun largestValidSnapshotRoundTripsButDoesNotFitQr() = runTest {
		val ids = (0 until 20_000).map { "s$it" }
		val plays = (0 until 50_000).map { BackupPlay("s${it % 20_000}", 1_000_000_000L + it) }
		val original = snapshot(
			downloads = BackupDownloads(songIds = ids),
			history = plays,
		)
		val bytes = BackupFormat.encode(original)
		assertTrue(bytes.size <= BackupFormat.maxFileBytes)
		assertEquals(original, BackupFormat.decode(bytes))
		assertNull(BackupFormat.toQr(original))
	}

	@Test
	fun qrTextRoundTrips() = runTest {
		val original = snapshot(downloads = BackupDownloads(songIds = listOf("s1")))
		val text = BackupFormat.toQr(original)
		val qr = requireNotNull(text) { "a small snapshot fits a QR text" }
		assertTrue(qr.startsWith("LOAKQR1:"))
		// every character is in the alphanumeric set a QR code carries
		for (c in qr) {
			assertTrue(c in "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ $%*+-./:", "unexpected $c")
		}
		assertEquals(original, BackupFormat.fromQr(qr))
		// a scanner hands back what it read plus line breaks, and nothing else counts
		assertEquals(original, BackupFormat.fromQr("\n$qr\r\n"))
	}

	@Test
	fun base45SpacesAreSymbolsNotPadding() {
		// `0x00 0x24` is the pair 36, whose first symbol is index 36: a space
		val bytes = byteArrayOf(0x00, 0x24)
		val text = BackupBase45.encode(bytes)
		assertTrue(" " in text)
		// a space is payload: it survives a round trip instead of being stripped as padding
		assertEquals(bytes.toList(), BackupBase45.decode(text)!!.toList())
		// a space before the text is not padding either: it changes what the symbols decode to
		assertNull(BackupBase45.decode(" $text"))
	}

	@Test
	fun fromQrDoesNotTrimItsText() = runTest {
		val original = snapshot(downloads = BackupDownloads(songIds = listOf("s1")))
		val text = requireNotNull(BackupFormat.toQr(original))
		assertEquals(original, BackupFormat.fromQr(text))
		// a leading space is not padding to be trimmed: the text is no longer the QR's
		val error = assertFailsWith<BackupReadException> { BackupFormat.fromQr(" $text") }
		assertEquals(BackupReadReason.NotABackup, error.reason)
		// CR and LF around what a scanner read are the only things dropped
		assertEquals(original, BackupFormat.fromQr("\r\n$text\n"))
	}

	@Test
	fun oversizedSnapshotIsRefusedNotWritten() = runTest {
		// a JSON this app would compress past its own file bound: what it writes must be
		// something it can read back, so the container itself may not grow past the cap
		var seed = 0x2B992DDA
		val padding = buildString {
			repeat(BackupFormat.maxFileBytes + 64) {
				seed = seed * 1_103_515_245 + 12_345
				// hex digits: JSON-safe as one primitive, and too many to compress past the cap
				append('0' + (seed ushr 16 and 0xF))
			}
		}
		val original = snapshot(
			appSettings = JsonObject(mapOf("zz-test-padding-8f3a" to JsonPrimitive(padding))),
		)
		val error = assertFailsWith<BackupWriteException> { BackupFormat.encode(original) }
		assertEquals(BackupWriteReason.TooLarge, error.reason)
	}

	@Test
	fun inflatedPayloadIsTooLarge() = runTest {
		// a tiny file that declares more than a container may hold
		val bytes = container(0, int4(BackupFormat.maxPayloadBytes + 1) + "x".encodeToByteArray())
		val error = assertFailsWith<BackupReadException> { BackupFormat.decode(bytes) }
		assertEquals(BackupReadReason.TooLarge, error.reason)
	}

	@Test
	fun compressionRoundTrips() {
		val repetitive = buildString {
			repeat(1000) { append("loak-loak-loak backup ${it % 10} ") }
		}.encodeToByteArray()
		val packed = BackupCompression.compress(repetitive)
		assertTrue(packed.size < repetitive.size)
		assertContentEquals(repetitive, BackupCompression.decompress(packed, repetitive.size))

		val random = ByteArray(50_000) { (it * 31 + 7 and 0xFF).toByte() }
		assertContentEquals(random, BackupCompression.decompress(BackupCompression.compress(random), random.size))
	}

	@Test
	fun decompressionIsBounded() {
		// a compressed stream that cannot produce the declared length
		val data = "loak-loak-loak".encodeToByteArray()
		val packed = BackupCompression.compress(data)
		val error = assertFailsWith<BackupReadException> {
			BackupCompression.decompress(packed, data.size + 1)
		}
		assertEquals(BackupReadReason.Corrupted, error.reason)

		// a match that reaches before the start of its own output
		val reaching = byteArrayOf(0x80.toByte(), 0x00, 1, 'x'.code.toByte())
		val reachingError = assertFailsWith<BackupReadException> {
			BackupCompression.decompress(reaching, 4)
		}
		assertEquals(BackupReadReason.Corrupted, reachingError.reason)
	}
}
