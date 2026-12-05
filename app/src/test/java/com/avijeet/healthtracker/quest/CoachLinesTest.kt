package com.avijeet.healthtracker.quest

import kotlin.random.Random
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
}
