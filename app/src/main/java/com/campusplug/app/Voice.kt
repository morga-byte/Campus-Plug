package com.campusplug.app

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

/** Voice messages travel as a chat message: the microphone emoji, the https link, then the length in seconds. */
const val VOICE_PREFIX = "\uD83C\uDFA4 "

class VoiceNote(val url: String, val seconds: Int)

fun voiceNoteOf(text: String): VoiceNote? {
    if (!text.startsWith(VOICE_PREFIX)) return null
    val parts = text.removePrefix(VOICE_PREFIX).trim().split(" ")
    val url = parts.firstOrNull().orEmpty()
    if (!url.startsWith("https://")) return null
    return VoiceNote(url, parts.getOrNull(1)?.toIntOrNull() ?: 0)
}

fun clock(seconds: Int): String = (seconds / 60).toString() + ":" + (seconds % 60).toString().padStart(2, '0')

/** Uploads a recording to Cloudinary. Audio goes through the video endpoint. */
suspend fun uploadAudio(file: File): String? = withContext(Dispatchers.IO) {
    lastUploadError = ""
    try {
        val boundary = "----campusplug" + UUID.randomUUID().toString()
        val conn = URL("https://api.cloudinary.com/v1_1/$CLOUD_NAME/video/upload").openConnection() as HttpURLConnection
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
                ("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"voice.m4a\"\r\n" +
                    "Content-Type: audio/mp4\r\n\r\n").toByteArray()
            )
            out.write(file.readBytes())
            out.write("\r\n--$boundary--\r\n".toByteArray())
        }
        if (conn.responseCode in 200..299) {
            val body = conn.inputStream.bufferedReader().readText()
            val url = org.json.JSONObject(body).optString("secure_url")
            if (url.isBlank()) {
                lastUploadError = "Upload finished but no link came back."
                null
            } else {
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

@Suppress("DEPRECATION")
private fun newRecorder(context: Context): MediaRecorder =
    if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()

/** Records one voice message to a file in the app's cache. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null
    private var startedAt = 0L

    fun start(): Boolean {
        return try {
            val f = File(context.cacheDir, "voice_" + System.currentTimeMillis() + ".m4a")
            val r = newRecorder(context)
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(f.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            file = f
            startedAt = System.currentTimeMillis()
            true
        } catch (e: Exception) {
            release()
            false
        }
    }

    /** Stops and returns the recording with its length in seconds, or null if it was too short. */
    fun finish(): Pair<File, Int>? {
        val r = recorder ?: return null
        val f = file
        val secs = ((System.currentTimeMillis() - startedAt) / 1000L).toInt()
        val ok = try {
            r.stop()
            true
        } catch (e: Exception) {
            false
        }
        release()
        return if (ok && f != null && secs >= 1) {
            Pair(f, secs)
        } else {
            f?.delete()
            null
        }
    }

    fun cancel() {
        try {
            recorder?.stop()
        } catch (e: Exception) {
        }
        release()
        file?.delete()
        file = null
    }

    private fun release() {
        try {
            recorder?.release()
        } catch (e: Exception) {
        }
        recorder = null
    }
}

/** Plays one voice message at a time. Starting another stops the first. */
object VoicePlayer {
    var playingUrl by mutableStateOf<String?>(null)
    var positionMs by mutableStateOf(0)
    var loading by mutableStateOf(false)
    private var player: MediaPlayer? = null

    fun toggle(url: String) {
        if (playingUrl == url) {
            stop()
            return
        }
        stop()
        playingUrl = url
        loading = true
        try {
            val mp = MediaPlayer()
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build()
            )
            mp.setDataSource(url)
            mp.setOnPreparedListener {
                loading = false
                it.start()
            }
            mp.setOnCompletionListener { stop() }
            mp.setOnErrorListener { _, _, _ ->
                stop()
                toast("Couldn't play that voice message.")
                true
            }
            mp.prepareAsync()
            player = mp
        } catch (e: Exception) {
            stop()
            toast("Couldn't play that voice message.")
        }
    }

    fun tick() {
        positionMs = try {
            player?.currentPosition ?: 0
        } catch (e: Exception) {
            0
        }
    }

    fun stop() {
        try {
            player?.release()
        } catch (e: Exception) {
        }
        player = null
        playingUrl = null
        positionMs = 0
        loading = false
    }
}

/** A voice message in the chat: play or pause, a progress bar and the length. */
@Composable
fun VoiceBubble(note: VoiceNote, mine: Boolean, modifier: Modifier = Modifier) {
    val playing = VoicePlayer.playingUrl == note.url
    LaunchedEffect(playing) {
        while (playing) {
            VoicePlayer.tick()
            delay(200)
        }
    }
    val total = (note.seconds * 1000).coerceAtLeast(1)
    val fraction = if (playing) (VoicePlayer.positionMs.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(26.dp)
    val ink = if (mine) OnBrand else TextPrimary
    Row(
        modifier
            .widthIn(min = 210.dp, max = 290.dp)
            .then(
                if (mine) Modifier
                    .shadow(12.dp, shape, ambientColor = Color(0xFFFF6A13).copy(alpha = 0.45f), spotColor = Color(0xFFFF6A13).copy(alpha = 0.55f))
                    .clip(shape)
                    .background(BrandBright)
                else Modifier.card(shape, shadow = false)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (mine) Color(0x331D1521) else Purple.copy(alpha = 0.2f))
                .pressScale({ VoicePlayer.toggle(note.url) }, 0.92f),
            contentAlignment = Alignment.Center
        ) {
            Text(
                if (playing && !VoicePlayer.loading) "\u275A\u275A" else if (playing) "\u2026" else "\u25B6",
                color = ink,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .weight(1f)
                .height(6.dp)
                .clip(CircleShape)
                .background(ink.copy(alpha = 0.2f))
        ) {
            Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().clip(CircleShape).background(ink))
        }
        Spacer(Modifier.width(12.dp))
        Text(
            if (playing) clock(VoicePlayer.positionMs / 1000) else clock(note.seconds),
            color = ink,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
