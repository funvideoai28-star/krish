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
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.telephony.SmsManager
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.SpeechService
import java.io.File
import java.net.URL
import java.util.Locale
import java.util.zip.ZipInputStream
import android.speech.RecognitionListener as AndroidListener
import org.vosk.android.RecognitionListener as VoskListener

class KrishService : Service(), TextToSpeech.OnInitListener {
    // Change this word to rename your assistant
    private val WAKE = "jarvis"
    private val MODEL_NAME = "vosk-model-small-en-us-0.15"
    private val MODEL_URL = "https://alphacephei.com/vosk/models/$MODEL_NAME.zip"

    private var model: Model? = null
    private var speechService: SpeechService? = null
    private var recognizer: SpeechRecognizer? = null
    private lateinit var tts: TextToSpeech
    private val main = Handler(Looper.getMainLooper())
    private var woke = false

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val ch = "jarvis"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Jarvis", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch)
            .setContentTitle("Jarvis is listening")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (android.os.Build.VERSION.SDK_INT >= 29)
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        tts = TextToSpeech(this, this)
    }

    override fun onInit(status: Int) {
        tts.language = Locale.ENGLISH
        prepareModel()
    }

    private fun prepareModel() {
        Thread {
            try {
                val dir = File(filesDir, MODEL_NAME)
                val flag = File(dir, "ready.flag")
                if (!flag.exists()) {
                    main.post { say("Downloading speech model. Please wait.") }
                    val zip = File(cacheDir, "model.zip")
                    URL(MODEL_URL).openStream().use { input ->
                        zip.outputStream().use { input.copyTo(it) }
                    }
                    val base = filesDir.canonicalPath
                    ZipInputStream(zip.inputStream()).use { zis ->
                        var e = zis.nextEntry
                        while (e != null) {
                            val out = File(filesDir, e.name)
                            if (!out.canonicalPath.startsWith(base)) throw SecurityException("bad zip")
                            if (e.isDirectory) out.mkdirs()
                            else { out.parentFile?.mkdirs(); out.outputStream().use { zis.copyTo(it) } }
                            e = zis.nextEntry
                        }
                    }
                    zip.delete()
                    flag.writeText("ok")
                }
                val m = Model(dir.absolutePath)
                main.post { model = m; say("Jarvis is ready"); main.postDelayed({ startWake() }, 1500) }
            } catch (e: Exception) {
                main.post { say("Model setup failed: ${e.message}") }
            }
        }.start()
    }

    private fun startWake() {
        val m = model ?: return
        try {
            woke = false
            val rec = Recognizer(m, 16000.0f, "[\"$WAKE\", \"[unk]\"]")
            val svc = SpeechService(rec, 16000.0f)
            speechService = svc
            svc.startListening(object : VoskListener {
                override fun onPartialResult(h: String?) { check(h) }
                override fun onResult(h: String?) { check(h) }
                override fun onFinalResult(h: String?) {}
                override fun onError(e: Exception?) {}
                override fun onTimeout() {}
            })
        } catch (e: Exception) { say("Listening failed: ${e.message}") }
    }

    private fun check(h: String?) {
        if (!woke && h != null && h.contains(WAKE)) {
            woke = true
            main.post { onWake() }
        }
    }

    private fun stopWake() {
        try { speechService?.shutdown() } catch (_: Exception) {}
        speechService = null
    }

    private fun onWake() {
        stopWake()
        tts.speak("Yes?", TextToSpeech.QUEUE_FLUSH, null, "yes")
        main.postDelayed({ listen() }, 900)
    }

    private fun listen() {
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : AndroidListener {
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

    private fun resume() { main.postDelayed({ startWake() }, 2000) }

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
        cm.setTorchMode(id, on)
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
        stopWake()
        recognizer?.destroy()
        tts.shutdown()
        super.onDestroy()
    }
}
