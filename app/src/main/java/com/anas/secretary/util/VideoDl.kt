package com.anas.secretary.util

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.runtime.mutableStateMapOf
import androidx.core.content.FileProvider
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Video downloads for saved links (TikTok, YouTube, Instagram, X…). Everything runs on the phone:
 * yt-dlp with its own Python and FFmpeg. A saved item's video lives in files/videos/<saved id>.<ext>.
 */
object VideoDl {
    /** Downloads in progress: saved id → percent (0-100; -1 = getting ready). Compose reads it directly. */
    val progress = mutableStateMapOf<Long, Float>()
    /** Last error per saved id, shown on the item until you try again. */
    val failed = mutableStateMapOf<Long, String>()
    /** Bumps when a video is added or removed, so screens re-read the files. */
    val version = androidx.compose.runtime.mutableIntStateOf(0)

    private val hosts = listOf(
        "tiktok.com", "youtube.com", "youtu.be", "instagram.com", "x.com", "twitter.com", "facebook.com", "fb.watch",
        "vimeo.com", "reddit.com", "redd.it", "snapchat.com", "twitch.tv", "dailymotion.com", "threads.net", "threads.com",
        "pinterest.com", "pin.it", "bilibili.com", "streamable.com", "likee.video", "kwai.com"
    )

    /** True for links that are (very likely) a video post. Instagram/Facebook/X posts may also be photos. */
    fun isVideoLink(url: String?): Boolean {
        val u = url ?: return false
        val host = runCatching { Uri.parse(u).host?.lowercase() }.getOrNull()?.removePrefix("www.")?.removePrefix("m.") ?: return false
        if (hosts.none { host == it || host.endsWith(".$it") }) return false
        val path = runCatching { Uri.parse(u).path.orEmpty() }.getOrDefault("")
        return when {
            host.endsWith("youtube.com") -> path.startsWith("/watch") || path.startsWith("/shorts") || path.startsWith("/live")
            host.endsWith("instagram.com") -> Regex("""^/(reel|reels|p|tv)/""").containsMatchIn(path)
            host.endsWith("x.com") || host.endsWith("twitter.com") -> path.contains("/status/")
            host.endsWith("reddit.com") -> path.contains("/comments/") || path.startsWith("/r/") && path.contains("/s/")
            // A profile or channel page is a list (or a live stream), not one video
            host.endsWith("tiktok.com") -> path.contains("/video/") || path.startsWith("/t/") || host.startsWith("vm.") || host.startsWith("vt.")
            host.endsWith("twitch.tv") -> path.startsWith("/videos/") || path.contains("/clip/") || host.startsWith("clips.")
            host.endsWith("facebook.com") -> Regex("""/(videos|reel|watch)\b|/share/[vr]/""").containsMatchIn(path) || path.startsWith("/watch")
            host.endsWith("vimeo.com") -> Regex("""^/(\d+|video/\d+)""").containsMatchIn(path)
            host.endsWith("dailymotion.com") -> path.startsWith("/video/")
            host.endsWith("threads.net") || host.endsWith("threads.com") -> path.contains("/post/")
            host.endsWith("pinterest.com") -> path.startsWith("/pin/")
            host.endsWith("snapchat.com") -> path.startsWith("/spotlight/") || path.startsWith("/t/") || path.contains("/spotlight/")
            host.endsWith("bilibili.com") -> path.startsWith("/video/")
            else -> path.length > 1 || host == "youtu.be"
        }
    }

    fun dir(ctx: Context) = File(ctx.filesDir, "videos").apply { mkdirs() }

    /** The downloaded video of a saved item, if there is one. */
    fun file(ctx: Context, id: Long): File? =
        dir(ctx).listFiles()?.firstOrNull { it.nameWithoutExtension == id.toString() && it.extension in VIDEO_EXT && it.length() > 0 }

    private val VIDEO_EXT = setOf("mp4", "webm", "mkv", "mov", "m4v", "3gp", "flv")
    // A half-done download keeps a .part name, so it never counts as a video on the phone

    /** A video is on the phone only once its download has finished. */
    fun has(ctx: Context, id: Long) = id !in progress && file(ctx, id) != null

    /**
     * Saved id -> length (ms) of every finished video, from the last [scan]. Screens read only this while drawing:
     * listing the folder and reading each video's header stay off the main thread.
     */
    val index = androidx.compose.runtime.mutableStateOf<Map<Long, Long>>(emptyMap())

    /** Reads the videos folder (call off the main thread) and updates [index]. One scan at a time, so an old one never wins. */
    @Synchronized
    fun scan(ctx: Context): Map<Long, Long> {
        val m = (dir(ctx).listFiles() ?: emptyArray())
            .filter { it.extension in VIDEO_EXT && it.length() > 0 }
            .mapNotNull { f -> f.nameWithoutExtension.toLongOrNull()?.let { it to lengthOf(f) } }
            .toMap()
        index.value = m
        return m
    }

    /** On the phone, by [index]: finished and not being downloaded again. */
    fun onPhone(id: Long) = id !in progress && id in index.value

    /** Length of a video in ms (0 if it can't be read). */
    fun durationMs(f: File): Long = try {
        MediaMetadataRetriever().run {
            try { setDataSource(f.absolutePath); extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L }
            finally { release() }
        }
    } catch (_: Exception) { 0L }

    fun length(ms: Long): String {
        val s = ((ms + 500) / 1000).coerceAtLeast(1) // a 0.9 s clip reads 0:01, not 0:00
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    fun sizeText(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "${bytes / (1L shl 20)} MB"
        else -> "${(bytes / 1024).coerceAtLeast(1)} KB"
    }

    fun all(ctx: Context): List<File> = dir(ctx).listFiles()?.filter { it.extension in VIDEO_EXT }.orEmpty()
    fun totalBytes(ctx: Context): Long = all(ctx).sumOf { it.length() }

    fun remove(ctx: Context, id: Long) {
        dir(ctx).listFiles()?.filter { it.name.startsWith("$id.") }?.forEach { it.delete() }
        failed.remove(id)
        version.intValue++
    }

    /** Video length per saved id, read once (the "On phone · 0:24" label). */
    private val lengths = java.util.concurrent.ConcurrentHashMap<String, Long>()
    /** A picture from the downloaded video (about 1 s in), saved like a link preview; null if it can't be read. */
    fun frameAsPreview(ctx: Context, f: File): String? = try {
        MediaMetadataRetriever().run {
            try {
                setDataSource(f.absolutePath)
                val at = (durationMs(f) / 10).coerceIn(0L, 1_000L) * 1000L
                val bmp = getFrameAtTime(at, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@run null
                val w = 800
                val scaled = if (bmp.width > w) android.graphics.Bitmap.createScaledBitmap(bmp, w, bmp.height * w / bmp.width, true) else bmp
                val out = File(ctx.filesDir, "previews").apply { mkdirs() }.let { File(it, java.util.UUID.randomUUID().toString() + ".jpg") }
                java.io.FileOutputStream(out).use { scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }
                if (scaled !== bmp) scaled.recycle()
                bmp.recycle()
                out.absolutePath
            } finally { release() }
        }
    } catch (_: Throwable) { null }

    fun lengthOf(f: File): Long = lengths.getOrPut(f.name + ":" + f.length()) { durationMs(f) }

    fun removeAll(ctx: Context) {
        cancelAll() // a running download would otherwise retry and bring its video back
        dir(ctx).listFiles()?.forEach { if (it.isFile) it.delete() }
        failed.clear()
        version.intValue++
    }

    /** True when the phone is on Wi-Fi (or another network that isn't metered). */
    fun unmetered(ctx: Context): Boolean = try {
        !(ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager).isActiveNetworkMetered
    } catch (_: Exception) { true }

    /**
     * Starts the download (in a foreground service, so it keeps going after you leave the app).
     * With "Only on Wi-Fi" on and no Wi-Fi, it waits and starts the next time Daybrief opens on Wi-Fi.
     * Returns false when it was put off for Wi-Fi.
     */
    fun start(ctx: Context, id: Long, url: String): Boolean {
        failed.remove(id)
        cancelled.remove(id)
        if (Prefs.videoWifiOnly && !unmetered(ctx)) {
            setPending(id, true)
            return false
        }
        setPending(id, false)
        progress[id] = -1f
        val i = Intent(ctx, VideoDlService::class.java).putExtra("id", id).putExtra("url", url)
        try {
            if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
        } catch (e: Exception) {
            // e.g. Daybrief went to the background a moment ago: keep it waiting and try when the app opens again
            progress.remove(id)
            setPending(id, true)
            return false
        }
        return true
    }

    /** Downloads put off until Wi-Fi: start them now if we're on Wi-Fi (called when the app opens). */
    fun resumePending(ctx: Context, urlOf: (Long) -> String?) {
        val pending = Prefs.videoPending
        if (pending.isEmpty()) return
        if (Prefs.videoMode == "never" || !Features.saved) { Prefs.videoPending = emptySet(); version.intValue++; return }
        if (Prefs.videoWifiOnly && !unmetered(ctx)) return
        pending.forEach { id -> urlOf(id)?.let { start(ctx, id, it) } ?: setPending(id, false) }
    }

    private val pendingLock = Any()

    /** Adds or drops a saved id from the "waiting for Wi-Fi" list (one writer at a time). Called on the main thread. */
    fun setPending(id: Long, on: Boolean) {
        synchronized(pendingLock) { Prefs.videoPending = if (on) Prefs.videoPending + id else Prefs.videoPending - id }
        version.intValue++ // Saved shows "Waits for Wi-Fi"
    }

    /** Thrown when a download was stopped before yt-dlp itself started. */
    class Stopped : Exception()

    /** Ids stopped while waiting in line or getting ready; the worker skips or stops them. */
    private val cancelled = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()
    internal fun takeCancelled(id: Long) = cancelled.remove(id)
    private fun checkStopped(id: Long) { if (cancelled.remove(id)) throw Stopped() }

    fun cancel(id: Long) {
        val pct = progress[id] ?: return
        cancelled.add(id)
        // Waiting in line or getting ready: show it as stopped right away (the worker skips or stops it)
        if (pct < 0f) { progress.remove(id); version.intValue++ }
        try { YoutubeDL.getInstance().destroyProcessById("dl$id") } catch (_: Throwable) {}
    }

    /** Stops every download, running or waiting in line (Remove all, restoring a backup). */
    fun cancelAll() { progress.keys.toList().forEach { cancel(it) } }

    /**
     * Deletes what a download cut off by Android or a crash left behind (half files, separate video/sound parts):
     * anything that isn't a finished "<id>.<ext>" video. Only while no download runs.
     */
    fun cleanLeftovers(ctx: Context) {
        dir(ctx).listFiles()?.forEach { f ->
            val finished = f.nameWithoutExtension.toLongOrNull() != null && f.extension in VIDEO_EXT && f.length() > 0
            if (!finished) f.delete()
        }
    }

    /** Deletes what a failed download left (half files, separate video/sound parts). */
    fun clean(ctx: Context, id: Long) {
        dir(ctx).listFiles()?.filter { it.name.startsWith("$id.") }?.forEach { it.delete() }
    }

    // ---------- The engine (runs on a background thread, from VideoDlService) ----------

    @Volatile private var ready = false
    // Its own lock: unpacking Python and FFmpeg the first time takes seconds, and nothing on the main thread may wait for it
    private val initLock = Any()

    private fun init(ctx: Context) {
        if (ready) return
        synchronized(initLock) {
            if (ready) return
            YoutubeDL.getInstance().init(ctx.applicationContext)
            FFmpeg.getInstance().init(ctx.applicationContext)
            ready = true
        }
    }

    /**
     * Sites change often: refresh yt-dlp once a week, and when a download fails in a way an update may fix.
     * The library's update has no network time limit, so it runs on its own thread and is given at most 90 s.
     */
    private fun update(ctx: Context, force: Boolean) {
        val week = 7 * 24 * 3600_000L
        val since = System.currentTimeMillis() - Prefs.ytdlpUpdated
        // A failed download may ask for a fresh yt-dlp, but at most once a day (a photo post would ask every time)
        if (since < if (force) 24 * 3600_000L else week) return
        if (!online(ctx)) return
        val t = Thread {
            try {
                YoutubeDL.getInstance().updateYoutubeDL(ctx.applicationContext, YoutubeDL.UpdateChannel._STABLE)
                Prefs.ytdlpUpdated = System.currentTimeMillis()
            } catch (_: Throwable) {}
        }
        t.isDaemon = true
        t.start()
        t.join(90_000)
    }

    private fun online(ctx: Context): Boolean = try {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    } catch (_: Exception) { true }

    /** yt-dlp's sort order for the quality picked in Settings: the height cap first, then H.264 and AAC (every phone plays them). */
    internal fun sort(quality: String): String = when (quality) {
        "720" -> "res:720,vcodec:h264,acodec:aac"
        "best" -> "res,vcodec:h264,acodec:aac"
        else -> "res:1080,vcodec:h264,acodec:aac"
    }

    /** Downloads one video; returns the file, or throws with a short reason. Blocking. */
    fun run(ctx: Context, id: Long, url: String, onProgress: (Float) -> Unit): File {
        init(ctx)
        checkStopped(id)
        update(ctx, force = false)
        fun attempt(): File {
            checkStopped(id)
            clean(ctx, id)
            val req = YoutubeDLRequest(url)
                .addOption("-o", File(dir(ctx), "$id.%(ext)s").absolutePath)
                .addOption("-f", "bv*+ba/b")
                .addOption("-S", sort(Prefs.videoQuality))
                .addOption("--merge-output-format", "mp4")
                .addOption("--no-playlist")
                .addOption("--playlist-items", "1")
                .addOption("--match-filter", "!is_live")
                .addOption("--max-filesize", "4G")
                .addOption("--no-mtime")
            YoutubeDL.getInstance().execute(req, "dl$id") { pct, _, _ -> onProgress(pct.coerceIn(0f, 100f)) }
            return file(ctx, id) ?: throw IllegalStateException("No video was found at this link")
        }
        return try {
            attempt()
        } catch (e: YoutubeDL.CanceledException) {
            throw e
        } catch (e: Stopped) {
            throw e
        } catch (first: Throwable) {
            val why = reason(first)
            // Login, removed video or no network: a newer yt-dlp won't help
            if (why != GENERIC && why != NO_VIDEO) throw IllegalStateException(why, first)
            // Usually the site changed: get the newest yt-dlp and try once more
            update(ctx, force = true)
            try { attempt() } catch (e: YoutubeDL.CanceledException) { throw e } catch (e: Stopped) { throw e } catch (e: Throwable) { throw IllegalStateException(reason(e), e) }
        }
    }

    /** A one-line reason people can understand, from yt-dlp's error text. */
    internal fun reason(e: Throwable): String {
        val m = (e.message ?: "").lowercase()
        return when {
            "private" in m || "login" in m || "sign in" in m || "cookies" in m -> "This video needs a login (private or age-restricted)"
            "unavailable" in m || "removed" in m || "404" in m || "does not exist" in m -> "This video isn't available any more"
            "no video" in m || "no media" in m || "there is no video" in m -> NO_VIDEO
            "unsupported url" in m -> "This site isn't supported"
            "unable to download" in m || "network" in m || "timed out" in m || "connection" in m -> "Network problem. Try again"
            else -> GENERIC
        }
    }
    private const val GENERIC = "Couldn't download this video"
    private const val NO_VIDEO = "There's no video at this link"

    // ---------- Using a downloaded video ----------

    fun uri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun share(ctx: Context, f: File) {
        val u = uri(ctx, f)
        val i = Intent(Intent.ACTION_SEND).setType("video/*").putExtra(Intent.EXTRA_STREAM, u)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // The share sheet itself reads the file for its preview: give it the clip and the read grant too
        val c = Intent.createChooser(i, "Share video").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        c.clipData = android.content.ClipData.newRawUri(null, u)
        ctx.startActivity(c)
    }

    /** Copies the video into Movies/Daybrief so it shows in the Gallery. Android 10+. */
    fun saveToGallery(ctx: Context, f: File, title: String?): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val name = (title ?: "Video").replace(Regex("""[\\/:*?"<>|\n\r]+"""), " ").trim().take(60).ifBlank { "Video" }
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.${f.extension}")
                put(MediaStore.Video.Media.MIME_TYPE, if (f.extension == "webm") "video/webm" else "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/Daybrief")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val r = ctx.contentResolver
            val dest = r.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv) ?: return false
            try {
                r.openOutputStream(dest)?.use { out -> f.inputStream().use { it.copyTo(out) } } ?: throw IllegalStateException()
                r.update(dest, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
                true
            } catch (e: Exception) { r.delete(dest, null, null); false }
        } catch (_: Exception) { false }
    }
}
