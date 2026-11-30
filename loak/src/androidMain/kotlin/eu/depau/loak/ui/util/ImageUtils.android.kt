package eu.depau.loak.ui.util

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.Image
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap

actual fun Image.toImageBitmap(): ImageBitmap?
	= runCatching { toBitmap().asImageBitmap() }.getOrNull()

actual fun imageBitmapOf(argb: IntArray, width: Int, height: Int): ImageBitmap =
	Bitmap.createBitmap(argb, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

actual fun ImageRequest.Builder.softwareBitmap() = allowHardware(false)

actual fun ImageBitmap.encodeToPng(): ByteArray {
	val bitmap = asAndroidBitmap().let {
		if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
	}
	return java.io.ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
		.toByteArray()
}
