package com.simoneluconi.betterauto.voice

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class VoiceTriggerReceiver : BroadcastReceiver() {
override fun onReceive(context: Context, intent: Intent?) {
    if (intent?.action == ACTION_START_VOICE) {
        GeminiVoice.startListening(context.applicationContext)
    }
}

companion object {
    const val ACTION_START_VOICE = "com.simoneluconi.betterauto.action.START_VOICE"
}
}
