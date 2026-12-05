package com.avijeet.healthtracker.quest

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale

/**
 * Announces cues so the user doesn't need to look at the panel (during floor exercises they can't).
 * Beeps either way, and speaks with clips recorded ahead of time (assets/voice/, one per sentence,
 * made by tools/generate_voice.py): Quest's own text-to-speech is switched off by Meta ("TTS
 * disabled by MobileConfig"). A line with a missing clip falls back to the system engine, which
 * works on other Android devices.
 *
 * The system engine loads its voice lazily and can fail the first requests, so the coach warms it
 * up silently at start, keeps retrying until it has spoken once, and repeats a line that failed.
 */
class VoiceCoach(context: Context) {
  private val assets: AssetManager = context.applicationContext.assets
  /** Clip files bundled in assets/voice/. */
  private val clips: Set<String> =
      runCatching { assets.list(VOICE_DIR)?.toSet() }.getOrNull().orEmpty()
  private var player: MediaPlayer? = null
  /** Clips still to play for the current line. */
  private val queue = ArrayDeque<String>()

  private var tts: TextToSpeech? = null
  @Volatile private var ttsReady = false
  /** True once the engine has finished one utterance: it works. */
  @Volatile private var engineWarm = false
  private val handler = Handler(Looper.getMainLooper())
  private var warmUpTries = 0
  /** The latest line, so a failed one can be said again (an older failed line is dropped). */
  @Volatile private var pending: Pending? = null

  private class Pending(val id: String, val text: String, var retries: Int = 0)

  private val tones: ToneGenerator? =
      try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 90)
      } catch (e: RuntimeException) {
        Log.w(TAG, "No tone generator", e)
        null
      }

  init {
    Log.i(TAG, "${clips.size} voice clips bundled")
    // With clips bundled the system engine is never needed (and on Quest it is switched off).
    if (clips.isEmpty()) startTextToSpeech(context)
  }

  private fun startTextToSpeech(context: Context) {
    tts =
        TextToSpeech(context.applicationContext) { status ->
          ttsReady = status == TextToSpeech.SUCCESS
          Log.i(TAG, "TTS init status=$status engine=${tts?.defaultEngine}")
          if (ttsReady) {
            val lang = tts?.setLanguage(Locale.US)
            Log.i(TAG, "TTS language result=$lang voices=${runCatching { tts?.voices?.size }.getOrNull()}")
            tts?.setSpeechRate(1.05f)
            tts?.setOnUtteranceProgressListener(listener)
            warmUp()
          } else {
            Log.w(TAG, "No text-to-speech engine; using beeps only")
          }
        }
  }

  private val listener =
      object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String) {
          Log.i(TAG, "TTS speaking $utteranceId")
        }

        override fun onDone(utteranceId: String) {
          if (!engineWarm) Log.i(TAG, "TTS engine works (first utterance done: $utteranceId)")
          engineWarm = true
          if (pending?.id == utteranceId) pending = null
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String) = onError(utteranceId, -1)

        override fun onError(utteranceId: String, errorCode: Int) {
          Log.w(TAG, "TTS error $errorCode for $utteranceId")
          if (utteranceId.startsWith(WARM_UP)) {
            handler.postDelayed({ warmUp() }, WARM_UP_RETRY_MS)
            return
          }
          val p = pending
          if (p != null && p.id == utteranceId && p.retries < MAX_RETRIES) {
            p.retries++
            handler.postDelayed({ if (pending === p) speakNow(p) }, RETRY_DELAY_MS)
          }
        }
      }

  /** A silent utterance that makes the engine load its voice before the first real line. */
  private fun warmUp() {
    if (engineWarm || warmUpTries >= MAX_WARM_UPS) return
    warmUpTries++
    val params = Bundle().apply { putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 0f) }
    tts?.speak("Ready.", TextToSpeech.QUEUE_ADD, params, "$WARM_UP-$warmUpTries")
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

  /** Says [text], cutting off whatever is being said. */
  fun say(text: String) {
    stopClips()
    val names = CoachLines.sentences(text).map(CoachLines::clipName)
    if (names.isNotEmpty() && names.all { it in clips }) {
      queue.addAll(names)
      playNext()
      return
    }
    Log.w(TAG, "No recorded clip for \"$text\"; trying text-to-speech")
    if (!ttsReady) return
    val p = Pending("line-${System.nanoTime()}", text)
    pending = p
    speakNow(p)
  }

  private fun speakNow(p: Pending) {
    val result = tts?.speak(p.text, TextToSpeech.QUEUE_FLUSH, null, p.id)
    if (result != TextToSpeech.SUCCESS) Log.w(TAG, "TTS speak() returned $result for ${p.id}")
  }

  private fun playNext() {
    val name = queue.removeFirstOrNull() ?: return
    val p = player ?: newPlayer().also { player = it }
    try {
      p.reset()
      assets.openFd("$VOICE_DIR/$name").use { fd ->
        p.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
      }
      p.prepare()
      p.start()
    } catch (e: Exception) {
      Log.w(TAG, "Could not play $name", e)
      queue.clear()
    }
  }

  private fun newPlayer() =
      MediaPlayer().apply {
        setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build())
        // A short breath between sentences, like a person talking.
        setOnCompletionListener { handler.postDelayed(::playNext, CLIPS, SENTENCE_GAP_MS) }
      }

  private fun stopClips() {
    queue.clear()
    handler.removeCallbacksAndMessages(CLIPS)
    runCatching { player?.takeIf { it.isPlaying }?.stop() }
  }

  private fun beep(tone: Int, durationMs: Int) {
    tones?.startTone(tone, durationMs)
  }

  fun release() {
    stopClips()
    handler.removeCallbacksAndMessages(null)
    player?.release()
    player = null
    tts?.shutdown()
    tts = null
    tones?.release()
  }

  private companion object {
    const val TAG = "VoiceCoach"
    const val VOICE_DIR = "voice"
    /** Tags the clip callbacks on [handler], so stopping a line leaves the TTS retries alone. */
    val CLIPS = Any()
    const val SENTENCE_GAP_MS = 120L
    const val WARM_UP = "warm-up"
    const val MAX_WARM_UPS = 20
    const val WARM_UP_RETRY_MS = 3_000L
    const val MAX_RETRIES = 3
    const val RETRY_DELAY_MS = 1_500L
  }
}
