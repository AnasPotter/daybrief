package com.anas.secretary.util

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.anas.secretary.R
import com.anas.secretary.data.Repo
import com.anas.secretary.ui.VideoActivity
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.ArrayDeque

/** Runs video downloads one after another while showing their progress in a notification. */
class VideoDlService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Queue, "is a worker running" and the last start id change together under this lock,
    // so a download queued just as the worker finishes is never dropped
    private val lock = Any()
    private val queue = ArrayDeque<Pair<Long, String>>()
    private var running = false
    private var lastStartId = 0
    @Volatile private var current = -1L
    @Volatile private var timedOut = -1L
    private val nm by lazy { getSystemService(NotificationManager::class.java) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getLongExtra("id", -1L) ?: -1L
        val url = intent?.getStringExtra("url")
        // Must go to the foreground right away, every time it's started. Inside the lock, so a worker that is
        // just finishing can't take the service out of the foreground between this and queueing the new video
        synchronized(lock) {
            if (!goForeground(notice("Getting the video ready…", -1f))) {
                // Not allowed (e.g. Android's daily time for downloads is used up): don't work without a notification
                (queue.map { it.first } + listOfNotNull(id.takeIf { it >= 0 })).forEach { fail(it, PAUSED) }
                queue.clear()
                if (!running) stopSelf()
                return START_NOT_STICKY
            }
            lastStartId = startId
            // The one running now may be queued again: it was stopped and Download tapped again before it ended
            if (id >= 0 && url != null && queue.none { it.first == id }) queue.add(id to url)
            if (!running) {
                running = true
                scope.launch { VideoDl.cleanLeftovers(this@VideoDlService); work() }
            }
        }
        return START_NOT_STICKY
    }

    private fun work() {
        while (true) {
            val next = synchronized(lock) {
                val n = queue.poll()
                if (n == null) {
                    running = false
                    if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
                    stopSelfResult(lastStartId)
                }
                n
            } ?: return
            val (id, url) = next
            if (VideoDl.takeCancelled(id)) { VideoDl.progress.remove(id); continue }
            current = id
            VideoDl.progress[id] = -1f
            var last = -10f
            try {
                val f = VideoDl.run(this, id, url) { pct ->
                    if (pct < last) last = -10f // the sound starts again from 0 after the picture
                    // Whole percents only: every update redraws Saved and the notification
                    if (pct - last >= 1f) {
                        last = pct
                        VideoDl.progress[id] = pct
                        nm.notify(NOTE_ID, notice("Downloading video", pct))
                    }
                }
                // Stopped (or Remove all) after yt-dlp finished: don't keep it
                if (VideoDl.takeCancelled(id)) throw VideoDl.Stopped()
                // Progress stays until the end (finally), so the item never shows "Not downloaded" while the
                // cover and the Gallery copy are made
                val item = Repo.saved().firstOrNull { it.id == id }
                if (item == null || item.url != url) {
                    // Deleted from Saved while it was downloading, or a backup was restored and the id is another item
                    VideoDl.remove(this, id)
                } else {
                    // No cover from the site (blocked, removed, or still loading failed): use a picture from the video
                    if (item.image == null || !java.io.File(item.image).exists()) {
                        VideoDl.frameAsPreview(this, f)?.let { Repo.updateSavedPreview(id, null, it) }
                    }
                    if (Prefs.videoGallery) VideoDl.saveToGallery(this, f, item.title)
                    done(id, item.title)
                }
            } catch (e: YoutubeDL.CanceledException) {
                VideoDl.remove(this, id)
                if (timedOut == id) fail(id, "The download took too long")
            } catch (e: VideoDl.Stopped) {
                VideoDl.remove(this, id)
                if (timedOut == id) fail(id, "The download took too long")
            } catch (e: Throwable) {
                VideoDl.clean(this, id)
                fail(id, e.message?.takeIf { it.length < 80 } ?: "Couldn't download this video")
            } finally {
                current = -1L
                // Asked for again while this one was being stopped: it keeps its "getting ready" state
                if (synchronized(lock) { queue.none { it.first == id } }) VideoDl.progress.remove(id)
                VideoDl.version.intValue++
                Repo.changed()
            }
        }
    }

    private fun fail(id: Long, reason: String) {
        VideoDl.failed[id] = reason
        VideoDl.progress.remove(id)
        nm.notify(
            FAIL_ID,
            NotificationCompat.Builder(this, Notifs.CH_VIDEO)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Couldn't download the video")
                .setContentText(reason)
                .setAutoCancel(true)
                .build()
        )
    }

    /** False when Android refuses the foreground notification. */
    private fun goForeground(n: Notification): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTE_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else startForeground(NOTE_ID, n)
        true
    } catch (_: Exception) { false }

    /** Android 15+: downloads may run 6 hours a day. When that runs out, stop cleanly instead of being killed. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        synchronized(lock) {
            queue.forEach { fail(it.first, PAUSED) }
            queue.clear()
        }
        val c = current
        if (c >= 0) { timedOut = c; VideoDl.cancel(c) } // the worker then reports "took too long"
        if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE) else @Suppress("DEPRECATION") stopForeground(true)
        stopSelf()
    }

    private fun notice(text: String, pct: Float): Notification =
        NotificationCompat.Builder(this, Notifs.CH_VIDEO)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setSilent(true)
            .setProgress(100, pct.coerceAtLeast(0f).toInt(), pct < 0f)
            .apply { if (pct >= 0f) setContentText("${pct.toInt()}%") }
            .build()

    private fun done(id: Long, title: String?) {
        val open = PendingIntent.getActivity(
            this, id.toInt(), Intent(this, VideoActivity::class.java).putExtra("id", id),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        nm.notify(
            DONE_ID + (id % 1000).toInt(),
            NotificationCompat.Builder(this, Notifs.CH_VIDEO)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("Video downloaded")
                .setContentText(title ?: "It's in Saved")
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        )
    }

    override fun onDestroy() {
        synchronized(lock) { queue.forEach { VideoDl.progress.remove(it.first) }; queue.clear() }
        current.takeIf { it >= 0 }?.let { VideoDl.cancel(it) }
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTE_ID = 7301
        private const val FAIL_ID = 7302
        private const val DONE_ID = 7400
        private const val PAUSED = "Android paused downloads for now. Try later"
    }
}
