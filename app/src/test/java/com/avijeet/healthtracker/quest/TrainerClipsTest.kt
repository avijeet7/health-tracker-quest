package com.avijeet.healthtracker.quest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrainerClipsTest {
  private val workout =
      Workout(
          "t",
          "Test",
          "",
          listOf(Step(Exercises.squats, 10, 5), Step(Exercise("Stretch", "no clip"), 10, 0)),
      )

  private fun running(phase: Phase, index: Int, paused: Boolean = false) =
      Screen.Running(workout, SessionState(phase, index, 1_000, 1_000, paused))

  @Test
  fun demonstratesTheCurrentExerciseOnlyWhileWorking() {
    assertEquals(TrainerClips.SQUAT to false, TrainerClips.forState(running(Phase.Work, 0)))
    assertEquals(TrainerClips.IDLE to false, TrainerClips.forState(running(Phase.GetReady, 0)))
    assertEquals(TrainerClips.IDLE to false, TrainerClips.forState(running(Phase.Rest, 1)))
    assertEquals(TrainerClips.IDLE to false, TrainerClips.forState(running(Phase.Done, 1)))
    assertEquals(TrainerClips.IDLE to false, TrainerClips.forState(Screen.Home))
  }

  @Test
  fun exercisesWithoutAClipIdle() {
    assertEquals(TrainerClips.IDLE to false, TrainerClips.forState(running(Phase.Work, 1)))
  }

  @Test
  fun everyBuiltInExerciseNamesAClip() {
    Workouts.all.flatMap { it.steps }.forEach { assertTrue(it.exercise.name, it.exercise.animation != null) }
  }

  @Test
  fun freezesWhenPaused() {
    assertEquals(TrainerClips.SQUAT to true, TrainerClips.forState(running(Phase.Work, 0, paused = true)))
  }

  @Test
  fun missingClipsFallBackInOrderThenIdle() {
    val jack = setOf(TrainerClips.IDLE, TrainerClips.HIGH_KNEES, TrainerClips.PLANK)
    assertEquals(TrainerClips.HIGH_KNEES, TrainerClips.resolve(TrainerClips.BUTT_KICKS, jack))
    assertEquals(TrainerClips.PLANK, TrainerClips.resolve(TrainerClips.PUSH_UP, jack))
    assertEquals(TrainerClips.IDLE, TrainerClips.resolve(TrainerClips.LUNGE, jack))
    val withJog = jack + TrainerClips.JOG_IN_PLACE
    assertEquals(TrainerClips.JOG_IN_PLACE, TrainerClips.resolve(TrainerClips.MARCH, withJog))
  }
}
