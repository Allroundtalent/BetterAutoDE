package com.simoneluconi.betterauto.voice

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaPlayer
import com.simoneluconi.betterauto.R
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.simoneluconi.betterauto.EventLog
import com.simoneluconi.betterauto.settings.AppLocales
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin

/**
 * Spoken replies and the listening chime. Both play as media, the kind of sound that goes to the car
 * with the music, so the driver hears them from the car's speakers.
 */
object Speech {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var pending: String? = null
    private var lastSpoken: String? = null

    private val Media = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    fun say(context: Context, text: String) {
        if (text.isNotBlank()) lastSpoken = text
        val wasPlaying = com.simoneluconi.betterauto.media.NowPlaying.track.value?.playing == true
        if (wasPlaying && text.isNotBlank()) {
            runCatching { com.simoneluconi.betterauto.media.NowPlaying.pause() }
            val resumeDelayMs = (text.length * 65L).coerceIn(1200L, 6000L)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (!com.simoneluconi.betterauto.voice.GeminiVoice.isListening.value && com.simoneluconi.betterauto.media.NowPlaying.track.value?.playing != true) {
                    runCatching { com.simoneluconi.betterauto.media.NowPlaying.resume() }
                }
            }, resumeDelayMs)
        }
        val engine = tts
        if (engine != null && ready) {
            // The voice language may have been changed since the engine started
            AppLocales.voice(context).let { if (engine.voice?.locale != it) engine.language = it }
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "reply")
            return
        }
        pending = text
        if (engine != null) return
        tts = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            val t = tts ?: return@TextToSpeech
            if (!ready) {
                EventLog.log("Voice: text-to-speech unavailable ($status)")
                return@TextToSpeech
            }
            t.setAudioAttributes(Media)
            t.language = AppLocales.voice(context)
            pending?.let { t.speak(it, TextToSpeech.QUEUE_FLUSH, Bundle(), "reply") }
            pending = null
        }
    }

    fun stop() {
        tts?.stop()
    }

    fun repeatLast(context: Context): Boolean {
        val prev = lastSpoken?.takeIf { it.isNotBlank() } ?: return false
        say(context, prev)
        return true
    }

    /** The car is gone: the speech engine is let go (its own process stays up while bound) and comes back on the next reply. */
    fun release() {
        tts?.shutdown()
        tts = null
        ready = false
        pending = null
    }

    /** Two short rising tones: listening starts. */
    fun chime() = tones(listOf(660.0, 990.0))

    /** One short low tone: nothing understood, or cancelled. */
    fun cancelTone() = tones(listOf(440.0))

    fun playStartup(context: Context) {
        fun startPlayer(appCtx: Context) {
            runCatching {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val wasPlaying = com.simoneluconi.betterauto.media.NowPlaying.track.value?.playing == true
                if (wasPlaying) { runCatching { com.simoneluconi.betterauto.media.NowPlaying.pause() }; Thread.sleep(450) }
                val am = appCtx.getSystemService(AudioManager::class.java)
                val focusReq = android.media.AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .build()
                runCatching { am?.requestAudioFocus(focusReq) }
                val mp = MediaPlayer.create(appCtx, R.raw.startup, attrs, 0)
                mp?.setOnCompletionListener {
                    runCatching { am?.abandonAudioFocusRequest(focusReq) }
                    it.release()
                }
                mp?.setOnErrorListener { player, _, _ ->
                    player.release()
                    true
                }
                mp?.start()
            }
        }
        fun schedule(remainingTries: Int) {
            Handler(Looper.getMainLooper()).postDelayed({
                val appCtx = context.applicationContext
                if (tts?.isSpeaking == true && remainingTries > 0) {
                    schedule(remainingTries - 1)
                } else {
                    startPlayer(appCtx)
                }
            }, 600L)
        }
        schedule(2)
    }

    private fun tones(frequencies: List<Double>) {
        val rate = 48_000
        val each = rate * 90 / 1000
        val samples = ShortArray(each * frequencies.size)
        frequencies.forEachIndexed { n, f ->
            for (i in 0 until each) {
                // Short fade in and out, no clicks
                val envelope = minOf(1.0, i / 480.0, (each - i) / 480.0)
                samples[n * each + i] = (sin(2 * PI * f * i / rate) * envelope * 0.35 * Short.MAX_VALUE).toInt().toShort()
            }
        }
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(samples.size * 2)
                .build()
            track.write(samples, 0, samples.size)
            track.setNotificationMarkerPosition(samples.size)
            track.setPlaybackPositionUpdateListener(object : AudioTrack.OnPlaybackPositionUpdateListener {
                override fun onMarkerReached(t: AudioTrack) = t.release()
                override fun onPeriodicNotification(t: AudioTrack) = Unit
            })
            track.play()
        }.onFailure { EventLog.log("Voice: chime failed: $it") }
    }
}
