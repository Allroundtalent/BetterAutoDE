package com.simoneluconi.betterauto.voice

import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import android.net.Uri
import android.content.pm.PackageManager
import android.Manifest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

object GeminiVoice {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var apiJob: Job? = null
    private var followUpJob: Job? = null
    private data class Draft(val who: String, val body: String, val wa: String, val phoneDigits: String? = null)
    private var pendingWhatsAppRecipient: String? = null
    private var draft: Draft? = null
    private var followUpCount = 0
    private data class Turn(val role: String, val text: String)
    private val history = mutableListOf<Turn>()

    private val _statusText = MutableStateFlow("")
    private val statusClearScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main + kotlinx.coroutines.SupervisorJob())
    private var statusClearJob: kotlinx.coroutines.Job? = null

    private fun setStatus(value: String, autoClearMs: Long = 4000L) {
        _statusText.value = value
        statusClearJob?.cancel()
        if (value.isNotEmpty() && autoClearMs > 0L) {
            statusClearJob = statusClearScope.launch {
                kotlinx.coroutines.delay(autoClearMs)
                if (_statusText.value == value) {
                    setStatus("")
                }
            }
        }
    }
    val statusText: StateFlow<String> = _statusText

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening

    var apiKey: String = GeminiKeyVault.loadKey()
    var model: String = "gemini-3.8-flash"
    var followUpEnabled: Boolean = true
    var maxFollowUps: Int = 3
    fun confirmSend(context: Context) {
        val d = draft
        if (d == null) {
            setStatus("Kein Entwurf zum Senden vorhanden.")
            return
        }
        draft = null
        followUpJob?.cancel()
        val ok = runCatching {
            val num = waDigits(d.phoneDigits)
            val intent = if (!num.isNullOrBlank()) {
                Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$num?text=${Uri.encode(d.body)}")).apply {
                    setPackage(d.wa)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, d.body)
                    setPackage(d.wa)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
            true
        }.getOrDefault(false)
        val m = if (ok) "An ${d.who} übergeben." else "Fehler beim Öffnen von WhatsApp."
        setStatus(m)
        Speech.say(context, m)
    }

    fun cancelSend(context: Context) {
        draft = null
        followUpJob?.cancel()
        Speech.stop()
        val m = "Abgebrochen."
        setStatus(m)
        Speech.say(context, m)
    }

    fun clearHistory() { history.clear(); followUpCount = 0 }
    var wakeWordEnabled: Boolean = true
    val wakeWords = listOf(
        "hey jarvis", "ok jarvis", "jarvis",
        "hey bohne", "ok bohne", "bohne",
        "hey mokka", "ok mokka", "mokka",
        "hey auto", "ok auto",
        "hey gemini", "ok gemini",
        "hey assistent", "ok assistent"
    )
    private fun isAudioBusy(ctx: Context): Boolean {
        val np = com.simoneluconi.betterauto.media.NowPlaying.track.value?.playing == true
        val am = runCatching { (ctx.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)?.isMusicActive == true }.getOrDefault(false)
        return np || am
    }

    fun toggle(context: Context) {
        if (_isListening.value) stopListening() else startListening(context)
    }

    fun ensureWakeListening(context: Context) {
        if (wakeWordEnabled) {
            passiveWakeMode = true
            Handler(Looper.getMainLooper()).post {
                if (wakeWordEnabled && passiveWakeMode && !_isListening.value) {
                    startListeningInternal(context.applicationContext, requireWakeWord = true)
                }
            }
        }
    }
    private var passiveWakeMode = true
    private var pausedForVoice = false
    private var resumeJob: Job? = null
    private fun pauseMusicForVoice(ctx: Context? = null) {
        resumeJob?.cancel()
        val np = com.simoneluconi.betterauto.media.NowPlaying.track.value?.playing == true
        val am = ctx?.let { runCatching { (it.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager)?.isMusicActive == true }.getOrDefault(false) } ?: false
        if (np || am) {
            pausedForVoice = true
            runCatching { com.simoneluconi.betterauto.media.NowPlaying.pause() }
        }
    }
    private fun resumeMusicAfterVoice(delayMs: Long = 450L) {
        if (!pausedForVoice || _isListening.value || followUpJob?.isActive == true || apiJob?.isActive == true) return
        if (draft != null || pendingWhatsAppRecipient != null) return
        pausedForVoice = false
        resumeJob?.cancel()
        resumeJob = scope.launch { delay(delayMs); runCatching { com.simoneluconi.betterauto.media.NowPlaying.resume() } }
    }

    fun startListening(context: Context) = startListeningInternal(context.applicationContext, requireWakeWord = false)

    private fun startListeningInternal(appCtx: Context, requireWakeWord: Boolean = false) {
        var retryDone = false
        Speech.stop()
        followUpJob?.cancel()
        apiJob?.cancel()
                recognizer?.destroy()

        val rec = SpeechRecognizer.createSpeechRecognizer(appCtx)
        recognizer = rec
        if (!requireWakeWord) {
            _isListening.value = true
            setStatus("Höre zu...")
        } else {
            _isListening.value = false
        }

        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { _isListening.value = false }
            override fun onPartialResults(partialResults: Bundle?) {
                val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!text.isNullOrEmpty()) setStatus(text)
            }
            override fun onResults(results: Bundle?) {
                _isListening.value = false
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()
                if (!spoken.isNullOrEmpty()) {
                    val playing = isAudioBusy(appCtx); val hitWake = !playing && wakeWords.any { Regex("\\b" + Regex.escape(it) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(spoken) }; if (requireWakeWord && wakeWordEnabled && !hitWake) { setStatus(""); if (wakeWordEnabled && passiveWakeMode) scope.launch { delay(if (playing) 3500 else 1200); if (wakeWordEnabled && passiveWakeMode) Handler(Looper.getMainLooper()).post { startListeningInternal(appCtx, true) } }; return }
                    val hadWake = !playing && wakeWords.any { Regex("\\b" + Regex.escape(it) + "\\b", RegexOption.IGNORE_CASE).containsMatchIn(spoken) }; val clean = wakeWords.fold(spoken) { a, w -> a.replace(w, "", ignoreCase = true) }.trim(); if (requireWakeWord && wakeWordEnabled && hadWake && clean.isEmpty()) { pauseMusicForVoice(appCtx); setStatus("Ich höre..."); Speech.say(appCtx, "Ja?"); scope.launch { delay(1100); if (wakeWordEnabled) Handler(Looper.getMainLooper()).post { startListeningInternal(appCtx, false) } }; return }; val cmd = clean.ifEmpty { spoken }; if (requireWakeWord && wakeWordEnabled && hadWake) pauseMusicForVoice(appCtx)
                    setStatus(spoken)
                    if (!handleDirectCommand(appCtx, cmd)) askGemini(appCtx, cmd) else resumeMusicAfterVoice()
                } else {
                    setStatus("Nichts verstanden.")
                    resumeMusicAfterVoice()
                }
            }
            override fun onError(error: Int) {
                if (error == 11 && !retryDone) {
                    retryDone = true
                    val busy = isAudioBusy(appCtx)
                    if (!(wakeWordEnabled && passiveWakeMode && busy)) setStatus("Verbinde Spracherkennung neu...")
                    recognizer?.destroy()
                    recognizer = null
                    val keepWake = requireWakeWord
                    scope.launch {
                        delay(if (isAudioBusy(appCtx)) 3500L else 1500L)
                        if (wakeWordEnabled && (!keepWake || passiveWakeMode)) {
                            Handler(Looper.getMainLooper()).post { startListeningInternal(appCtx, requireWakeWord = keepWake) }
                        }
                    }
                    return
                }
                _isListening.value = false
                android.util.Log.w("GeminiVoice", "error=$error wake=$wakeWordEnabled passive=$passiveWakeMode")
                recognizer?.destroy()
                recognizer = null
                val playing = isAudioBusy(appCtx)
                setStatus(if (error == 7 || error == 6) (if (passiveWakeMode) "" else "Nichts verstanden.") else "Wake/Voice Fehler ($error)")
                resumeMusicAfterVoice()
                if (wakeWordEnabled && passiveWakeMode && requireWakeWord) scope.launch { delay(if (playing) 3500L else if (error == 8) 2000L else 1200L); if (wakeWordEnabled && passiveWakeMode) Handler(Looper.getMainLooper()).post { startListeningInternal(appCtx, requireWakeWord = true) } }
                
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "de-DE")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
        if (requireWakeWord && isAudioBusy(appCtx)) {
            recognizer?.destroy(); recognizer = null
            if (wakeWordEnabled && passiveWakeMode) scope.launch {
                while (wakeWordEnabled && passiveWakeMode && isAudioBusy(appCtx)) delay(2000L)
                if (wakeWordEnabled && passiveWakeMode) Handler(Looper.getMainLooper()).post { startListeningInternal(appCtx, true) }
            }
            return
        }
        rec.startListening(intent)
    }

    fun updatePreviewStatus(text: String) {
        setStatus(text)
    }

    fun setWakeWordEnabled(context: Context, enabled: Boolean) {
        wakeWordEnabled = enabled
        passiveWakeMode = enabled
        if (enabled) Handler(Looper.getMainLooper()).post { startListeningInternal(context.applicationContext, requireWakeWord = true) } else stopListening()
    }

    fun stopListening() {
        passiveWakeMode = false
        followUpJob?.cancel()
        _isListening.value = false
        recognizer?.stopListening()
        recognizer?.destroy()
        recognizer = null
        resumeMusicAfterVoice()
    }

    fun askGemini(context: Context, prompt: String) {
        val appCtx = context.applicationContext
        val key = apiKey.trim()
        if (key.isEmpty()) { setStatus("Kein Gemini API-Key gesetzt."); Speech.say(appCtx, "Kein Gemini API-Key gesetzt."); return }
        followUpJob?.cancel(); apiJob?.cancel(); setStatus("Denke nach...")
        val snap = buildRuntimeContext(appCtx)
        history.add(Turn("user", prompt)); while (history.size > 10) history.removeAt(0)
        apiJob = scope.launch {
            val raw = withContext(Dispatchers.IO) { requestGeminiHistory(key, model, history.toList(), snap) }
            val act = parseGeminiAction(raw)
            history.add(Turn("model", act.spoken.ifBlank { raw })); while (history.size > 10) history.removeAt(0)
            executeGeminiAction(appCtx, act, raw)
            resumeMusicAfterVoice()
        }
    }
    private suspend fun requestGeminiHistory(key: String, modelName: String, turns: List<Turn>, runtimeContext: String): String {
        val backoffs = longArrayOf(450L, 1000L, 1800L)
        for (attempt in 0..backoffs.size) { try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$key"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 15000
                readTimeout = 20000
            }
            val arr = JSONArray()
            turns.forEach { t -> arr.put(JSONObject().apply { put("role", t.role); put("parts", JSONArray().put(JSONObject().put("text", t.text))) }) }
            val sys = "Kurz im Auto. Antworte bevorzugt als reines JSON: {\"action\":\"reply|navigate|call|whatsapp_draft|reply_last|confirm_send|cancel|weather|calendar|repeat|stop\",\"spoken\":\"\",\"recipient\":\"\",\"query\":\"\",\"text\":\"\"}. $runtimeContext"
            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().apply { put("parts", JSONArray().put(JSONObject().put("text", sys))) })
                put("contents", arr)
            }.toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val raw = if (code in 200..299) conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() } else conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            conn.disconnect()
            if (code == 503 && attempt < backoffs.size) { setStatus("Gemini überlastet, Retry..."); delay(backoffs[attempt]); continue }
            if (code == 503) return "Gemini-Dienst gerade überlastet (503)."
            if (code !in 200..299) return "Gemini-Fehler ($code)"
            return JSONObject(raw).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")?.trim().orEmpty().ifEmpty { "Leere Antwort erhalten." }
        } catch (e: Exception) { if (attempt < backoffs.size && e.message?.contains("503") == true) { delay(backoffs[attempt]); continue }; return "Netzwerkfehler: ${e.message ?: "unbekannt"}" }
        }
        return "Gemini-Dienst gerade überlastet (503)."
    }

    private fun requestGeminiText(key: String, modelName: String, prompt: String): String {
        return try {
            val endpoint = "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent?key=$key"
            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                doOutput = true
                connectTimeout = 15000
                readTimeout = 20000
            }
            val body = JSONObject().apply {
                put("systemInstruction", JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", "Antworte kurz, klar und direkt für den Einsatz im Auto.")))
                })
                put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            }.toString()
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val raw = if (code in 200..299) {
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } else {
                conn.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            }
            conn.disconnect()
            if (code !in 200..299) return "Gemini-Fehler ($code)"
            val json = JSONObject(raw)
            val text = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")?.optJSONObject(0)?.optString("text")?.trim().orEmpty()
            text.ifEmpty { "Leere Antwort erhalten." }
        } catch (e: Exception) {
            "Netzwerkfehler: ${e.message ?: "unbekannt"}"
        }
    }

    private fun handleDirectCommand(context: Context, text: String): Boolean {
        setStatus("Dir: ${text.trim()}")
        val t = text.trim()
        pendingWhatsAppRecipient?.let { w ->
            pendingWhatsAppRecipient = null
            val wa = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg ->
                runCatching {
                    context.packageManager.getPackageInfo(pkg, 0)
                    true
                }.getOrDefault(false)
            }
            if (wa == null) {
                setStatus("WhatsApp nicht verfügbar.")
                return true
            }
            draft = Draft(w, t, wa, resolveWaDigits(context, w))
            setStatus("An $w: $t. Senden oder abbrechen?", autoClearMs = 0L)
            Speech.say(context, _statusText.value)
            return true
        }
        draft?.let { d ->
            if (t.matches(Regex("^(?:senden|absenden|ja|ok|jetzt senden|schick ab|abschicken)$", RegexOption.IGNORE_CASE))) {
                confirmSend(context)
                return true
            }
            if (t.matches(Regex("^(?:abbrechen|lassen|nein|stopp|verwerfen)$", RegexOption.IGNORE_CASE))) {
                cancelSend(context)
                return true
            }
        }

        if (t.matches(Regex("^(?:still|ruhe|stopp|stop|leise|halt|sei still)$", RegexOption.IGNORE_CASE))) {
            followUpJob?.cancel()
            apiJob?.cancel()
            Speech.stop()
            setStatus("Ruhe.")
            return true
        }

        if (t.matches(Regex("^(?:nochmal|wiederholen|wiederhol|erneut|sag das nochmal)$", RegexOption.IGNORE_CASE))) {
            val ok = Speech.repeatLast(context)
            val msg = if (ok) "Wiederhole letzte Ansage." else "Keine vorherige Ansage vorhanden."
            setStatus(msg)
            if (!ok) Speech.say(context, msg)
            return true
        }


        Regex("""^(?:schreib|schreibe|whatsapp|nachricht)\s+(?:eine\s+)?(?:whatsapp\s+|nachricht\s+)?an\s+(.+)$""", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            pendingWhatsAppRecipient = m.groupValues[1].trim().trimEnd('.', ',', '!', '?')
            val msg = "Was soll ich an ${pendingWhatsAppRecipient} schreiben?"
            setStatus(msg); Speech.say(context, msg)
            followUpJob?.cancel(); val appCtx = context.applicationContext
            followUpJob = scope.launch { delay(2200L); if (!_isListening.value && pendingWhatsAppRecipient != null) startListening(appCtx) }
            return true
        }
        Regex("""^(?:antworte|antworten)(?:\s+(?:ihm|ihr|zurück))?[:\s]+(.+)$""", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val body = m.groupValues[1].trim()
            val target = com.simoneluconi.betterauto.notifications.CarNotifications.lastReplyable.value
            val ok = target != null && body.isNotEmpty() && com.simoneluconi.betterauto.notifications.CarNotifications.reply(context, target, body)
            val msg = if (ok) "Antwort gesendet: $body" else "Keine Nachricht zum Antworten."
            setStatus(msg); Speech.say(context, msg); return true
        }
        Regex("""^(?:schreib|schreibe|whatsapp|nachricht)\s+(?:eine\s+)?(?:whatsapp\s+|nachricht\s+)?(?:an\s+)?(.+?)(?:\s*:\s*|\s*,\s*|\s+dass\s+)([^:]+)$""", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val who = m.groupValues[1].trim(); val body = m.groupValues[2].trim()
            val wa = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0); true }.getOrDefault(false) }
            if (body.isEmpty() || wa == null) { setStatus("Fehlt."); return true }
            draft = Draft(who, body, wa, resolveWaDigits(context, who))
            val msg = "An $who: $body. Senden oder abbrechen?"
            setStatus(msg, autoClearMs = 0L); Speech.say(context, msg)
            followUpJob?.cancel(); val appCtx = context.applicationContext
            followUpJob = scope.launch { delay(1800L); if (!_isListening.value && draft != null) startListening(appCtx) }
            return true
        }
        Regex("""^(?:schreib|schreibe|whatsapp|nachricht)\s+(?:an\s+)?(.+?)[:\s,]+(.+)$""", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val who = m.groupValues[1].trim(); val body = m.groupValues[2].trim()
            val wa = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { runCatching { context.packageManager.getPackageInfo(it, 0); true }.getOrDefault(false) }
            val ok = body.isNotEmpty() && wa != null && runCatching { context.startActivity(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body).setPackage(wa).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            val msg = if (ok) "WhatsApp an $who vorbereitet." else "WhatsApp nicht verfügbar."
            setStatus(msg); Speech.say(context, msg); return true
        }
        NAV_COMMAND_REGEX.find(t)?.let { m ->
            val dest = normalizeNavDestination(context, m.groupValues[1]).trimEnd('.', ',', '!', '?').trim()
            if (dest.isEmpty()) {
                val msg = if (m.groupValues[1].contains("arbeit", true) || m.groupValues[1].contains("hause", true)) "Keine Adresse für dieses Ziel hinterlegt." else "Kein Ziel erkannt."
                setStatus(msg); Speech.say(context, msg); return true
            }
            val ok = launchNavigation(context, dest)
            val msg = if (ok) "Navigation nach $dest wird gestartet." else "Navi-Start fehlgeschlagen."
            setStatus(msg); Speech.say(context, msg); return true
        }
        Regex("""^(?:ruf|rufe|anrufen|call)\s+(.+?)(?:\s+an)?$""", RegexOption.IGNORE_CASE).find(t)?.let { m ->
            val rawTarget = m.groupValues[1].trim()
            val cleanNumber = rawTarget.replace(Regex("""[\s\-/()]"""), "")
            val phoneNumber = if (cleanNumber.matches(Regex("^\\+?[0-9]{3,}$"))) cleanNumber
            else {
                if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                    val msg = "Kontaktberechtigung fehlt."; setStatus(msg); Speech.say(context, msg); return true
                }
                lookupPhoneNumber(context, rawTarget)
            }
            if (phoneNumber.isNullOrBlank()) { val msg = "Kein Kontakt für $rawTarget gefunden."; setStatus(msg); Speech.say(context, msg); return true }
            if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) {
                val msg = "Anrufberechtigung fehlt."; setStatus(msg); Speech.say(context, msg); return true
            }
            val ok = runCatching { context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$phoneNumber")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
            val msg = if (ok) "Rufe $rawTarget an." else "Anruf fehlgeschlagen."
            setStatus(msg); Speech.say(context, msg); return true
        }
        return false
    }

    private fun fetchWeatherSummary(context: Context): String {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? android.location.LocationManager
            val hasLoc = context.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED
            val loc = if (hasLoc && lm != null) {
                listOf(android.location.LocationManager.GPS_PROVIDER, android.location.LocationManager.NETWORK_PROVIDER)
                    .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
                    .maxByOrNull { it.time }
            } else null

            val lat = loc?.latitude ?: 50.0826
            val lon = loc?.longitude ?: 8.2400
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&timezone=auto"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
            }
            val raw = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            conn.disconnect()
            val current = JSONObject(raw).optJSONObject("current") ?: return "Wetterdaten nicht verfügbar."
            val temp = Math.round(current.optDouble("temperature_2m", Double.NaN))
            if (temp == Long.MIN_VALUE) return "Temperatur nicht verfügbar."
            val code = current.optInt("weather_code", -1)
            val desc = wmoToGerman(code)
            "Aktuell $temp Grad und $desc."
        } catch (_: Exception) {
            "Wetter konnte nicht geladen werden."
        }
    }

    private fun wmoToGerman(code: Int): String = when (code) {
        0 -> "klar"
        1, 2 -> "leicht bewölkt"
        3 -> "bewölkt"
        45, 48 -> "neblig"
        51, 53, 55, 56, 57 -> "Nieselregen"
        61, 63, 65, 66, 67 -> "Regen"
        71, 73, 75, 77 -> "Schneefall"
        80, 81, 82 -> "Regenschauer"
        85, 86 -> "Schneeschauer"
        95, 96, 99 -> "Gewitter"
        else -> "wechselhaft"
    }

    private suspend fun fetchNextEventSummary(context: Context): String {
        if (!com.simoneluconi.betterauto.home.CalendarEvents.canRead(context)) {
            return "Keine Kalenderberechtigung erteilt."
        }
        val now = System.currentTimeMillis()
        val horizon = now + 7L * 24L * 60L * 60L * 1000L
        val next = com.simoneluconi.betterauto.home.CalendarEvents.instances(context, now, horizon)
            .firstOrNull { it.end >= now }
            ?: return "Keine anstehenden Termine in den nächsten sieben Tagen."
        val title = next.title.ifBlank { "Termin" }
        val fmt = java.text.SimpleDateFormat("EEEE 'um' HH:mm 'Uhr'", java.util.Locale.GERMANY)
        return if (next.allDay) {
            "Nächster Termin: $title, ganztägig."
        } else {
            "Nächster Termin: $title, ${fmt.format(java.util.Date(next.begin))}."
        }
    }
    private fun lookupPhoneNumber(context: Context, nameQuery: String): String? = runCatching {
        context.contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER), "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$nameQuery%"), null)?.use { if (it.moveToFirst()) it.getString(0)?.trim() else null }
    }.getOrNull()


    private data class GeminiAction(val action: String = "reply", val spoken: String = "", val recipient: String = "", val query: String = "", val text: String = "")
    private fun waDigits(raw: String?): String? {
        val d = raw?.filter(Char::isDigit).orEmpty()
        return when { d.isEmpty() -> null; d.startsWith("00") -> d.drop(2); d.startsWith("0") -> "49" + d.drop(1); else -> d }
    }
    private fun resolveWaDigits(ctx: Context, who: String): String? {
        val t = who.trim()
        if (t.matches(Regex("^\\+?[0-9\\s\\-()/]{5,}$"))) return waDigits(t)
        if (ctx.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        return waDigits(lookupPhoneNumber(ctx, t))
    }
    private fun findWhatsAppPackage(context: Context): String? = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { pkg -> runCatching { context.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false) }
    private fun buildRuntimeContext(context: Context): String {
        val st = com.simoneluconi.betterauto.settings.LauncherSettings.get(context)
        val lr = com.simoneluconi.betterauto.notifications.CarNotifications.lastReplyable.value
        val rInfo = lr?.let { "${it.title} (${it.appLabel}):${it.messages.lastOrNull()?.text.orEmpty().take(120)}" } ?: "keine"
        return "Kontext: Zuhause=${st.homeAddress.value.orEmpty().ifBlank { "nein" }}; Arbeit=${st.workAddress.value.orEmpty().ifBlank { "nein" }}; LetzteAntwort=$rInfo; Entwurf=${draft?.let { "${it.who}:${it.body}" } ?: "nein"}; Empfaenger=${pendingWhatsAppRecipient ?: "nein"}; WA=${findWhatsAppPackage(context) != null}."
    }
    private fun parseGeminiAction(raw: String): GeminiAction {
        val c = raw.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val a = c.indexOf('{'); val b = c.lastIndexOf('}')
        if (a >= 0 && b > a) runCatching {
            val o = JSONObject(c.substring(a, b + 1))
            return GeminiAction(o.optString("action", "reply").trim().lowercase(Locale.ROOT).ifEmpty { "reply" }, o.optString("spoken", "").trim(), o.optString("recipient", "").trim(), o.optString("query", "").trim(), o.optString("text", "").trim())
        }
        return GeminiAction("reply", raw.trim())
    }

    private suspend fun executeGeminiAction(context: Context, act: GeminiAction, raw: String) {
        when (act.action) {
            "stop" -> { followUpJob?.cancel(); apiJob?.cancel(); Speech.stop(); setStatus(act.spoken.ifBlank { "Ruhe." }) }
            "repeat" -> { val ok = Speech.repeatLast(context); val m = if (ok) act.spoken.ifBlank { "Wiederhole." } else "Keine vorherige Ansage."; setStatus(m); if (!ok) Speech.say(context, m) }
            "confirm_send" -> { if (draft != null) confirmSend(context) else { val m = act.spoken.ifBlank { "Kein Entwurf." }; setStatus(m); Speech.say(context, m) } }
            "cancel" -> { pendingWhatsAppRecipient = null; if (draft != null) cancelSend(context) else { val m = act.spoken.ifBlank { "Abgebrochen." }; setStatus(m); Speech.say(context, m) } }
            "reply_last" -> {
                val body = act.text.ifBlank { act.query }.trim()
                val t = com.simoneluconi.betterauto.notifications.CarNotifications.lastReplyable.value
                val ok = t != null && body.isNotEmpty() && com.simoneluconi.betterauto.notifications.CarNotifications.reply(context, t, body)
                val m = if (ok) act.spoken.ifBlank { "Antwort gesendet." } else "Antwort nicht möglich."; setStatus(m); Speech.say(context, m)
            }
            "whatsapp_draft" -> {
                val w = act.recipient.trim(); val body = act.text.trim(); val wa = findWhatsAppPackage(context)
                if (wa == null) { setStatus("WhatsApp fehlt."); Speech.say(context, "WhatsApp fehlt."); return }
                if (w.isNotEmpty() && body.isEmpty()) { pendingWhatsAppRecipient = w; val m = act.spoken.ifBlank { "Was soll ich an $w schreiben?" }; setStatus(m, 0L); Speech.say(context, m); return }
                if (w.isEmpty() || body.isEmpty()) { val m = act.spoken.ifBlank { "Empfänger oder Text fehlt." }; setStatus(m); Speech.say(context, m); return }
                draft = Draft(w, body, wa, resolveWaDigits(context, w)); val m = act.spoken.ifBlank { "An $w: $body. Senden oder abbrechen?" }; setStatus(m, 0L); Speech.say(context, m)
            }
            "navigate" -> {
                val dest = normalizeNavDestination(context, act.query.ifBlank { act.text }).trimEnd('.', ',', '!', '?').trim()
                if (dest.isEmpty()) { val m = act.spoken.ifBlank { "Kein Ziel erkannt." }; setStatus(m); Speech.say(context, m); return }
                val ok = launchNavigation(context, dest)
                val m = if (ok) act.spoken.ifBlank { "Navigation nach $dest wird gestartet." } else "Navi-Start fehlgeschlagen."; setStatus(m); Speech.say(context, m)
            }
            "call" -> {
                val target = act.recipient.ifBlank { act.query }.trim()
                val clean = target.replace(Regex("""^\+?[0-9]{3,}$"""), "")
                val num = if (clean.matches(Regex("""^\+?[0-9]{3,}$"""))) clean else {
                    if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) { setStatus("Kontaktberechtigung fehlt."); Speech.say(context, "Kontaktberechtigung fehlt."); return }
                    lookupPhoneNumber(context, target)
                }
                if (num.isNullOrBlank()) { val m = act.spoken.ifBlank { "Kein Kontakt für $target." }; setStatus(m); Speech.say(context, m); return }
                if (context.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) { setStatus("Anrufberechtigung fehlt."); Speech.say(context, "Anrufberechtigung fehlt."); return }
                val ok = runCatching { context.startActivity(Intent(Intent.ACTION_CALL, Uri.parse("tel:$num")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
                val m = if (ok) act.spoken.ifBlank { "Rufe $target an." } else "Anruf fehlgeschlagen."; setStatus(m); Speech.say(context, m)
            }
            "weather" -> { val sum = withContext(Dispatchers.IO) { fetchWeatherSummary(context) }; val m = if (act.spoken.isNotBlank()) "${act.spoken} $sum" else sum; setStatus(m); Speech.say(context, m) }
            "calendar" -> { val sum = fetchNextEventSummary(context); val m = if (act.spoken.isNotBlank()) "${act.spoken} $sum" else sum; setStatus(m); Speech.say(context, m) }
            else -> { val r = act.spoken.ifBlank { raw }.trim(); setStatus(r); Speech.say(context, r) }
        }
    }

private fun launchNavigation(context: Context, dest: String): Boolean {
    val pref = com.simoneluconi.betterauto.settings.LauncherSettings.get(context).preferredNavPackage.value?.trim()?.takeIf { it.isNotEmpty() }
    val u1 = if (pref == "com.google.android.apps.maps") Uri.parse("google.navigation:q=" + Uri.encode(dest)) else Uri.parse("geo:0,0?q=" + Uri.encode(dest))
    val u2 = Uri.parse("geo:0,0?q=" + Uri.encode(dest))
    if (pref != null) {
        if (runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u1).setPackage(pref).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)) return true
        if (u1 != u2 && runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u2).setPackage(pref).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)) return true
        if (runCatching { com.simoneluconi.betterauto.projection.PhoneAppDisplay.open(pref); true }.getOrDefault(false)) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u2).setPackage(pref).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return true
        }
    }
    return runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false) || runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, u2).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true }.getOrDefault(false)
}

private val NAV_COMMAND_REGEX = Regex("""^(?:(?:bitte|mal|jetzt)\s+)*(?:navigiere|navigieren|navigier|route|bring mich|fahr|fahren|fahre)(?:\s+(?:nach|zu|zum|zur))?\s+(.+)$""", RegexOption.IGNORE_CASE)
private val NAV_FILLER_REGEX = Regex("""^(?:bitte|mal)\s+|\s+(?:bitte|mal)$""", RegexOption.IGNORE_CASE)

private fun normalizeNavDestination(context: Context, raw: String): String {
    val cleaned = raw.replace(NAV_FILLER_REGEX, "").trim().trimEnd('.', ',', '!', '?')
    val settings = com.simoneluconi.betterauto.settings.LauncherSettings.get(context)
    return when (cleaned.lowercase().removePrefix("der ").removePrefix("die ").removePrefix("das ")) {
        "arbeit" -> settings.workAddress.value.orEmpty()
        "zuhause", "hause" -> settings.homeAddress.value.orEmpty()
        else -> cleaned
    }
}
}
