package me.rerere.rikkahub.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import me.rerere.rikkahub.CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID
import me.rerere.rikkahub.R
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

private const val TAG = "TerminalWakeLockSvc"

/**
 * Termux-style foreground service that keeps the process, CPU, and Wi-Fi awake while
 * interactive workspace terminal sessions (CLI agents, local routers, dev servers) are
 * running in the background.
 *
 * Uses its own notification ID ([NOTIFICATION_ID]) so it never collides with
 * [ChatGenerationForegroundService] when chat turns start and finish.
 */
class TerminalWakeLockService : Service() {
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_RELEASE) {
            shouldRun.set(false)
            _isHeld.value = false
        }

        if (!shouldRun.get()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            releaseLocks()
            _isHeld.value = false
            stopSelfResult(startId)
            return START_NOT_STICKY
        }

        if (!startForegroundCompat()) {
            releaseLocks()
            _isHeld.value = false
            stopSelf(startId)
            return START_NOT_STICKY
        }

        acquireLocks()
        _isHeld.value = true
        return START_STICKY
    }

    override fun onDestroy() {
        releaseLocks()
        if (!shouldRun.get()) {
            _isHeld.value = false
        }
        super.onDestroy()
    }

    private fun startForegroundCompat(): Boolean = try {
        val count = activeSessions.get().coerceAtLeast(1)
        val releaseIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TerminalWakeLockService::class.java).apply {
                action = ACTION_RELEASE
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(this, CHAT_LIVE_UPDATE_NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.small_icon)
            .setContentTitle(getString(R.string.terminal_wakelock_notification_title))
            .setContentText(getString(R.string.terminal_wakelock_notification_body, count))
            .setContentIntent(buildLaunchPendingIntent())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                getString(R.string.terminal_wakelock_action_release),
                releaseIntent,
            )
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        true
    } catch (error: Exception) {
        Log.w(TAG, "Unable to start terminal wake-lock foreground service", error)
        false
    }

    private fun buildLaunchPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        packageManager.getLaunchIntentForPackage(packageName),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @Suppress("DEPRECATION")
    private fun acquireLocks() {
        runCatching {
            val lock = wakeLock ?: getSystemService(PowerManager::class.java)
                ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "rikkahub:terminal_wakelock")
                ?.also {
                    it.setReferenceCounted(false)
                    wakeLock = it
                }
            if (lock != null && !lock.isHeld) {
                lock.acquire()
            }
        }.onFailure { Log.w(TAG, "Unable to acquire terminal partial wake lock", it) }

        runCatching {
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                WifiManager.WIFI_MODE_FULL_LOW_LATENCY
            } else {
                WifiManager.WIFI_MODE_FULL_HIGH_PERF
            }
            val lock = wifiLock ?: applicationContext.getSystemService(WifiManager::class.java)
                ?.createWifiLock(mode, "rikkahub:terminal_wifilock")
                ?.also {
                    it.setReferenceCounted(false)
                    wifiLock = it
                }
            if (lock != null && !lock.isHeld) {
                lock.acquire()
            }
        }.onFailure { Log.w(TAG, "Unable to acquire terminal wifi lock", it) }
    }

    private fun releaseLocks() {
        runCatching {
            wakeLock?.takeIf { it.isHeld }?.release()
        }.onFailure { Log.w(TAG, "Unable to release terminal wake lock", it) }
        wakeLock = null

        runCatching {
            wifiLock?.takeIf { it.isHeld }?.release()
        }.onFailure { Log.w(TAG, "Unable to release terminal wifi lock", it) }
        wifiLock = null
    }

    companion object {
        private const val ACTION_RECONCILE = "me.rerere.rikkahub.action.RECONCILE_TERMINAL_WAKELOCK"
        private const val ACTION_RELEASE = "me.rerere.rikkahub.action.RELEASE_TERMINAL_WAKELOCK"
        private const val NOTIFICATION_ID = 2005

        private val shouldRun = AtomicBoolean(false)
        private val activeSessions = AtomicInteger(1)
        private val _isHeld = MutableStateFlow(false)
        val isHeld: StateFlow<Boolean> = _isHeld.asStateFlow()

        fun start(context: Context, sessionCount: Int = 1): Boolean {
            activeSessions.set(sessionCount.coerceAtLeast(1))
            shouldRun.set(true)
            return runCatching {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(context, TerminalWakeLockService::class.java).apply {
                        action = ACTION_RECONCILE
                    },
                )
                _isHeld.value = true
                true
            }.onFailure {
                shouldRun.set(false)
                _isHeld.value = false
                Log.w(TAG, "Unable to start terminal wake lock service", it)
            }.getOrDefault(false)
        }

        fun updateSessionCount(context: Context, sessionCount: Int) {
            activeSessions.set(sessionCount.coerceAtLeast(1))
            if (!shouldRun.get()) return
            runCatching {
                context.applicationContext.startService(
                    Intent(context, TerminalWakeLockService::class.java).apply {
                        action = ACTION_RECONCILE
                    },
                )
            }.onFailure {
                Log.w(TAG, "Unable to refresh terminal wake lock notification", it)
            }
        }

        fun stop(context: Context) {
            shouldRun.set(false)
            _isHeld.value = false
            val serviceIntent = Intent(context, TerminalWakeLockService::class.java).apply {
                action = ACTION_RELEASE
            }
            runCatching {
                context.applicationContext.startService(serviceIntent)
            }.recoverCatching {
                context.applicationContext.stopService(serviceIntent)
            }.onFailure {
                Log.w(TAG, "Unable to stop terminal wake lock service", it)
            }
        }
    }
}
