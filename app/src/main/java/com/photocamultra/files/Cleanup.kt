package com.photocamultra

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import java.io.File

/**
 * Removes gallery entries (and their private previews) whose photos were deleted elsewhere,
 * e.g. in Samsung Gallery. Runs when the app opens and in the background when the photo library changes.
 */
object Cleanup {
    private const val JOB_ID = 4242

    /** Folder of the private previews. */
    fun previewDir(ctx: Context) = File(ctx.filesDir, "previews")

    /** Number and size of the private previews. */
    fun previewUsage(ctx: Context): Pair<Int, Long> {
        val files = previewDir(ctx).listFiles() ?: return 0 to 0L
        return files.size to files.sumOf { it.length() }
    }

    /** Deletes the private previews; the photos stay. */
    fun clearAllPreviews(ctx: Context) { previewDir(ctx).listFiles()?.forEach { it.delete() } }

    /** Deletes previews whose photos are gone or too old. Returns how many. */
    @Synchronized fun sweep(ctx: Context): Int {
        val r = ctx.contentResolver
        // One query for every image id in the media library.
        val ids = HashSet<Long>()
        val ok = try {
            r.query(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL), arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { c ->
                while (c.moveToNext()) ids.add(c.getLong(0))
            } != null
        } catch (e: Exception) { false }
        if (!ok) return 0

        fun exists(s: String): Boolean? {
            val u = Uri.parse(s)
            return if (u.authority == MediaStore.AUTHORITY) u.lastPathSegment?.toLongOrNull()?.let { it in ids }
            else try {
                r.query(u, arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.count > 0 } ?: false
            } catch (e: SecurityException) { null } // folder access lost: unknown, keep it
              catch (e: Exception) { false }
        }

        val entries = GalleryStore.list(ctx)
        var removed = 0
        for (e in entries) {
            val files = listOfNotNull(e.jpg, e.dng)
            if (files.isEmpty()) continue
            val states = files.map { exists(it) }
            if (states.all { it == false }) {
                GalleryStore.remove(ctx, e.time, e.name)
                Previews.delete(e)
                removed++
            }
        }
        // Preview files nobody refers to any more.
        val keep = GalleryStore.list(ctx).flatMap { listOfNotNull(it.prev, it.orig) }.map { p -> Uri.parse(p).lastPathSegment }.toHashSet()
        // (Files just written may not be in the list yet.)
        previewDir(ctx).listFiles()?.forEach { if (it.name !in keep && System.currentTimeMillis() - it.lastModified() > 60_000) it.delete() }
        if (removed > 0) Log.i("PhotoCam", "cleanup removed $removed entries")
        return removed
    }

    /** Ask Android to wake us when the photo library changes (re-armed after every run). */
    fun schedule(ctx: Context) {
        val js = ctx.getSystemService(JobScheduler::class.java) ?: return
        val job = JobInfo.Builder(JOB_ID, ComponentName(ctx, CleanupJob::class.java))
            .addTriggerContentUri(JobInfo.TriggerContentUri(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .addTriggerContentUri(JobInfo.TriggerContentUri(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), JobInfo.TriggerContentUri.FLAG_NOTIFY_FOR_DESCENDANTS))
            .setTriggerContentUpdateDelay(10_000)
            .setTriggerContentMaxDelay(120_000)
            .build()
        try { js.schedule(job) } catch (e: Exception) { Log.w("PhotoCam", "schedule", e) }
    }
}

/** Woken by Android when the photo library changes: runs sweep, then asks to be woken again. */
class CleanupJob : JobService() {
    override fun onStartJob(p: JobParameters): Boolean {
        Thread {
            try { Cleanup.sweep(applicationContext) } catch (e: Exception) { Log.w("PhotoCam", "sweep", e) }
            Cleanup.schedule(applicationContext)
            jobFinished(p, false)
        }.start()
        return true
    }
    override fun onStopJob(p: JobParameters): Boolean { Cleanup.schedule(applicationContext); return false }
}

/** Plans the cleanup again after a restart or update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED || i.action == Intent.ACTION_MY_PACKAGE_REPLACED) Cleanup.schedule(ctx)
    }
}
