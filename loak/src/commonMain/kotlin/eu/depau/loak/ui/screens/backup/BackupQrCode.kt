package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import qrcode.raw.ErrorCorrectionLevel
import qrcode.raw.QRCodeProcessor
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** The quiet zone the QR spec asks for around the code, in modules. */
private const val QUIET_ZONE = 4

/**
 * Draws [text] as a QR code: black modules on white with the standard quiet zone, filling the
 * smaller side of [modifier]'s box and centred in it.
 *
 * The payload carries the user's credentials, so callers pass it only once the user has asked to
 * see it. Nothing is drawn for empty text, or for text no QR code can carry.
 */
@Composable
fun BackupQrCode(text: String, modifier: Modifier = Modifier) {
	val modules = remember(text) { qrModules(text) }
	QrModules(modules, modifier)
}

/**
 * What stands where the code goes while it is concealed: a blurred code-like pattern of random
 * modules, carrying nothing (where blur is unsupported, Android before 12, it shows unblurred).
 */
@Composable
internal fun ConcealedQrCode(modifier: Modifier = Modifier) {
	val modules = remember { decoyModules() }
	QrModules(modules, modifier.blur(12.dp).alpha(0.5f))
}

@Composable
private fun QrModules(modules: Array<BooleanArray>?, modifier: Modifier) {
	Canvas(modifier) {
		val matrix = modules ?: return@Canvas
		val extent = min(size.width, size.height)
		val cell = extent / (matrix.size + QUIET_ZONE * 2)
		if (cell < 1f) return@Canvas
		val left = (size.width - extent) / 2f
		val top = (size.height - extent) / 2f
		// edges on whole pixels, so neighbouring modules share an edge exactly and no seam shows
		fun edge(origin: Float, index: Int) = round(origin + (index + QUIET_ZONE) * cell)
		drawRect(Color.White, Offset(left, top), Size(extent, extent))
		for (row in matrix.indices) {
			val y = edge(top, row)
			val height = edge(top, row + 1) - y
			var column = 0
			while (column < matrix.size) {
				if (!matrix[row][column]) {
					column++
					continue
				}
				var end = column
				while (end < matrix.size && matrix[row][end]) end++
				val x = edge(left, column)
				drawRect(Color.Black, Offset(x, y), Size(edge(left, end) - x, height))
				column = end
			}
		}
	}
}

/**
 * The modules of a QR code holding [text], one [BooleanArray] per row, or null when [text] is
 * empty or longer than any QR code can carry.
 *
 * Low error correction: the code is read off a screen, flat and evenly lit, where a camera that
 * misses one frame reads the next, and every module it saves makes the rest larger.
 */
internal fun qrModules(text: String): Array<BooleanArray>? {
	if (text.isEmpty()) return null
	val raw = try {
		QRCodeProcessor(text, ErrorCorrectionLevel.LOW).encode()
	} catch (_: IllegalArgumentException) {
		return null // more than the largest code carries
	}
	return Array(raw.size) { row -> BooleanArray(raw.size) { column -> raw[row][column].dark } }
}

/** Random modules framed by the three finder patterns, so it reads as a QR code from afar. */
internal fun decoyModules(size: Int = 29): Array<BooleanArray> {
	val random = Random(0x10AC)
	val modules = Array(size) { BooleanArray(size) { random.nextBoolean() } }
	for ((top, left) in listOf(0 to 0, 0 to size - 7, size - 7 to 0)) {
		// rings around the finder's centre: dark 3×3 core, light, dark, light separator
		for (row in -1..7) for (column in -1..7) {
			val r = top + row
			val c = left + column
			if (r !in 0..<size || c !in 0..<size) continue
			val ring = max(abs(row - 3), abs(column - 3))
			modules[r][c] = ring != 2 && ring != 4
		}
	}
	return modules
}
