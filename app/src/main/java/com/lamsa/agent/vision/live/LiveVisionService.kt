package com.lamsa.agent.vision.live

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.annotation.OptIn
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.lamsa.agent.R
import com.lamsa.agent.app.AppGraph
import com.lamsa.agent.i18n.tr
import com.lamsa.agent.ui.MainActivity
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * The live camera as a camera foreground service: [ImageAnalysis] only ([ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST],
 * no ImageCapture, no VideoCapture), each frame scaled by [LiveVisionPolicy] and put into [VisionFeed] — in
 * memory, one frame at a time, nothing written to disk. The badge notification says the camera is open and
 * carries a Stop action, and the session ends when the app leaves the foreground.
 */
class LiveVisionService : LifecycleService() {

    private val frames = AtomicLong(0)
    private var cameraProvider: ProcessCameraProvider? = null

    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startAsForeground()
        if (cameraProvider == null) begin()
        return START_NOT_STICKY
    }

    private fun startAsForeground() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, tr("Live camera"), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val notification = notification(tr("Lamsa sees now — the camera is open"))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @OptIn(ExperimentalGetImage::class)
    private fun begin() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            fail(tr("Live camera needs the camera permission"))
            return
        }
        VisionFeed.setActive(true)
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                var lastAt = 0L
                analysis.setAnalyzer(ContextCompat.getMainExecutor(this)) { proxy ->
                    val now = System.currentTimeMillis()
                    val due = now - lastAt >= LiveVisionPolicy.intervalMs(VisionFeed.consumers())
                    if (!due) {
                        proxy.close()
                        return@setAnalyzer
                    }
                    lastAt = now
                    val jpeg = jpegOf(proxy)
                    proxy.close()
                    if (jpeg != null) {
                        VisionFeed.put(jpeg)
                        frames.incrementAndGet()
                    }
                }
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
            } catch (e: Exception) {
                fail(tr("The camera could not start"))
            }
        }, ContextCompat.getMainExecutor(this))
        lifecycleScope.launch {
            AppGraph.uiVisible.collect { visible ->
                if (!visible) stopSelf()
            }
        }
    }

    /** One analyzed frame → the policy's JPEG (in memory; [ImageProxy] is always closed by the caller). */
    private fun jpegOf(proxy: ImageProxy): ByteArray? = try {
        val bitmap = proxy.toBitmap()
        val (w, h) = LiveVisionPolicy.scaled(bitmap.width, bitmap.height)
        val scaled = if (w == bitmap.width && h == bitmap.height) {
            bitmap
        } else {
            android.graphics.Bitmap.createScaledBitmap(bitmap, w, h, true)
        }
        java.io.ByteArrayOutputStream().use { out ->
            scaled.compress(android.graphics.Bitmap.CompressFormat.JPEG, LiveVisionPolicy.QUALITY, out)
            out.toByteArray()
        }
    } catch (e: Exception) {
        null
    }

    private fun fail(message: String) {
        android.widget.Toast.makeText(this, message, android.widget.Toast.LENGTH_LONG).show()
        stopSelf()
    }

    private fun notification(text: String): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_lamsa)
            .setContentTitle(tr("Lamsa sees now"))
            .setContentText(text)
            .setOngoing(true)
            .setContentIntent(
                PendingIntent.getActivity(
                    this,
                    0,
                    MainActivity.screenIntent(this, com.lamsa.agent.notify.AppScreen.HOME),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .addAction(
                NotificationCompat.Action(
                    0,
                    tr("Stop"),
                    PendingIntent.getService(
                        this,
                        2,
                        Intent(this, LiveVisionService::class.java).setAction(ACTION_STOP),
                        PendingIntent.FLAG_IMMUTABLE,
                    ),
                ),
            )
            .build()

    override fun onDestroy() {
        runCatching { cameraProvider?.unbindAll() }
        cameraProvider = null
        VisionFeed.setActive(false)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "live_vision"
        private const val NOTIFICATION_ID = 4102
        private const val ACTION_STOP = "com.lamsa.agent.livevision.STOP"

        /** Opens a live camera session (per session consent; the notification's Stop ends it). */
        fun start(context: android.content.Context) {
            val intent = Intent(context, LiveVisionService::class.java)
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: android.content.Context) {
            context.stopService(Intent(context, LiveVisionService::class.java))
        }
    }
}
