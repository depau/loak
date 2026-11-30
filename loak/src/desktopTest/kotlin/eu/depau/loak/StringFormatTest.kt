package eu.depau.loak

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Compose resources fill in `%1$s` and `%1$d` and nothing else: Android's `%%` escape comes out
 * as two percent signs on screen, so a literal one is written as a plain `%`, in every locale.
 */
class StringFormatTest {
	@Test
	fun aLiteralPercentSignIsWrittenOnce() {
		val files = File("src/commonMain/composeResources").walk()
			.filter { it.name == "strings.xml" }
			.toList()
		assertTrue(files.isNotEmpty())
		val escaped = files.flatMap { file ->
			file.readLines().filter { "%%" in it }.map { "${file.parentFile.name}: ${it.trim()}" }
		}
		assertEquals(emptyList(), escaped)
	}
}
