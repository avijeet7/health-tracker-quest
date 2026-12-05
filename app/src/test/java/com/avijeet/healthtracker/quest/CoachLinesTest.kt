package com.avijeet.healthtracker.quest

import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachLinesTest {
  private val plank = Exercise("Plank", "")
  private val squats = Exercise("Squats", "")

  private fun allVariants(line: () -> String): Set<String> =
      (0 until 200).map {
            CoachLines.random = Random(it)
            line()
          }
          .toSet()

  @Test
  fun workLinesNameTheExerciseAndTime() {
    allVariants { CoachLines.startWork(plank, 30, isLast = false) }
        .forEach { assertTrue(it, it.contains("plank") && it.contains("30 seconds")) }
    allVariants { CoachLines.startWork(plank, 60, isLast = true) }
        .forEach { assertTrue(it, it.contains("plank") && it.contains("one minute")) }
  }

  @Test
  fun restLinesPraiseGiveTheRestAndTheNextExercise() {
    allVariants { CoachLines.startRest(squats, 10) }
        .forEach {
          assertTrue(it, it.contains("Rest for 10 seconds"))
          assertTrue(it, it.endsWith("Next up: squats."))
        }
  }

  @Test
  fun linesVary() {
    assertTrue(allVariants { CoachLines.startWork(plank, 30, isLast = false) }.size > 1)
    assertTrue(allVariants { CoachLines.halfway() }.size > 1)
  }

  @Test
  fun linesSplitIntoSentences() {
    assertEquals(
        listOf("Good work!", "Rest for 10 seconds.", "Next up: squats."),
        CoachLines.sentences("Good work! Rest for 10 seconds. Next up: squats."),
    )
  }

  @Test
  fun everyLineTheCoachSaysIsRecorded() {
    val recorded = CoachLines.allSentences(Workouts.all)
    val said = mutableSetOf<String>()
    for (seed in 0 until 300) {
      CoachLines.random = Random(seed)
      // Each full workout, and a random selection of its exercises (setup screen).
      val rnd = Random(seed)
      val workouts =
          Workouts.all + Workouts.all.map { w -> w.copy(steps = w.steps.filter { rnd.nextBoolean() }) }
      for (workout in workouts.filter { it.steps.isNotEmpty() }) {
        val steps = workout.steps
        said += CoachLines.getReady(steps.first().exercise)
        steps.forEachIndexed { i, s ->
          said += CoachLines.startWork(s.exercise, s.workSeconds, i == steps.lastIndex)
          if (i < steps.lastIndex) said += CoachLines.startRest(steps[i + 1].exercise, s.restSeconds)
        }
      }
      said += listOf(CoachLines.halfway(), CoachLines.finished(), CoachLines.paused(), CoachLines.resume())
    }
    said.flatMap(CoachLines::sentences).forEach { assertTrue("Not recorded: $it", it in recorded) }
  }

  @Test
  fun clipNamesAreStable() {
    // tools/generate_voice.py names files the same way: the first 16 hex digits of SHA-1.
    assertEquals("e98a4c50e0a5e4f2.wav".length, CoachLines.clipName("Go!").length)
    assertEquals(CoachLines.clipName("Go!"), CoachLines.clipName(" Go! "))
  }

  /**
   * Writes every sentence and its clip name for tools/generate_voice.py. Runs only when asked:
   * gradlew testDebugUnitTest --tests '*CoachLinesTest*' -PcoachLinesOut=<file> --rerun
   */
  @Test
  fun exportSentences() {
    val out = System.getProperty("coachLinesOut") ?: return
    File(out)
        .writeText(
            CoachLines.allSentences(Workouts.all).joinToString("") {
              "${CoachLines.clipName(it)}\t$it\n"
            },
            Charsets.UTF_8,
        )
  }
}
