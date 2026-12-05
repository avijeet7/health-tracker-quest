package com.avijeet.healthtracker.quest

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutSessionTest {
  private val a = Exercise("A", "")
  private val b = Exercise("B", "")
  private val workout = Workout("t", "Test", "", listOf(Step(a, 10, 5), Step(b, 10, 5)))

  private fun session() = WorkoutSession(workout, getReadyMs = 3_000)

  @Test
  fun runsThroughAllPhasesInOrder() {
    val s = session()
    assertEquals(listOf(Cue.GetReady(a)), s.start())

    assertTrue(s.advance(3_000).contains(Cue.StartWork(a, 10, false)))
    assertEquals(Phase.Work, s.state.phase)
    assertEquals(10_000, s.state.remainingMs)

    assertTrue(s.advance(10_000).contains(Cue.StartRest(b, 5)))
    assertEquals(Phase.Rest, s.state.phase)
    assertEquals(1, s.state.stepIndex)

    assertTrue(s.advance(5_000).contains(Cue.StartWork(b, 10, true)))
    // No rest after the last exercise.
    assertTrue(s.advance(10_000).contains(Cue.Finished))
    assertEquals(Phase.Done, s.state.phase)
    assertEquals(emptyList<Cue>(), s.advance(1_000))
  }

  @Test
  fun leftoverTimeCarriesIntoNextPhase() {
    val s = session()
    s.advance(3_500)
    assertEquals(Phase.Work, s.state.phase)
    assertEquals(9_500, s.state.remainingMs)
  }

  @Test
  fun countsDownThreeTwoOne() {
    val s = session()
    s.advance(3_000) // into work, 10 s
    val cues = mutableListOf<Cue>()
    repeat(100) { cues += s.advance(100) }
    assertEquals(
        listOf(Cue.Countdown(3), Cue.Countdown(2), Cue.Countdown(1), Cue.StartRest(b, 5)),
        cues,
    )
  }

  @Test
  fun pausedSessionDoesNotAdvance() {
    val s = session()
    s.pause()
    assertEquals(emptyList<Cue>(), s.advance(60_000))
    assertEquals(3_000, s.state.remainingMs)
    s.resume()
    s.advance(1_000)
    assertEquals(2_000, s.state.remainingMs)
  }

  @Test
  fun skipMovesToTheNextPhase() {
    val s = session()
    assertEquals(listOf(Cue.StartWork(a, 10, false)), s.skip())
    assertEquals(listOf(Cue.StartRest(b, 5)), s.skip())
    assertEquals(listOf(Cue.StartWork(b, 10, true)), s.skip())
    assertEquals(listOf(Cue.Finished), s.skip())
    assertEquals(emptyList<Cue>(), s.skip())
  }

  @Test
  fun previousGoesBackToTheStartOfThePreviousExercise() {
    val s = session()
    assertEquals(emptyList<Cue>(), s.previous()) // get-ready: nothing to go back to
    s.skip() // work A
    s.advance(4_000)
    assertEquals(listOf(Cue.StartWork(a, 10, false)), s.previous()) // first exercise restarts
    assertEquals(10_000, s.state.remainingMs)
    s.skip() // rest before B
    assertEquals(listOf(Cue.StartWork(a, 10, false)), s.previous()) // back to the one just done
    assertEquals(Phase.Work, s.state.phase)
    assertEquals(0, s.state.stepIndex)
    s.skip()
    s.skip() // work B
    assertEquals(listOf(Cue.StartWork(a, 10, false)), s.previous())
    s.skip()
    s.skip()
    s.skip() // done
    assertEquals(listOf(Cue.StartWork(b, 10, true)), s.previous())
    assertEquals(1, s.state.stepIndex)
  }

  @Test
  fun previousKeepsPausedState() {
    val s = session()
    s.skip()
    s.skip()
    s.pause()
    s.previous()
    assertTrue(s.state.paused)
  }

  @Test
  fun zeroRestGoesStraightToNextExercise() {
    val s = WorkoutSession(Workout("z", "Z", "", listOf(Step(a, 5, 0), Step(b, 5, 0))), 1_000)
    s.advance(1_000)
    assertEquals(listOf(Cue.StartWork(b, 5, true)), s.skip())
  }

  @Test
  fun callsHalfwayOnlyInLongerExercises() {
    val long = WorkoutSession(Workout("l", "L", "", listOf(Step(a, 30, 0))), 1_000)
    long.advance(1_000) // into work
    assertEquals(emptyList<Cue>(), long.advance(14_000))
    assertEquals(listOf<Cue>(Cue.Halfway), long.advance(1_000))
    assertEquals(emptyList<Cue>(), long.advance(1_000))

    val short = session() // 10 s exercises
    short.advance(3_000)
    assertTrue(short.advance(6_000).none { it == Cue.Halfway })
  }

  @Test
  fun clockRoundsUp() {
    assertEquals("0:30", SessionClock.format(30_000))
    assertEquals("0:30", SessionClock.format(29_001))
    assertEquals("0:01", SessionClock.format(1))
    assertEquals("0:00", SessionClock.format(0))
    assertEquals("1:05", SessionClock.format(65_000))
  }

  @Test
  fun bundledWorkoutsAreValid() {
    Workouts.all.forEach { w ->
      assertTrue(w.steps.isNotEmpty())
      assertTrue(w.steps.all { it.workSeconds > 0 && it.restSeconds >= 0 })
    }
    assertTrue(Workouts.all.first { it.id == "standing-burn" }.standingOnly)
  }
}
