package com.newera.ai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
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
    private var audioRecord: AudioRecord? = null
    private var worker: Thread? = null
    private var spotter: KeywordSpotter? = null
    private var stream: OnlineStream? = null
    private var cpuWakeLock: PowerManager.WakeLock? = null
    private var lastDetectionAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Hey Yara listening is active"))
        if (!listening) startKeywordListener()
        return START_NOT_STICKY
    }

    private fun startKeywordListener() {
        listening = true
        cpuWakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:HeyYaraWakeWord")
            .apply { setReferenceCounted(false); acquire() }
        worker = thread(name = "hey-yara-kws") {
            try {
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
                val kws = KeywordSpotter(
                    assetManager = assets,
                    config = KeywordSpotterConfig(
                        featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                        modelConfig = modelConfig,
                        keywordsFile = modelDir + "hey-yara-keywords.txt",
                        keywordsScore = 1.6f,
                        keywordsThreshold = 0.35f
                    )
                )
                spotter = kws
                val audioBufferSize = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
                )
                check(audioBufferSize > 0) { "AudioRecord buffer configuration is unsupported ($audioBufferSize)" }
                val recorder = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(audioBufferSize * 2, SAMPLE_RATE / 2)
                )
                check(recorder.state == AudioRecord.STATE_INITIALIZED) { "Microphone could not be initialized" }
                audioRecord = recorder
                val kwsStream = kws.createStream()
                stream = kwsStream
                recorder.startRecording()
                val buffer = ShortArray(SAMPLE_RATE / 10)

                while (listening && !Thread.currentThread().isInterrupted) {
                    val count = recorder.read(buffer, 0, buffer.size)
                    if (count > 0) {
                        val samples = FloatArray(count) { buffer[it] / 32768.0f }
                        kwsStream.acceptWaveform(samples, sampleRate = SAMPLE_RATE)
                        while (kws.isReady(kwsStream)) {
                            kws.decode(kwsStream)
                            val keyword = kws.getResult(kwsStream).keyword
                            if (keyword.isNotBlank()) {
                                kws.reset(kwsStream)
                                val now = System.currentTimeMillis()
                                if (now - lastDetectionAt > DETECTION_COOLDOWN_MS) {
                                    lastDetectionAt = now
                                    Log.i(TAG, "Wake phrase detected: $keyword")
                                    notifyWakeDetected()
                                    sendBroadcast(Intent(ACTION_WAKE_DETECTED).setPackage(packageName))
                                }
                            }
                        }
                    } else if (count < 0) {
                        throw IllegalStateException("AudioRecord read failed ($count)")
                    }
                }
                kwsStream.release()
                kws.release()
            } catch (error: Exception) {
                Log.e(TAG, "Wake-word listener stopped", error)
                updateNotification("Hey Yara stopped: ${error.message ?: "microphone/model error"}")
                listening = false
            } finally {
                runCatching { audioRecord?.stop() }
                runCatching { audioRecord?.release() }
                audioRecord = null
                stream = null
                runCatching { spotter?.release() }
                spotter = null
                runCatching { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() }
                cpuWakeLock = null
                if (!listening) stopSelf()
            }
        }
    }

    private fun notifyWakeDetected() {
        val notification = buildNotification("Hey Yara detected — tap to open Yara")
        val manager = getSystemService(NotificationManager::class.java)
        manager.notify(NOTIFICATION_ID, notification)
    }

    private fun buildNotification(message: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_WAKE_DETECTED, true)
        val openPendingIntent = PendingIntent.getActivity(
            this, 10, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPendingIntent = PendingIntent.getService(
            this, 11,
            Intent(this, WakeWordService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("New Era · Hey Yara")
            .setContentText(message)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop listening", stopPendingIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun updateNotification(message: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "Hey Yara voice activation", NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Visible notification while Hey Yara wake-word listening is enabled" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        listening = false
        runCatching { audioRecord?.stop() }
        worker?.interrupt()
        runCatching { audioRecord?.release() }
        audioRecord = null
        runCatching { stream?.release() }
        stream = null
        runCatching { spotter?.release() }
        spotter = null
        runCatching { if (cpuWakeLock?.isHeld == true) cpuWakeLock?.release() }
        cpuWakeLock = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.newera.ai.action.STOP_WAKE_WORD"
        const val ACTION_WAKE_DETECTED = "com.newera.ai.action.WAKE_DETECTED"
        const val EXTRA_WAKE_DETECTED = "wake_detected"
        private const val TAG = "HeyEraWakeWord"
        private const val CHANNEL_ID = "hey_yara_voice_activation"
        private const val NOTIFICATION_ID = 4102
        private const val SAMPLE_RATE = 16000
        private const val DETECTION_COOLDOWN_MS = 8000L
    }
}
