package com.lamsa.agent.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.policy.ExtendedCapability
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * One daily/weekly encrypted snapshot upload. WorkManager persists the schedule across process death
 * and reboot; the worker never wakes the app on a disconnected network.
 */
class TelegramVaultSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val settings = runCatching { AppGraph.settings }.getOrNull() ?: return Result.retry()
        if (!settings.telegramAutoSyncEnabled.first()) return Result.success()

        val wifiOnly = settings.telegramSyncWifiOnly.first()
        if (wifiOnly && !isWifiConnected(applicationContext)) {
            settings.setTelegramLastSyncStatus("Waiting for Wi-Fi; cellular data is disabled for this schedule.")
            return Result.retry()
        }
        val gate = settings.capabilityGateSnapshot()
        if (!gate.isExtendedEnabled(ExtendedCapability.TELEGRAM_AUTO_SYNC)) {
            settings.setTelegramLastSyncStatus("Automatic sync is disabled in Lamsa capabilities.")
            return Result.failure()
        }
        val passphrase = settings.telegramVaultPassphrase()
        if (passphrase.isNullOrBlank()) {
            settings.setTelegramLastSyncStatus("A recovery passphrase is required before automatic sync can run.")
            return Result.failure()
        }

        return try {
            val telegram = AppGraph.telegramStorage
            telegram.awaitAuthorized()
            if (telegram.selectedStorageChannel() == null) {
                settings.setTelegramLastSyncStatus("No private Telegram Vault channel is selected.")
                return Result.failure()
            }
            val center = DriveSyncCenter(applicationContext.filesDir, gate)
            val receipt = TelegramVaultBackupManager(applicationContext, telegram, center)
                .createBackup(passphrase)
            val message = "Synced encrypted Lamsa snapshot and referenced attachments to Telegram message ${receipt.messageId} (${receipt.sizeBytes} bytes)."
            settings.setTelegramLastSyncAtMs(System.currentTimeMillis())
            settings.setTelegramLastSyncStatus(message)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            settings.setTelegramLastSyncStatus("Telegram sync failed: ${e.message ?: e.javaClass.simpleName}".take(400))
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    private fun isWifiConnected(context: Context): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val network = manager.activeNetwork ?: return false
        val caps = manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    companion object {
        const val UNIQUE_WORK_NAME = "lamsa.telegram.vault.periodic"
        private const val MAX_RETRIES = 4

        fun schedule(context: Context, periodHours: Int, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<TelegramVaultSyncWorker>(
                periodHours.coerceIn(1, 168).toLong(),
                TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}

object TelegramVaultScheduler {
    fun schedule(context: Context, periodHours: Int, wifiOnly: Boolean) =
        TelegramVaultSyncWorker.schedule(context, periodHours, wifiOnly)

    fun cancel(context: Context) = TelegramVaultSyncWorker.cancel(context)
}
