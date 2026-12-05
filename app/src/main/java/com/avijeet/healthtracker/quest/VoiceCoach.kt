package com.avijeet.healthtracker.quest

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.util.Log
import java.util.Locale

/**
 * Announces cues so the user doesn't need to look at the panel (during floor exercises they can't).
 * Uses text-to-speech when the headset has an engine, and beeps either way.
 */
class VoiceCoach(context: Context) {
  private var tts: TextToSpeech? = null
  private var ttsReady = false
  private val tones: ToneGenerator? =
      try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 90)
      } catch (e: RuntimeException) {
        Log.w(TAG, "No tone generator", e)
        null
      }

  init {
    tts =
        TextToSpeech(context.applicationContext) { status ->
          ttsReady = status == TextToSpeech.SUCCESS
          if (ttsReady) {
            tts?.language = Locale.getDefault()
            tts?.setSpeechRate(1.05f)
          } else {
            Log.i(TAG, "No text-to-speech engine; using beeps only")
          }
        }
  }

  fun announce(cue: Cue) {
    when (cue) {
      is Cue.GetReady -> say(CoachLines.getReady(cue.first))
      is Cue.StartWork -> {
        beep(ToneGenerator.TONE_PROP_BEEP2, 400)
        say(CoachLines.startWork(cue.exercise, cue.seconds, cue.isLast))
      }
      is Cue.StartRest -> {
        beep(ToneGenerator.TONE_PROP_ACK, 300)
        say(CoachLines.startRest(cue.next, cue.seconds))
      }
      Cue.Halfway -> say(CoachLines.halfway())
      is Cue.Countdown -> beep(ToneGenerator.TONE_PROP_BEEP, 150)
      Cue.Finished -> {
        beep(ToneGenerator.TONE_CDMA_CONFIRM, 600)
        say(CoachLines.finished())
      }
    }
  }

  fun say(text: String) {
    if (ttsReady) tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, text.hashCode().toString())
  }

  private fun beep(tone: Int, durationMs: Int) {
    tones?.startTone(tone, durationMs)
  }

  fun release() {
    tts?.shutdown()
    tts = null
    tones?.release()
  }

  private companion object {
    const val TAG = "VoiceCoach"
  }
}
