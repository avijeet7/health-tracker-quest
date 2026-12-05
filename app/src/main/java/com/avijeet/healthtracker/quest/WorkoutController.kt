package com.avijeet.healthtracker.quest

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** What the panel shows. */
sealed interface Screen {
  /** Pick a workout (and a trainer). */
  data object Home : Screen

  /**
   * Before starting: the workout's exercises, each of which can be left out ([included] holds the
   * indexes of the kept steps). [previewIndex] is the exercise the trainer is demonstrating.
   */
  data class Setup(val workout: Workout, val included: Set<Int>, val previewIndex: Int? = null) :
      Screen {
    /** The workout with only the included exercises. */
    fun chosen(): Workout = workout.copy(steps = workout.steps.filterIndexed { i, _ -> i in included })
  }

  data class Running(val workout: Workout, val state: SessionState) : Screen
}

/** Drives a [WorkoutSession] in real time and sends its cues to the [VoiceCoach]. */
class WorkoutController(
    private val scope: CoroutineScope,
    private val coach: VoiceCoach,
) {
  private val _screen = MutableStateFlow<Screen>(Screen.Home)
  val screen: StateFlow<Screen> = _screen.asStateFlow()

  private var session: WorkoutSession? = null
  private var ticker: Job? = null

  /** Opens the setup screen for [workout], all exercises included. */
  fun choose(workout: Workout) {
    stop()
    _screen.value = Screen.Setup(workout, workout.steps.indices.toSet())
  }

  /** Leaves an exercise out or puts it back; at least one always stays. */
  fun toggleExercise(index: Int) {
    val s = _screen.value as? Screen.Setup ?: return
    val included = if (index in s.included) s.included - index else s.included + index
    if (included.isNotEmpty()) _screen.value = s.copy(included = included)
  }

  /** Has the trainer demonstrate an exercise; the same one again stops it. */
  fun preview(index: Int) {
    val s = _screen.value as? Screen.Setup ?: return
    _screen.value = s.copy(previewIndex = if (s.previewIndex == index) null else index)
  }

  /** Starts the workout set up on the setup screen. */
  fun startChosen() {
    val s = _screen.value as? Screen.Setup ?: return
    start(s.chosen())
  }

  fun start(workout: Workout) {
    stop()
    val s = WorkoutSession(workout)
    session = s
    s.start().forEach(coach::announce)
    publish()
    ticker =
        scope.launch {
          var last = SystemClock.elapsedRealtime()
          while (isActive) {
            delay(TICK_MS)
            val now = SystemClock.elapsedRealtime()
            s.advance(now - last).forEach(coach::announce)
            last = now
            publish()
            if (s.state.phase == Phase.Done) break
          }
        }
  }

  fun togglePause() {
    val s = session ?: return
    if (s.state.paused) {
      s.resume()
      coach.say(CoachLines.resume())
    } else {
      s.pause()
      coach.say(CoachLines.paused())
    }
    publish()
  }

  /** Pauses without speaking, e.g. when the headset is taken off. */
  fun pauseQuietly() {
    session?.pause()
    publish()
  }

  fun skip() {
    session?.skip()?.forEach(coach::announce)
    publish()
  }

  fun previous() {
    session?.previous()?.forEach(coach::announce)
    publish()
  }

  /** Ends the workout and returns to the workout list. */
  fun stop() {
    ticker?.cancel()
    ticker = null
    session = null
    _screen.value = Screen.Home
  }

  private fun publish() {
    val s = session ?: return
    _screen.value = Screen.Running(s.workout, s.state)
  }

  private companion object {
    const val TICK_MS = 100L
  }
}
