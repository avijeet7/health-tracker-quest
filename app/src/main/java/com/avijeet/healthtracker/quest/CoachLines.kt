package com.avijeet.healthtracker.quest

import kotlin.random.Random

/**
 * What the trainer says. Several phrasings per moment, picked at random, so a workout doesn't
 * sound like the same recording every time. Pure Kotlin so it can be unit tested.
 */
object CoachLines {
  var random: Random = Random.Default

  private fun pick(vararg options: String): String = options[random.nextInt(options.size)]

  private fun duration(seconds: Int): String =
      when {
        seconds % 60 == 0 && seconds >= 60 -> if (seconds == 60) "one minute" else "${seconds / 60} minutes"
        else -> "$seconds seconds"
      }

  private fun lower(e: Exercise) = e.name.lowercase()

  fun getReady(first: Exercise): String =
      pick(
          "Hi! I'm your trainer today. We'll start with ${lower(first)}. Get ready.",
          "Let's get moving! First up: ${lower(first)}. Get ready.",
          "Alright, let's do this. Starting with ${lower(first)}. Get in position.",
      )

  fun startWork(exercise: Exercise, seconds: Int, isLast: Boolean): String {
    val name = lower(exercise)
    val time = duration(seconds)
    return if (isLast) {
      pick(
          "Last one! $name for $time. Give it everything!",
          "Final exercise: $name, $time. Finish strong!",
      )
    } else {
      pick(
          "Starting $name now. $time. Let's go!",
          "$name, $time. Go!",
          "Time for $name. $time, starting now!",
          "Here we go: $name for $time.",
      )
    }
  }

  fun startRest(next: Exercise, seconds: Int): String {
    val praise = pick("Good work!", "Nice job!", "Great effort!", "Well done!", "That's it!")
    return "$praise Rest for ${duration(seconds)}. Next up: ${lower(next)}."
  }

  fun halfway(): String =
      pick(
          "Halfway there. Keep it up!",
          "You're doing great. Keep going!",
          "Halfway! Stay strong.",
          "Nice pace. Halfway done.",
      )

  fun finished(): String =
      pick(
          "Workout complete! Great job today.",
          "And that's it! Awesome work. See you next time.",
          "You did it! Workout complete. Don't forget to stretch.",
      )

  fun paused(): String = pick("Paused. Take your time.", "Paused. Catch your breath.")

  fun resume(): String = pick("Back to it!", "Let's go again!", "And we're back!")
}
