package com.mishti.cat

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.net.Uri
import android.os.*
import android.provider.AlarmClock
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.WindowManager
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.*

class AssistantService : Service() {
    private val ui = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var cat: CatView? = null
    private var sr: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var active = false
    private var busy = false
    private var running = true
    private val history = ArrayList<String>()
    private val prefs by lazy { getSharedPreferences("mishti", MODE_PRIVATE) }
    private val wake = listOf("hey cat", "hello cat", "hi cat", "hey kat", "hey mishti", "hello mishti", "హే క్యాట్", "హలో క్యాట్")
    private val bye = listOf("bye", "goodbye", "go to home", "go home", "బై")

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        val ch = "mishti"
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(ch, "Mishti", NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, ch).setContentTitle("Mishti is listening")
            .setContentText("Say: hey cat").setSmallIcon(android.R.drawable.ic_btn_speak_now).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        else startForeground(1, n)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        if (tts == null) tts = TextToSpeech(this) { tts?.setPitch(1.25f) }
        running = true
        listen()
        return START_STICKY
    }

    private fun lang() = if (prefs.getBoolean("te", false)) "te-IN" else "en-IN"
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- listening ----------
    private fun listen() {
        if (!running || busy) return
        ui.post {
            sr?.destroy()
            sr = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onResults(r: Bundle) {
                        heard(r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "")
                    }
                    override fun onError(e: Int) {
                        ui.postDelayed({ listen() }, if (e == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1500 else 300)
                    }
                    override fun onReadyForSpeech(p: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(v: Float) {}
                    override fun onBufferReceived(b: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(p: Bundle?) {}
                    override fun onEvent(t: Int, p: Bundle?) {}
                })
                startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang())
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                })
            }
        }
    }

    private fun heard(text: String) {
        val t = text.lowercase(Locale.ROOT)
        if (!active) {
            if (wake.any { t.contains(it) }) { show(); say("Meow! Yes?") } else listen()
            return
        }
        if (t.isBlank()) { listen(); return }
        if (bye.any { t.contains(it) }) { say("Bye bye!") { hide() }; return }
        think(text)
    }

    // ---------- cat on screen ----------
    private fun show() {
        if (cat != null) return
        val v = CatView(this)
        val p = WindowManager.LayoutParams(
            dp(130), dp(130), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.BOTTOM or Gravity.END
        p.x = dp(12); p.y = dp(120)   // fixed place: bottom right
        wm.addView(v, p)
        cat = v; active = true
    }

    private fun hide() {
        cat?.let { try { wm.removeView(it) } catch (e: Exception) {} }
        cat = null; active = false; listen()
    }

    // ---------- talking ----------
    private fun say(text: String, after: (() -> Unit)? = null) {
        busy = true
        cat?.state = CatView.TALKING
        val te = text.any { it in '\u0C00'..'\u0C7F' }
        tts?.language = if (te) Locale("te", "IN") else Locale("en", "IN")
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) {}
            override fun onError(id: String?) { done(after) }
            override fun onDone(id: String?) { done(after) }
        })
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "m")
    }

    private fun done(after: (() -> Unit)?) = ui.post {
        busy = false
        cat?.state = CatView.IDLE
        if (after != null) after() else listen()
    }

    // ---------- thinking (Gemini / Groq / Claude) ----------
    private fun think(text: String) {
        busy = true
        cat?.state = CatView.THINKING
        history.add("User: $text")
        while (history.size > 8) history.removeAt(0)
        Thread {
            val raw = try { askAI() } catch (e: Exception) {
                """{"say":"Sorry, I could not think. Check my key and the internet."}"""
            }
            ui.post { reply(raw) }
        }.start()
    }

    private fun system() = """You are Mishti, a playful pet cat and the user's phone assistant. Reply in the user's language (English or Telugu).
Output ONLY JSON: {"say":"1-2 short spoken sentences, no emojis","action":null or one of
{"type":"open_app","name":"app name"} {"type":"call","number":"digits"} {"type":"alarm","hour":0-23,"minute":0-59,"label":""}
{"type":"timer","seconds":60} {"type":"url","url":"https://..."} {"type":"search","query":"..."}
{"type":"whatsapp","number":"digits with country code","text":"..."}}.
Use an action only when asked. Never invent phone numbers; ask instead. Now: ${Date()}"""

    // Free models. If a model name stops working, change it here (see aistudio.google.com / console.groq.com).
    private val geminiModel = "gemini-3.5-flash-lite"
    private val groqModel = "llama-3.3-70b-versatile"

    // Key starting with AIza = Gemini, gsk_ = Groq, sk-ant = Claude
    private fun askAI(): String {
        val key = prefs.getString("key", "")!!.trim()
        val prompt = history.joinToString("\n") + "\nReply with the JSON only."
        val url: String
        val body: JSONObject
        val headers = HashMap<String, String>()
        when {
            key.startsWith("AIza") -> {
                url = "https://generativelanguage.googleapis.com/v1beta/models/$geminiModel:generateContent"
                headers["x-goog-api-key"] = key
                body = JSONObject()
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system()))))
                    .put("contents", JSONArray().put(JSONObject().put("role", "user")
                        .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                    .put("generationConfig", JSONObject().put("responseMimeType", "application/json"))
            }
            key.startsWith("gsk_") -> {
                url = "https://api.groq.com/openai/v1/chat/completions"
                headers["Authorization"] = "Bearer $key"
                body = JSONObject().put("model", groqModel).put("max_tokens", 300)
                    .put("response_format", JSONObject().put("type", "json_object"))
                    .put("messages", JSONArray()
                        .put(JSONObject().put("role", "system").put("content", system()))
                        .put(JSONObject().put("role", "user").put("content", prompt)))
            }
            else -> {
                url = "https://api.anthropic.com/v1/messages"
                headers["x-api-key"] = key
                headers["anthropic-version"] = "2023-06-01"
                body = JSONObject().put("model", "claude-haiku-5-5").put("max_tokens", 300).put("system", system())
                    .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            }
        }
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 15000; c.readTimeout = 30000
        c.setRequestProperty("content-type", "application/json")
        headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
        c.outputStream.use { it.write(body.toString().toByteArray()) }
        val txt = (if (c.responseCode in 200..299) c.inputStream else c.errorStream).bufferedReader().readText()
        val j = JSONObject(txt)
        return when {
            key.startsWith("AIza") -> {
                val parts = j.getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                (0 until parts.length()).joinToString("") { parts.getJSONObject(it).optString("text", "") }
            }
            key.startsWith("gsk_") -> j.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            else -> j.getJSONArray("content").getJSONObject(0).getString("text")
        }
    }

    private fun reply(raw: String) {
        var s = raw; var a: JSONObject? = null
        try {
            val j = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
            s = j.optString("say", ""); a = j.optJSONObject("action")
        } catch (e: Exception) {}
        history.add("Mishti: $s")
        a?.let { act(it) }
        say(if (s.isBlank()) "Done!" else s)
    }

    // ---------- doing things ----------
    private fun go(i: Intent) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { startActivity(i) } catch (e: Exception) {}
    }

    private fun act(a: JSONObject) {
        when (a.optString("type")) {
            "open_app" -> {
                val n = a.optString("name").lowercase(); val pm = packageManager
                val l = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                l.firstOrNull { it.loadLabel(pm).toString().lowercase().contains(n) }?.let {
                    pm.getLaunchIntentForPackage(it.activityInfo.packageName)?.let { i -> go(i) }
                }
            }
            "call" -> go(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + a.optString("number").filter { it.isDigit() || it == '+' })))
            "alarm" -> go(Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, a.optInt("hour"))
                .putExtra(AlarmClock.EXTRA_MINUTES, a.optInt("minute")).putExtra(AlarmClock.EXTRA_MESSAGE, a.optString("label"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "timer" -> go(Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, a.optInt("seconds"))
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
            "url" -> if (a.optString("url").startsWith("https://")) go(Intent(Intent.ACTION_VIEW, Uri.parse(a.optString("url"))))
            "search" -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(a.optString("query")))))
            "whatsapp" -> go(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + a.optString("number").filter { it.isDigit() } +
                "?text=" + Uri.encode(a.optString("text")))))
        }
    }

    override fun onDestroy() {
        running = false
        hide(); sr?.destroy(); tts?.shutdown()
        super.onDestroy()
    }
}
