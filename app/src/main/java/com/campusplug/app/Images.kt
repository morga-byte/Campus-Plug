package com.campusplug.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

var lastUploadError: String = ""

private val imageCache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 8).toInt()) {
    override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
}

/** Asks Cloudinary for a resized JPEG so tiles load fast on mobile data. */
fun thumbUrl(url: String, w: Int, h: Int): String =
    if (url.contains("/upload/")) url.replace("/upload/", "/upload/c_fill,w_$w,h_$h,q_auto,f_jpg/") else url

/** At most a few photos download at once, so the ones on screen are not stuck behind a long queue. */
private val downloadGate = Semaphore(6)

private fun cacheFileFor(context: Context, key: String): java.io.File {
    val dir = java.io.File(context.cacheDir, "img").apply { mkdirs() }
    val name = java.security.MessageDigest.getInstance("MD5").digest(key.toByteArray())
        .joinToString("") { "%02x".format(it) }
    return java.io.File(dir, name)
}

/** Memory first, then the phone's storage, then the network (three tries). Saved photos open instantly next time. */
private suspend fun loadBitmap(context: Context, full: String): Bitmap? {
    imageCache.get(full)?.let { return it }
    return withContext(Dispatchers.IO) {
        val file = cacheFileFor(context, full)
        var result: Bitmap? = null
        if (file.exists() && file.length() > 0L) {
            result = try { BitmapFactory.decodeFile(file.path) } catch (e: Exception) { null }
            if (result == null) file.delete()
        }
        if (result == null) {
            downloadGate.acquire()
            try {
                var attempt = 0
                while (result == null && attempt < 3) {
                    try {
                        val conn = URL(full).openConnection() as HttpURLConnection
                        conn.connectTimeout = 8000
                        conn.readTimeout = 15000
                        val bytes = conn.inputStream.use { it.readBytes() }
                        result = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (result != null) {
                            try {
                                val tmp = java.io.File(file.path + ".tmp")
                                tmp.writeBytes(bytes)
                                tmp.renameTo(file)
                            } catch (e: Exception) { }
                        }
                    } catch (e: Exception) { }
                    if (result == null) {
                        attempt++
                        if (attempt < 3) delay(400L * attempt)
                    }
                }
            } finally {
                downloadGate.release()
            }
        }
        if (result != null) imageCache.put(full, result)
        result
    }
}

@Composable
fun RemoteImage(url: String, modifier: Modifier = Modifier, w: Int = 600, h: Int = 450) {
    val context = LocalContext.current
    val full = remember(url, w, h) { thumbUrl(url, w, h) }
    val bmp by produceState<Bitmap?>(initialValue = imageCache.get(full), key1 = full) {
        if (value == null) value = loadBitmap(context, full)
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(shimmerBrush()))
    }
}

/** Shows the first photo of a listing, or the coloured category tile if it has none. */
@Composable
fun ListingImage(
    l: Listing,
    modifier: Modifier = Modifier,
    emojiSize: TextUnit = 40.sp,
    w: Int = 600,
    h: Int = 450
) {
    val first = l.imageUrls.firstOrNull()
    if (first != null) RemoteImage(first, modifier, w, h) else HeroTile(l.category, modifier, emojiSize)
}

/** Thumbnail of a photo the user just picked, before it is uploaded. */
@Composable
fun LocalImage(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(initialValue = null, key1 = uri) {
        value = withContext(Dispatchers.IO) {
            try {
                decodeOriented(context, uri, 300)
            } catch (e: Exception) {
                null
            }
        }
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(Surface2))
    }
}

/** Decodes a picked photo, scales it down to maxDim, and fixes phone-camera rotation. */
fun decodeOriented(context: Context, uri: Uri, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    var sample = 1
    while (bounds.outWidth / (sample * 2) >= maxDim || bounds.outHeight / (sample * 2) >= maxDim) sample *= 2

    val decoded = context.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return null

    val big = maxOf(decoded.width, decoded.height)
    val scaled = if (big > maxDim) {
        val s = maxDim.toFloat() / big
        Bitmap.createScaledBitmap(
            decoded,
            (decoded.width * s).toInt().coerceAtLeast(1),
            (decoded.height * s).toInt().coerceAtLeast(1),
            true
        )
    } else decoded

    val orientation = try {
        context.contentResolver.openInputStream(uri)?.use {
            android.media.ExifInterface(it).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1)
        }
    } catch (e: Exception) {
        null
    } ?: 1

    val degrees = when (orientation) {
        6 -> 90f
        3 -> 180f
        8 -> 270f
        else -> 0f
    }
    return if (degrees == 0f) scaled
    else Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, Matrix().apply { postRotate(degrees) }, true)
}

/** Uploads one photo to Cloudinary (unsigned preset). Returns the https URL, or null on failure. */
suspend fun uploadImage(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    lastUploadError = ""
    try {
        val bitmap = decodeOriented(context, uri, 1280)
        if (bitmap == null) {
            lastUploadError = "Couldn't read that photo."
            return@withContext null
        }
        val jpeg = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()

        val boundary = "----campusplug" + UUID.randomUUID().toString()
        val conn = URL("https://api.cloudinary.com/v1_1/$CLOUD_NAME/image/upload").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 15000
        conn.readTimeout = 60000
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")

        conn.outputStream.use { out ->
            out.write(
                ("--$boundary\r\nContent-Disposition: form-data; name=\"upload_preset\"\r\n\r\n$UPLOAD_PRESET\r\n").toByteArray()
            )
            out.write(
                ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"photo.jpg\"\r\n" +
                    "Content-Type: image/jpeg\r\n\r\n").toByteArray()
            )
            out.write(jpeg)
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }

        if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().readText()
            val url = org.json.JSONObject(body).optString("secure_url")
            if (url.isBlank()) {
                lastUploadError = "Upload finished but no link came back."
                null
            } else {
                Thread {
                    for ((tw, th) in listOf(600 to 450, 1000 to 800)) {
                        try {
                            URL(thumbUrl(url, tw, th)).openStream().use { it.readBytes() }
                        } catch (e: Exception) { }
                    }
                }.start()
                url
            }
        } else {
            val body = conn.errorStream?.bufferedReader()?.readText().orEmpty()
            lastUploadError = "(" + conn.responseCode + ") " + body.take(160)
            null
        }
    } catch (e: Exception) {
        lastUploadError = e.message ?: "Network error."
        null
    }
}

/** The whole photo, not cropped. Used by the full-screen viewer. */
@Composable
fun FitImage(url: String, modifier: Modifier = Modifier, max: Int = 1600) {
    val context = LocalContext.current
    val full = remember(url, max) {
        if (url.contains("/upload/")) url.replace("/upload/", "/upload/c_limit,w_$max,h_$max,q_auto,f_jpg/") else url
    }
    val bmp by produceState<Bitmap?>(initialValue = imageCache.get(full), key1 = full) {
        if (value == null) value = loadBitmap(context, full)
    }
    val b = bmp
    if (b != null) {
        Image(bitmap = b.asImageBitmap(), contentDescription = null, modifier = modifier, contentScale = ContentScale.Fit)
    } else {
        Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 2.dp)
        }
    }
}
