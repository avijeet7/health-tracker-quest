package com.avijeet.healthtracker.quest

/**
 * One movement, e.g. "Jumping jacks". [floor] marks exercises done lying or kneeling down.
 * [animation] is the trainer clip that demonstrates it (null: the trainer idles).
 */
data class Exercise(
    val name: String,
    val howTo: String,
    val floor: Boolean = false,
    val animation: String? = null,
)

/** An exercise in a workout with its work time and the rest that follows it. */
data class Step(
    val exercise: Exercise,
    val workSeconds: Int,
    val restSeconds: Int,
)

data class Workout(
    val id: String,
    val title: String,
    val description: String,
    val steps: List<Step>,
) {
  val standingOnly: Boolean
    get() = steps.none { it.exercise.floor }

  /** Total length in seconds, without the trailing rest after the last exercise. */
  val totalSeconds: Int
    get() = steps.sumOf { it.workSeconds + it.restSeconds } - (steps.lastOrNull()?.restSeconds ?: 0)
}

object Exercises {
  val jumpingJacks = Exercise("Jumping jacks", "Jump feet wide while raising your arms overhead, then back.", animation = TrainerClips.JUMPING_JACKS)
  val highKnees = Exercise("High knees", "Run in place, driving each knee up to hip height.", animation = TrainerClips.HIGH_KNEES)
  val squats = Exercise("Squats", "Feet shoulder-width apart, sit back and down, chest up, then stand.", animation = TrainerClips.SQUAT)
  val buttKicks = Exercise("Butt kicks", "Jog in place, kicking your heels up toward your glutes.", animation = TrainerClips.BUTT_KICKS)
  val lunges = Exercise("Alternating lunges", "Step forward, lower until both knees bend 90°, push back. Switch legs.", animation = TrainerClips.LUNGE)
  val shadowBoxing = Exercise("Shadow boxing", "Light on your feet, throw quick straight punches. Keep your guard up.", animation = TrainerClips.SHADOW_BOXING)
  val skaters = Exercise("Skaters", "Leap side to side, landing on one foot like a speed skater.", animation = TrainerClips.SKATERS)
  val obliqueCrunches = Exercise("Standing oblique crunches", "Hands behind head, bring knee up to the same-side elbow.", animation = TrainerClips.OBLIQUE_CRUNCH)
  val armCircles = Exercise("Arm circles", "Arms straight out to the sides, make small circles. Switch direction halfway.", animation = TrainerClips.ARM_CIRCLES)
  val calfRaises = Exercise("Calf raises", "Rise up onto your toes, pause, lower slowly.", animation = TrainerClips.CALF_RAISES)
  val marching = Exercise("March in place", "Lift your knees and swing your arms at an easy, steady pace.", animation = TrainerClips.MARCH)

  val pushUps = Exercise("Push-ups", "Hands under shoulders, body straight, lower your chest and push up. Knees down is fine.", floor = true, animation = TrainerClips.PUSH_UP)
  val crunches = Exercise("Crunches", "On your back, knees bent, lift your shoulders off the floor, then lower.", floor = true, animation = TrainerClips.CRUNCH)
  val sitUps = Exercise("Sit-ups", "On your back, knees bent, roll all the way up to sitting, then down with control.", floor = true, animation = TrainerClips.SITUPS)
  val burpees = Exercise("Burpees", "Squat, kick your feet back to a plank, jump them in, then jump up with arms overhead.", floor = true, animation = TrainerClips.BURPEE)
  val plank = Exercise("Plank", "On forearms and toes, body in a straight line. Hold and breathe.", floor = true, animation = TrainerClips.PLANK)
  val gluteBridges = Exercise("Glute bridges", "On your back, knees bent, lift your hips up, squeeze, lower.", floor = true, animation = TrainerClips.GLUTE_BRIDGE)
  val mountainClimbers = Exercise("Mountain climbers", "In a push-up position, drive your knees to your chest one at a time.", floor = true, animation = TrainerClips.MOUNTAIN_CLIMBER)
}

object Workouts {
  private fun steps(work: Int, rest: Int, vararg exercises: Exercise) =
      exercises.map { Step(it, work, rest) }

  val all: List<Workout> =
      listOf(
          Workout(
              id = "standing-burn",
              title = "Standing quick burn",
              description = "No floor work. Good with the headset on.",
              steps =
                  steps(
                      30,
                      15,
                      Exercises.jumpingJacks,
                      Exercises.highKnees,
                      Exercises.squats,
                      Exercises.shadowBoxing,
                      Exercises.lunges,
                      Exercises.skaters,
                      Exercises.buttKicks,
                      Exercises.obliqueCrunches,
                  ),
          ),
          Workout(
              id = "beginner",
              title = "Easy start",
              description = "Gentle standing moves with long rests.",
              steps =
                  steps(
                      20,
                      20,
                      Exercises.marching,
                      Exercises.armCircles,
                      Exercises.squats,
                      Exercises.calfRaises,
                      Exercises.shadowBoxing,
                      Exercises.jumpingJacks,
                  ),
          ),
          Workout(
              id = "full-body",
              title = "Full body classic",
              description = "Standing and floor moves.",
              steps =
                  steps(
                      30,
                      10,
                      Exercises.jumpingJacks,
                      Exercises.squats,
                      Exercises.pushUps,
                      Exercises.crunches,
                      Exercises.lunges,
                      Exercises.plank,
                      Exercises.highKnees,
                      Exercises.gluteBridges,
                      Exercises.mountainClimbers,
                      Exercises.burpees,
                      Exercises.sitUps,
                  ),
          ),
      )
}
