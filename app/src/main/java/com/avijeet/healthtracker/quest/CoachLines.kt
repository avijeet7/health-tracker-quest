package com.avijeet.healthtracker.quest

import java.security.MessageDigest
import kotlin.random.Random

/**
 * What the trainer says. Several phrasings per moment, picked at random, so a workout doesn't
 * sound like the same recording every time. Pure Kotlin so it can be unit tested.
 *
 * The voice is recorded ahead of time (tools/generate_voice.py), one clip per sentence, so every
 * phrasing must be listable: each moment has a `...Variants` function, and [allSentences] lists
 * every sentence the app can say. A line is played as its [sentences] in order.
 */
object CoachLines {
  var random: Random = Random.Default

  private fun pick(options: List<String>): String = options[random.nextInt(options.size)]

  private fun duration(seconds: Int): String =
      when {
        seconds % 60 == 0 && seconds >= 60 -> if (seconds == 60) "one minute" else "${seconds / 60} minutes"
        else -> "$seconds seconds"
      }

  private fun lower(e: Exercise) = e.name.lowercase()

  fun getReadyVariants(first: Exercise): List<String> =
      listOf(
          "Hi! I'm your trainer today. We'll start with ${lower(first)}. Get ready.",
          "Let's get moving! First up: ${lower(first)}. Get ready.",
          "Alright, let's do this. Starting with ${lower(first)}. Get in position.",
      )

  fun startWorkVariants(exercise: Exercise, seconds: Int, isLast: Boolean): List<String> {
    val name = lower(exercise)
    val time = duration(seconds)
    return if (isLast) {
      listOf(
          "Last one! $name for $time. Give it everything!",
          "Final exercise: $name, $time. Finish strong!",
      )
    } else {
      listOf(
          "Starting $name now. $time. Let's go!",
          "$name, $time. Go!",
          "Time for $name. $time, starting now!",
          "Here we go: $name for $time.",
      )
    }
  }

  val praiseVariants = listOf("Good work!", "Nice job!", "Great effort!", "Well done!", "That's it!")

  fun startRestVariants(next: Exercise, seconds: Int): List<String> =
      praiseVariants.map { "$it Rest for ${duration(seconds)}. Next up: ${lower(next)}." }

  val halfwayVariants =
      listOf(
          "Halfway there. Keep it up!",
          "You're doing great. Keep going!",
          "Halfway! Stay strong.",
          "Nice pace. Halfway done.",
      )

  val finishedVariants =
      listOf(
          "Workout complete! Great job today.",
          "And that's it! Awesome work. See you next time.",
          "You did it! Workout complete. Don't forget to stretch.",
      )

  val pausedVariants = listOf("Paused. Take your time.", "Paused. Catch your breath.")

  val resumeVariants = listOf("Back to it!", "Let's go again!", "And we're back!")

  fun getReady(first: Exercise) = pick(getReadyVariants(first))

  fun startWork(exercise: Exercise, seconds: Int, isLast: Boolean) =
      pick(startWorkVariants(exercise, seconds, isLast))

  fun startRest(next: Exercise, seconds: Int) = pick(startRestVariants(next, seconds))

  fun halfway() = pick(halfwayVariants)

  fun finished() = pick(finishedVariants)

  fun paused() = pick(pausedVariants)

  fun resume() = pick(resumeVariants)

  /** Splits a line into sentences, each one a recorded clip: "Go! Rest." -> ["Go!", "Rest."]. */
  fun sentences(line: String): List<String> =
      line.trim().split(SENTENCE_END).map { it.trim() }.filter { it.isNotEmpty() }

  /** The clip file for a sentence, the same name tools/generate_voice.py writes. */
  fun clipName(sentence: String): String {
    val digest = MessageDigest.getInstance("SHA-1").digest(sentence.trim().toByteArray())
    return digest.take(8).joinToString("") { "%02x".format(it) } + ".wav"
  }

  /**
   * Every sentence the coach can say during [workouts]. Exercises can be left out before starting,
   * so any exercise of a workout can come first, last or next.
   */
  fun allSentences(workouts: List<Workout>): Set<String> {
    val lines = mutableListOf<String>()
    lines += halfwayVariants + finishedVariants + pausedVariants + resumeVariants
    for (workout in workouts) {
      for (step in workout.steps) {
        lines += getReadyVariants(step.exercise)
        lines += startWorkVariants(step.exercise, step.workSeconds, isLast = false)
        lines += startWorkVariants(step.exercise, step.workSeconds, isLast = true)
        for (rest in workout.steps.map { it.restSeconds }.filter { it > 0 }.distinct()) {
          lines += startRestVariants(step.exercise, rest)
        }
      }
    }
    return lines.flatMap(::sentences).toSortedSet()
  }

  /** After ". ", "! " or "? ", but not after ": ", so "Next up: squats." stays one sentence. */
  private val SENTENCE_END = Regex("(?<=[.!?])\\s+")
}
