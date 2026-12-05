package com.avijeet.healthtracker.quest

import android.net.Uri
import android.util.Log
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Vector3
import com.meta.spatial.isdk.IsdkGrabMovementType
import com.meta.spatial.isdk.IsdkGrabState
import com.meta.spatial.isdk.IsdkGrabbable
import com.meta.spatial.toolkit.Animated
import com.meta.spatial.toolkit.Mesh
import com.meta.spatial.toolkit.PlaybackState
import com.meta.spatial.toolkit.PlaybackType
import com.meta.spatial.toolkit.SceneObjectSystem
import com.meta.spatial.toolkit.Transform
import kotlin.math.atan2

/** Clip names inside each trainer model (see tools/build_trainer_glb.py). */
object TrainerClips {
  const val IDLE = "idle"
  const val SQUAT = "squat"
  const val JUMPING_JACKS = "jumping-jacks"
  const val PUSH_UP = "push-up"
  const val SITUPS = "situps"
  const val BURPEE = "burpee"

  // Expected clips not downloaded yet: save the Mixamo FBX as e.g. "High Knees.fbx" (the clip name
  // is the file name in lower case with dashes). Until then these fall back (see FALLBACK) or idle.
  const val HIGH_KNEES = "high-knees"
  const val BUTT_KICKS = "butt-kicks"
  const val LUNGE = "lunge"
  const val SHADOW_BOXING = "shadow-boxing"
  const val SKATERS = "skaters"
  const val OBLIQUE_CRUNCH = "oblique-crunch"
  const val ARM_CIRCLES = "arm-circles"
  const val CALF_RAISES = "calf-raises"
  const val MARCH = "march"
  const val CRUNCH = "crunch"
  const val PLANK = "plank"
  const val GLUTE_BRIDGE = "glute-bridge"
  const val MOUNTAIN_CLIMBER = "mountain-climber"

  /** Running in place (Mixamo "Jogging" with In Place): stands in for high knees, butt kicks, march. */
  const val JOG_IN_PLACE = "jog-in-place"

  /** Similar clips to show, in order of preference, when the exact one isn't in the model. */
  val FALLBACK =
      mapOf(
          CRUNCH to listOf(SITUPS),
          HIGH_KNEES to listOf(JOG_IN_PLACE),
          BUTT_KICKS to listOf(JOG_IN_PLACE, HIGH_KNEES),
          MARCH to listOf(JOG_IN_PLACE, HIGH_KNEES),
          PUSH_UP to listOf(PLANK),
      )

  /** The clip to play for [requested] in a model with clips [available]: it, a fallback, or idle. */
  fun resolve(requested: String, available: Set<String>): String =
      (listOf(requested) + FALLBACK[requested].orEmpty()).firstOrNull { it in available } ?: IDLE

  /** Which clip the trainer plays for a session state, and whether it is frozen. */
  fun forState(screen: Screen): Pair<String, Boolean> =
      when (screen) {
        Screen.Home -> IDLE to false
        // While choosing exercises the trainer demonstrates the one last tapped.
        is Screen.Setup -> (screen.previewIndex?.let { screen.workout.steps[it].exercise.animation } ?: IDLE) to false
        is Screen.Running -> {
          val s = screen.state
          val exercise = screen.workout.steps.getOrNull(s.stepIndex)?.exercise
          val clip = if (s.phase == Phase.Work) exercise?.animation ?: IDLE else IDLE
          clip to s.paused
        }
      }
}

/**
 * The animated 3D trainer standing on the real floor. Demonstrates the current exercise, idles
 * during get-ready and rest, freezes when paused. It can be grabbed and carried around (it stays
 * upright, on the floor and facing the user).
 *
 * The models are not in the public repo (Mixamo license): the app offers whichever are bundled in
 * assets/trainers/ (see [TrainerModel.available]).
 */
class Trainer private constructor(val model: TrainerModel, val entity: Entity) {
  private var tracks: Map<String, Int> = emptyMap()
  private var clip = TrainerClips.IDLE
  private var startMs = System.currentTimeMillis()
  private var paused = false
  private var pausedAtSec = 0f

  /** Shows [requestedClip] (or idle when the model doesn't have it), frozen if [freeze]. */
  fun show(requestedClip: String, freeze: Boolean) {
    val name =
        // Until the model has loaded, remember the request as is.
        if (tracks.isEmpty()) requestedClip else TrainerClips.resolve(requestedClip, tracks.keys)
    val now = System.currentTimeMillis()
    var changed = false
    if (name != clip) {
      clip = name
      startMs = now
      pausedAtSec = 0f
      changed = true
    }
    if (freeze != paused) {
      if (freeze) pausedAtSec = (now - startMs) / 1000f else startMs = now - (pausedAtSec * 1000).toLong()
      paused = freeze
      changed = true
    }
    if (changed) apply()
  }

  private fun apply() {
    val track = tracks[clip] ?: return
    entity.setComponent(
        Animated(
            startMs,
            pausedAtSec,
            if (paused) PlaybackState.PAUSED else PlaybackState.PLAYING,
            PlaybackType.LOOP,
            track,
        )
    )
  }

  /** Puts the trainer on the floor at [x],[z], facing the user. */
  fun placeAt(x: Float, z: Float, head: Pose) {
    entity.setComponent(Transform(Pose(Vector3(x, FLOOR_Y, z), facing(head, x, z))))
  }

  /** Every frame: keep the trainer on the floor and turned toward the user, even after a grab. */
  fun keepGrounded(head: Pose) {
    val t = entity.tryGetComponent<Transform>()?.transform ?: return
    entity.setComponent(Transform(Pose(Vector3(t.t.x, FLOOR_Y, t.t.z), facing(head, t.t.x, t.t.z))))
  }

  /** Extra turn on top of facing the user, so the user can see the move from the side or back. */
  var viewAngleDeg = 0f

  /** Turns the trainer a further [TURN_STEP_DEG] degrees; a full circle comes back to the front. */
  fun turn() {
    viewAngleDeg = (viewAngleDeg + TURN_STEP_DEG) % 360f
  }

  private fun facing(head: Pose, x: Float, z: Float): Quaternion {
    // The model faces +Z; turn +Z toward the user, then add the chosen view angle.
    val yaw = Math.toDegrees(atan2((head.t.x - x).toDouble(), (head.t.z - z).toDouble()))
    return Quaternion(0f, yaw.toFloat() + viewAngleDeg, 0f)
  }

  /** Removes the trainer from the room. */
  fun destroy() = entity.destroy()

  /** Where the trainer stands, to put a replacement in the same spot. */
  fun pose(): Pose? = entity.tryGetComponent<Transform>()?.transform

  companion object {
    const val TURN_STEP_DEG = 45f

    /** Short name for a view angle, shown on the turn button. */
    fun viewName(angleDeg: Float): String =
        when (((angleDeg % 360f) + 360f) % 360f) {
          0f -> "front"
          90f, 270f -> "side"
          180f -> "back"
          else -> "angle"
        }
    private const val TAG = "Trainer"
    private const val FLOOR_Y = 0f

    fun create(model: TrainerModel, sceneObjects: SceneObjectSystem): Trainer {
      val entity =
          Entity.create(
              listOf(
                  Mesh(Uri.parse("apk:///${model.asset}")),
                  Transform(Pose(Vector3(-1f, FLOOR_Y, -2f))),
                  IsdkGrabbable(true, IsdkGrabState.NotGrabbed, IsdkGrabMovementType.AxialBillboard),
              )
          )
      val trainer = Trainer(model, entity)
      sceneObjects.getSceneObject(entity)?.thenAccept { so ->
        trainer.tracks = so.mesh?.animationNameToTrack ?: emptyMap()
        Log.i(TAG, "Trainer ${model.id} loaded, clips: ${trainer.tracks.keys}")
        trainer.apply()
      }
      return trainer
    }
  }
}

/** A trainer model bundled as assets/trainers/<id>.glb. */
data class TrainerModel(val id: String) {
  val asset = "$DIR/$id.glb"
  /** "jennifer" -> "Jennifer", "x-bot" -> "X Bot". */
  val displayName = id.split('-').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

  companion object {
    const val DIR = "trainers"

    /** The models in [fileNames] (the listing of assets/trainers/), by name. */
    fun available(fileNames: Array<String>?): List<TrainerModel> =
        fileNames.orEmpty().filter { it.endsWith(".glb") }.map { TrainerModel(it.removeSuffix(".glb")) }.sortedBy { it.id }
  }
}
