package com.persona.keyboard.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import com.persona.keyboard.BuildConfig
import com.persona.keyboard.PersonaApp
import com.persona.keyboard.R
import com.persona.keyboard.settings.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Downloading(val version: String, val percent: Int) : UpdateState
    /** Downloaded and verified; waiting for permission, for the keyboard to close, or for the user to confirm. */
    data class Ready(val version: String, val needsPermission: Boolean, val notes: String = "") : UpdateState
    data class Installing(val version: String) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Keeps the app current without a store: reads a small JSON manifest from the release feed, downloads the APK,
 * checks its SHA-256, package name and signing certificate, and hands it to the system installer. On Android 12+
 * the install is silent once "Install unknown apps" is allowed for Persona; older versions ask to confirm.
 */
object Updater {
    val state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    @Volatile var lastChecked = 0L
        private set
    /** True while the keyboard is on screen, so an automatic install doesn't close it mid-sentence. */
    @Volatile var keyboardVisible = false

    private val lock = Mutex()
    private const val JOB_ID = 4101
    /** Replaces the old silent "updates" channel: a channel's importance can't be raised once it exists. */
    private const val CHANNEL = "app_updates"
    private const val OLD_CHANNEL = "updates"
    private const val NOTIFICATION = 4102
    const val ACTION_STATUS = "com.persona.keyboard.UPDATE_STATUS"
    private const val PREFS = "update"
    private const val SEEN_VERSION = "seenVersion"
    private const val READY_NOTICE = "readyNotice"
    private const val MAX_NOTES = 600

    private data class Release(val code: Int, val name: String, val url: String, val sha256: String, val notes: String)

    private fun apkFile(context: Context) = File(context.cacheDir, "update/persona-update.apk")

    fun canInstall(context: Context) =
        Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** Checks the feed and, when a newer version exists, downloads and installs it. */
    suspend fun check(context: Context, manual: Boolean) {
        val app = context.applicationContext
        if (!lock.tryLock()) return
        try {
            state.value = UpdateState.Checking
            val release = withContext(Dispatchers.IO) { fetchRelease() }
            lastChecked = System.currentTimeMillis()
            if (release.code <= BuildConfig.VERSION_CODE) {
                apkFile(app).delete()
                state.value = UpdateState.UpToDate
                return
            }
            withContext(Dispatchers.IO) { download(app, release) }
            state.value = UpdateState.Ready(release.name, !canInstall(app), release.notes)
            install(app, manual)
        } catch (e: Exception) {
            state.value = UpdateState.Failed(
                when (e) {
                    is java.io.IOException -> if (manual) "Couldn't reach the update server. Check your connection." else "Offline"
                    else -> e.message ?: "Update failed"
                },
            )
        } finally {
            lock.unlock()
        }
    }

    private fun fetchRelease(): Release {
        val json = JSONObject(open(BuildConfig.UPDATE_URL).use { it.inputStream.bufferedReader().readText() })
        val url = json.getString("url")
        require(url.startsWith("https://")) { "Update feed is not secure" }
        return Release(
            json.getInt("versionCode"), json.optString("versionName", "new version"), url, json.getString("sha256").lowercase(),
            json.optString("notes", "").take(MAX_NOTES),
        )
    }

    private class Connection(val conn: HttpURLConnection) : AutoCloseable {
        val inputStream get() = conn.inputStream
        override fun close() = conn.disconnect()
    }

    private fun open(url: String): Connection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("Accept", "application/octet-stream, application/json")
        if (conn.responseCode !in 200..299) {
            val code = conn.responseCode
            conn.disconnect()
            throw java.io.IOException("HTTP $code")
        }
        return Connection(conn)
    }

    private fun download(context: Context, release: Release) {
        val file = apkFile(context)
        if (file.exists() && sha256(file) == release.sha256) return
        file.parentFile?.mkdirs()
        state.value = UpdateState.Downloading(release.name, 0)
        open(release.url).use { c ->
            val total = c.conn.contentLengthLong
            var done = 0L
            var shown = -1
            file.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = c.inputStream.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val percent = if (total > 0) (done * 100 / total).toInt() else 0
                    if (percent != shown) { shown = percent; state.value = UpdateState.Downloading(release.name, percent) }
                }
            }
        }
        if (sha256(file) != release.sha256) {
            file.delete()
            throw SecurityException("The download was damaged. It will be retried.")
        }
        if (!sameAppAndSigner(context, file)) {
            file.delete()
            throw SecurityException("The update isn't signed by the same developer, so it was rejected.")
        }
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    @Suppress("DEPRECATION")
    private fun signers(context: Context, archive: File?): Set<String>? {
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val info = (if (archive == null) pm.getPackageInfo(context.packageName, flags) else pm.getPackageArchiveInfo(archive.path, flags))
            ?: return null
        if (archive != null && info.packageName != context.packageName) return null
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return sigs?.map { it.toCharsString() }?.toSet()
    }

    private fun sameAppAndSigner(context: Context, file: File): Boolean {
        val mine = signers(context, null) ?: return false
        val theirs = signers(context, file) ?: return false
        return mine.isNotEmpty() && mine == theirs
    }

    /** Installs the downloaded update if there is one. Automatic installs wait until the keyboard is closed. */
    fun install(context: Context, manual: Boolean) {
        val app = context.applicationContext
        val ready = state.value as? UpdateState.Ready ?: return
        val file = apkFile(app)
        if (!file.exists()) { state.value = UpdateState.Idle; return }
        if (!canInstall(app)) {
            state.value = ready.copy(needsPermission = true)
            if (!manual) notify(
                app, "Persona Keyboard ${ready.version} is ready", "Tap to allow Persona to install its updates.",
                settingsIntent(app), ready.notes,
            )
            return
        }
        if (!manual && keyboardVisible) {
            // Installing restarts the keyboard, so it waits until the keyboard has been closed for a while. Say so
            // once per version, so the person knows what is coming.
            val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (prefs.getString(READY_NOTICE, null) != ready.version) {
                prefs.edit().putString(READY_NOTICE, ready.version).apply()
                notify(
                    app, "Persona Keyboard ${ready.version} is ready",
                    "It installs by itself a couple of minutes after you close the keyboard.", settingsIntent(app), ready.notes,
                )
            }
            return
        }
        state.value = UpdateState.Installing(ready.version)
        try {
            val installer = app.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(app.packageName)
            params.setSize(file.length())
            if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            val id = installer.createSession(params)
            installer.openSession(id).use { session ->
                session.openWrite("persona", 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val callback = PendingIntent.getBroadcast(
                    app, id, Intent(ACTION_STATUS).setClass(app, UpdateReceiver::class.java).putExtra("version", ready.version), flags,
                )
                session.commit(callback.intentSender)
            }
        } catch (e: Exception) {
            state.value = UpdateState.Failed(e.message ?: "Couldn't start the installer")
        }
    }

    internal fun onInstallStatus(context: Context, intent: Intent) {
        val version = intent.getStringExtra("version").orEmpty()
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // The system wants the user to confirm (Android 11 and older, or the first update on some phones).
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val notes = (state.value as? UpdateState.Ready)?.notes.orEmpty()
                state.value = UpdateState.Ready(version, needsPermission = false, notes = notes)
                if (MainActivity.isResumed) runCatching { context.startActivity(confirm) }
                else notify(context, "Persona Keyboard $version is ready", "Tap to install.", confirm, notes)
            }
            PackageInstaller.STATUS_SUCCESS -> {
                apkFile(context).delete()
                state.value = UpdateState.UpToDate
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                state.value = UpdateState.Failed(
                    if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "Update cancelled" else "Install failed${message?.let { ": $it" } ?: ""}",
                )
            }
        }
    }

    private fun settingsIntent(context: Context) =
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_SCREEN, "updates").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /**
     * Posts the one update notice (a newer one replaces it). [notes] is what changed, shown when the notice is expanded.
     * Without the notification permission (Android 13+) nothing shows; the Updates screen still tells the same story.
     */
    private fun notify(context: Context, title: String, text: String, open: Intent, notes: String = "") {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= 26) {
            runCatching { nm.deleteNotificationChannel(OLD_CHANNEL) }
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "When a new version is ready or has been installed"
                },
            )
        }
        val tap = PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        val builder = if (Build.VERSION.SDK_INT >= 26) android.app.Notification.Builder(context, CHANNEL) else android.app.Notification.Builder(context)
        val long = if (notes.isBlank()) text else "$text\n\n$notes"
        runCatching {
            nm.notify(
                NOTIFICATION,
                builder.setSmallIcon(R.drawable.ic_update).setContentTitle(title).setContentText(text)
                    .setStyle(android.app.Notification.BigTextStyle().bigText(long))
                    .setContentIntent(tap).setAutoCancel(true).build(),
            )
        }
    }

    /**
     * After the app has been updated (by itself or by hand), says so once, with what changed in this version. Runs
     * when the app starts again after the update, which [UpdateReceiver] makes happen straight away. A fresh install
     * says nothing.
     */
    @Synchronized
    fun announceIfUpdated(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val seen = prefs.getInt(SEEN_VERSION, -1)
        if (seen >= BuildConfig.VERSION_CODE) return
        prefs.edit().putInt(SEEN_VERSION, BuildConfig.VERSION_CODE).remove(READY_NOTICE).apply()
        val updated = seen >= 0 || runCatching {
            // Versions before 1.5.2 kept no record, so tell an update from a fresh install by its install times.
            val info = app.packageManager.getPackageInfo(app.packageName, 0)
            info.lastUpdateTime > info.firstInstallTime
        }.getOrDefault(false)
        if (updated) notify(
            app, "Persona Keyboard updated to ${BuildConfig.VERSION_NAME}", WhatsNew.SUMMARY, settingsIntent(app), WhatsNew.DETAILS,
        )
    }

    /** Schedules (or cancels) the background check to match the user's settings. */
    fun schedule(context: Context) {
        val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
        val s = PersonaApp.instance.settings.value
        if (!s.autoUpdate) { scheduler.cancel(JOB_ID); return }
        val network = if (s.updateWifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
        val existing = scheduler.allPendingJobs.firstOrNull { it.id == JOB_ID }
        @Suppress("DEPRECATION")
        if (existing != null && existing.networkType == network) return
        scheduler.schedule(
            JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJobService::class.java))
                .setRequiredNetworkType(network)
                .setPeriodic(6 * 60 * 60 * 1000L)
                .setPersisted(true)
                .build(),
        )
    }

    /** Whether an automatic check may use the current connection. */
    fun networkAllowed(context: Context): Boolean {
        val s = PersonaApp.instance.settings.value
        if (!s.updateWifiOnly) return true
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        return !cm.isActiveNetworkMetered
    }
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Updater.ACTION_STATUS -> Updater.onInstallStatus(context, intent)
            // Sent to the new version right after an update: start up and say what changed.
            Intent.ACTION_MY_PACKAGE_REPLACED -> Updater.announceIfUpdated(context)
        }
    }
}

class UpdateJobService : JobService() {
    private var job: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        job = PersonaApp.instance.appScope.launch {
            Updater.check(applicationContext, manual = false)
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        job?.cancel()
        return true
    }
}
