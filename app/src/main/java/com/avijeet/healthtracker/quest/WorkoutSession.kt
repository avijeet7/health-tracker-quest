package com.avijeet.healthtracker.quest

/** Where a session is: a get-ready countdown, an exercise, a rest, or finished. */
enum class Phase {
  GetReady,
  Work,
  Rest,
  Done,
}

/** Something the coach should announce. */
sealed interface Cue {
  data class GetReady(val first: Exercise) : Cue

  data class StartWork(val exercise: Exercise) : Cue

  data class StartRest(val next: Exercise) : Cue

  /** The last seconds of a phase: 3, 2, 1. */
  data class Countdown(val secondsLeft: Int) : Cue

  data object Finished : Cue
}

data class SessionState(
    val phase: Phase,
    /** Index of the current step, or of the next one during GetReady and Rest. */
    val stepIndex: Int,
    val remainingMs: Long,
    val phaseDurationMs: Long,
    val paused: Boolean,
)

/**
 * The workout timer. Pure logic with no Android dependencies: the caller feeds elapsed time with
 * [advance] and acts on the returned [Cue]s.
 */
class WorkoutSession(
    val workout: Workout,
    private val getReadyMs: Long = 5_000,
) {
  init {
    require(workout.steps.isNotEmpty()) { "A workout needs at least one exercise" }
  }

  var state: SessionState =
      SessionState(Phase.GetReady, 0, getReadyMs, getReadyMs, paused = false)
    private set

  /** Cues for the very start of the session. */
  fun start(): List<Cue> = listOf(Cue.GetReady(workout.steps.first().exercise))

  fun pause() {
    if (state.phase != Phase.Done) state = state.copy(paused = true)
  }

  fun resume() {
    state = state.copy(paused = false)
  }

  /** Moves on by [elapsedMs] of real time, possibly across several phases. */
  fun advance(elapsedMs: Long): List<Cue> {
    if (state.paused || state.phase == Phase.Done || elapsedMs <= 0) return emptyList()
    val cues = mutableListOf<Cue>()
    var left = elapsedMs
    while (left > 0 && state.phase != Phase.Done) {
      val before = state.remainingMs
      val after = before - left
      if (after > 0) {
        cues += countdownCues(before, after)
        state = state.copy(remainingMs = after)
        left = 0
      } else {
        cues += countdownCues(before, 0)
        left = -after
        cues += nextPhase()
      }
    }
    return cues
  }

  /** Ends the current phase now (an exercise, a rest or the get-ready countdown). */
  fun skip(): List<Cue> = if (state.phase == Phase.Done) emptyList() else nextPhase()

  private fun nextPhase(): List<Cue> {
    val steps = workout.steps
    val i = state.stepIndex
    return when (state.phase) {
      Phase.GetReady,
      Phase.Rest -> enterWork(i)
      Phase.Work -> {
        val hasNext = i + 1 < steps.size
        val restMs = steps[i].restSeconds * 1_000L
        when {
          !hasNext -> {
            state = state.copy(phase = Phase.Done, remainingMs = 0, phaseDurationMs = 0)
            listOf(Cue.Finished)
          }
          restMs > 0 -> {
            state = state.copy(phase = Phase.Rest, stepIndex = i + 1, remainingMs = restMs, phaseDurationMs = restMs)
            listOf(Cue.StartRest(steps[i + 1].exercise))
          }
          else -> enterWork(i + 1)
        }
      }
      Phase.Done -> emptyList()
    }
  }

  private fun enterWork(index: Int): List<Cue> {
    val step = workout.steps[index]
    val ms = step.workSeconds * 1_000L
    state = state.copy(phase = Phase.Work, stepIndex = index, remainingMs = ms, phaseDurationMs = ms)
    return listOf(Cue.StartWork(step.exercise))
  }

  private fun countdownCues(beforeMs: Long, afterMs: Long): List<Cue> {
    // Whole seconds shown on the clock (rounded up). Announce 3, 2, 1 as the clock reaches them.
    val shownBefore = ceilSeconds(beforeMs)
    val shownAfter = ceilSeconds(afterMs)
    return (shownBefore - 1 downTo maxOf(shownAfter, 1))
        .filter { it in 1..3 }
        .map { Cue.Countdown(it) }
  }

  companion object {
    fun ceilSeconds(ms: Long): Int = ((ms + 999) / 1_000).toInt()
  }
}
