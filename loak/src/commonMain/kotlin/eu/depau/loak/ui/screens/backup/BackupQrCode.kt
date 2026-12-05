package eu.depau.loak.ui.screens.backup

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import qrcode.raw.ErrorCorrectionLevel
import qrcode.raw.QRCodeProcessor
import kotlin.math.floor
import kotlin.math.min

/** The quiet zone the QR spec asks for around the code, in modules. */
private const val QUIET_ZONE = 4

/**
 * Draws [text] as a QR code: black modules on white with the standard quiet zone, as large as
 * the smaller side of [modifier]'s box allows and centred in it.
 *
 * The payload carries the user's credentials, so callers pass it only once the user has asked to
 * see it. Nothing is drawn for empty text, or for text no QR code can carry.
 */
@Composable
fun BackupQrCode(text: String, modifier: Modifier = Modifier) {
	val modules = remember(text) { qrModules(text) }
	Canvas(modifier) {
		val matrix = modules ?: return@Canvas
		// Whole pixels, so neighbouring modules share an edge exactly and no seam shows.
		val cell = floor(min(size.width, size.height) / (matrix.size + QUIET_ZONE * 2))
		if (cell < 1f) return@Canvas
		val extent = cell * (matrix.size + QUIET_ZONE * 2)
		val left = floor((size.width - extent) / 2f)
		val top = floor((size.height - extent) / 2f)
		drawRect(Color.White, Offset(left, top), Size(extent, extent))
		for (row in matrix.indices) {
			var column = 0
			while (column < matrix.size) {
				if (!matrix[row][column]) {
					column++
					continue
				}
				var end = column
				while (end < matrix.size && matrix[row][end]) end++
				drawRect(
					Color.Black,
					Offset(left + (column + QUIET_ZONE) * cell, top + (row + QUIET_ZONE) * cell),
					Size((end - column) * cell, cell)
				)
				column = end
			}
		}
	}
}

/**
 * The modules of a QR code holding [text], one [BooleanArray] per row, or null when [text] is
 * empty or longer than any QR code can carry.
 */
internal fun qrModules(text: String): Array<BooleanArray>? {
	if (text.isEmpty()) return null
	for (level in ERROR_CORRECTION_LEVELS) {
		val raw = try {
			QRCodeProcessor(text, level).encode()
		} catch (e: IllegalArgumentException) {
			continue // does not fit this level; the next one carries more
		}
		return Array(raw.size) { row -> BooleanArray(raw.size) { column -> raw[row][column].dark } }
	}
	return null
}

/** Medium first, for scannability; low only when the payload does not fit it. */
private val ERROR_CORRECTION_LEVELS = listOf(ErrorCorrectionLevel.MEDIUM, ErrorCorrectionLevel.LOW)
