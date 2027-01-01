package com.newera.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import kotlin.concurrent.thread

class WakeWordService : Service() {
    @Volatile private var listening = false
    @Volatile private var audioRecord: AudioRecord? = null
    @Volatile private var worker: Thread? = null
    private var lastDetectionAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            getSharedPreferences("new_era_preferences", Context.MODE_PRIVATE)
                .edit().putBoolean("wake_word_enabled", false).apply()
            listening = false
            runCatching { audioRecord?.stop() }
            stopSelf()
            return START_NOT_STICKY
        }

        createNotificationChannels()
        try {
            val notification = buildOngoingNotification("Say \"Hey Era\" or \"Hey Yara\" to talk")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (error: Exception) {
            Log.e(TAG, "Microphone foreground service permission was not granted", error)
            listening = false
            isListening = false
            broadcastListeningState(false)
            stopSelf()
            return START_NOT_STICKY
        }

        if (worker?.isAlive != true) {
            listening = true
            isListening = true
            broadcastListeningState(true)
            val listenerThread = thread(name = "hey-era-kws", start = false) {
                runKeywordListener()
            }
            worker = listenerThread
            listenerThread.start()
        }
        return START_NOT_STICKY
    }

    private fun runKeywordListener() {
        var kws: KeywordSpotter? = null
        var wakeLock: PowerManager.WakeLock? = null
        var failureMessage: String? = null

        try {
            wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:HeyEraWakeWord")
                .apply {
                    setReferenceCounted(false)
                    acquire()
                }

            val modelDir = "kws/"
            val modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = modelDir + "encoder.int8.onnx",
                    decoder = modelDir + "decoder.onnx",
                    joiner = modelDir + "joiner.int8.onnx"
                ),
                tokens = modelDir + "tokens.txt",
                modelType = "zipformer2",
                modelingUnit = "bpe",
                bpeVocab = modelDir + "bpe.model",
                numThreads = 2,
                provider = "cpu"
            )
            val spotter = KeywordSpotter(
                assetManager = assets,
                config = KeywordSpotterConfig(
                    featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                    modelConfig = modelConfig,
                    keywordsFile = modelDir + "hey-yara-keywords.txt",
                    keywordsScore = 1.8f,
                    keywordsThreshold = 0.25f
                )
            )
            kws = spotter

            val bufferSize = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            check(bufferSize > 0) { "AudioRecord buffer configuration is unsupported ($bufferSize)" }

            var attempt = 0
            while (listening && !Thread.currentThread().isInterrupted && attempt < MAX_MIC_RETRIES) {
                var recorder: AudioRecord? = null
                var kwsStream: OnlineStream? = null
                try {
                    val activeRecorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        SAMPLE_RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(bufferSize * 2, SAMPLE_RATE / 2)
                    )
                    recorder = activeRecorder
                    check(activeRecorder.state == AudioRecord.STATE_INITIALIZED) {
                        "Microphone could not be initialized"
                    }
                    audioRecord = activeRecorder
                    val activeStream = spotter.createStream()
                    kwsStream = activeStream
                    activeRecorder.startRecording()

                    val buffer = ShortArray(SAMPLE_RATE / 10)
                    attempt = 0 // Reset retry counter once recording is healthy.
                    while (listening && !Thread.currentThread().isInterrupted) {
                        val count = activeRecorder.read(buffer, 0, buffer.size)
                        if (count > 0) {
                            val samples = FloatArray(count) { buffer[it] / 32768.0f }
                            activeStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                            while (spotter.isReady(activeStream)) {
                                spotter.decode(activeStream)
                                val keyword = spotter.getResult(activeStream).keyword
                                if (keyword.isNotBlank()) {
                                    spotter.reset(activeStream)
                                    val now = System.currentTimeMillis()
                                    if (now - lastDetectionAt > DETECTION_COOLDOWN_MS) {
                                        lastDetectionAt = now
                                        Log.i(TAG, "Wake phrase detected: $keyword")
                                        handleWakeDetected()
                                    }
                                }
                            }
                        } else if (count < 0 && listening) {
                            throw IllegalStateException("AudioRecord read failed ($count)")
                        }
                    }
                } catch (micError: Exception) {
                    if (!listening || Thread.currentThread().isInterrupted) break
                    attempt += 1
                    failureMessage = micError.message ?: "microphone busy"
                    Log.w(TAG, "Microphone attempt $attempt/$MAX_MIC_RETRIES failed: $failureMessage")
                    if (attempt < MAX_MIC_RETRIES) {
                        Thread.sleep(MIC_RETRY_DELAY_MS)
                    }
                } finally {
                    runCatching { recorder?.stop() }
                    runCatching { recorder?.release() }
                    audioRecord = null
                    runCatching { kwsStream?.release() }
                }
            }
        } catch (error: Exception) {
            if (listening) {
                failureMessage = error.message ?: "model initialization error"
                Log.e(TAG, "Wake-word listener stopped unexpectedly", error)
            }
        } finally {
            listening = false
            isListening = false
            audioRecord = null
            runCatching { kws?.release() }
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            worker = null

            if (failureMessage != null) {
                Log.w(TAG, "Hey Era listening stopped: $failureMessage")
            }
            broadcastListeningState(false)
            stopSelf()
        }
    }

    private fun handleWakeDetected() {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            .putExtra(EXTRA_WAKE_DETECTED, true)

        // Briefly illuminate the screen so Era opens visibly when woken from standby.
        runCatching {
            val powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
            if (!powerManager.isInteractive) {
                @Suppress("DEPRECATION")
                val screenLock = powerManager.newWakeLock(
                    PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                        PowerManager.ACQUIRE_CAUSES_WAKEUP or
                        PowerManager.ON_AFTER_RELEASE,
                    "$packageName:HeyEraScreenWake"
                )
                screenLock.acquire(5_000L)
            }
        }

        // Notify listeners if MainActivity is already open.
        sendBroadcast(Intent(ACTION_WAKE_DETECTED).setPackage(packageName))

        // Post a high-priority full-screen wake alert so Android brings Era forward cleanly.
        val openPendingIntent = PendingIntent.getActivity(
            this,
            20,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val alertNotification = NotificationCompat.Builder(this, WAKE_ALERT_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Hey Era!")
            .setContentText("बोलिए, मैं सुन रही हूँ…")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setTimeoutAfter(8_000L)
            .setContentIntent(openPendingIntent)
            .setFullScreenIntent(openPendingIntent, true)
            .build()
        getSystemService(NotificationManager::class.java).notify(WAKE_ALERT_NOTIFICATION_ID, alertNotification)

        // Do not launch the Activity directly from this microphone service.
        // The foreground Activity receives the package-scoped broadcast; when backgrounded,
        // Android's high-priority notification is the supported user-visible handoff.
    }

    private fun broadcastListeningState(active: Boolean) {
        sendBroadcast(
            Intent(ACTION_STATE_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_LISTENING, active)
        )
    }

    private fun buildOngoingNotification(message: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_WAKE_DETECTED, true)
        val openPendingIntent = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPendingIntent = PendingIntent.getService(
            this,
            11,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("New Era · Hey Era")
            .setContentText(message)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop listening", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            val ongoingChannel = NotificationChannel(
                CHANNEL_ID,
                "Hey Era voice activation",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Visible notification while Hey Era / Hey Yara wake-word listening is enabled"
            }
            val alertChannel = NotificationChannel(
                WAKE_ALERT_CHANNEL_ID,
                "Hey Era wake alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Opens Era when Hey Era or Hey Yara is detected"
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(ongoingChannel)
            manager.createNotificationChannel(alertChannel)
        }
    }

    override fun onDestroy() {
        listening = false
        isListening = false
        runCatching { audioRecord?.stop() }
        worker?.interrupt()
        val manager = getSystemService(NotificationManager::class.java)
        manager.cancel(NOTIFICATION_ID)
        manager.cancel(WAKE_ALERT_NOTIFICATION_ID)
        broadcastListeningState(false)
        super.onDestroy()
    }

    companion object {
        @Volatile var isListening: Boolean = false
            private set

        const val ACTION_STOP = "com.newera.ai.action.STOP_WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.newera.ai.action.WAKE_DETECTED"
        const val ACTION_STATE_CHANGED = "com.newera.ai.action.WAKE_STATE_CHANGED"
        const val EXTRA_WAKE_DETECTED = "wake_detected"
        const val EXTRA_LISTENING = "listening"
        private const val TAG = "HeyEraWakeWord"
        private const val CHANNEL_ID = "hey_yara_voice_activation"
        private const val WAKE_ALERT_CHANNEL_ID = "hey_era_wake_alert"
        private const val NOTIFICATION_ID = 4102
        private const val WAKE_ALERT_NOTIFICATION_ID = 4103
        private const val SAMPLE_RATE = 16000
        private const val DETECTION_COOLDOWN_MS = 4000L
        private const val MAX_MIC_RETRIES = 3
        private const val MIC_RETRY_DELAY_MS = 2000L
    }
}
