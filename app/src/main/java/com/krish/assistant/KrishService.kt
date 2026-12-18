package com.krish.assistant

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.ContactsContract
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.telephony.SmsManager
import ai.picovoice.porcupine.PorcupineManager
import ai.picovoice.porcupine.PorcupineManagerCallback
import java.util.Locale

class KrishService : Service(), TextToSpeech.OnInitListener {
    private var porcupine: PorcupineManager? = null
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TextToSpeech
    private val main = Handler(Looper.getMainLooper())
    private var torchOn = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val ch = "krish"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Krish", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch)
            .setContentTitle("Krish is listening")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (android.os.Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        tts.language = Locale.ENGLISH
        startWakeWord()
    }

    private fun startWakeWord() {
        try {
            porcupine = PorcupineManager.Builder()
                .setAccessKey(BuildConfig.PICOVOICE_KEY)
                .setKeywordPath("krish_android.ppn")
                .setSensitivity(0.7f)
                .build(this, PorcupineManagerCallback { main.post { onWake() } })
            porcupine?.start()
        } catch (e: Exception) { say("Wake word setup failed: ${e.message}") }
    }

    private fun onWake() {
        porcupine?.stop()
        tts.speak("Yes?", TextToSpeech.QUEUE_FLUSH, null, "yes")
        main.postDelayed({ listen() }, 900)
    }

    private fun listen() {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: android.os.Bundle?) {
                    val text = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    handle(text.lowercase())
                    resume()
                }
                override fun onError(error: Int) { resume() }
                override fun onReadyForSpeech(p: android.os.Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: android.os.Bundle?) {}
                override fun onEvent(t: Int, p: android.os.Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            })
        }
    }

    private fun resume() { main.postDelayed({ try { porcupine?.start() } catch (_: Exception) {} }, 1500) }

    private fun handle(t: String) {
        when {
            "torch on" in t || "flashlight on" in t -> { setTorch(true); say("Torch on") }
            "torch off" in t || "flashlight off" in t -> { setTorch(false); say("Torch off") }
            t.startsWith("call ") -> callContact(t.removePrefix("call ").trim())
            t.startsWith("message ") && " saying " in t -> {
                val name = t.removePrefix("message ").substringBefore(" saying ").trim()
                val body = t.substringAfter(" saying ").trim()
                sms(name, body)
            }
            t.isBlank() -> say("I did not hear anything")
            else -> say("You said $t")
        }
    }

    private fun setTorch(on: Boolean) {
        val cm = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.firstOrNull() ?: return
        cm.setTorchMode(id, on); torchOn = on
    }

    private fun numberFor(name: String): String? {
        contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
        )?.use { if (it.moveToFirst()) return it.getString(0) }
        return null
    }

    private fun callContact(name: String) {
        val n = numberFor(name) ?: return say("I could not find $name")
        say("Calling $name")
        startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$n")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun sms(name: String, body: String) {
        val n = numberFor(name) ?: return say("I could not find $name")
        getSystemService(SmsManager::class.java).sendTextMessage(n, null, body, null, null)
        say("Message sent to $name")
    }

    private fun say(s: String) { tts.speak(s, TextToSpeech.QUEUE_FLUSH, null, "say") }

    override fun onDestroy() {
        porcupine?.stop(); porcupine?.delete()
        recognizer?.destroy(); tts.shutdown()
        super.onDestroy()
    }
}
