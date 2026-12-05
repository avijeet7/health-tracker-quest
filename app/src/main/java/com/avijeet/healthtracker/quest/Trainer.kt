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

/** Clip names inside trainer.glb (see tools/build_trainer_glb.py). */
object TrainerClips {
  const val IDLE = "idle"
  const val SQUAT = "squat"
  const val JUMPING_JACKS = "jumping-jacks"
  const val PUSH_UP = "push-up"
  const val SITUPS = "situps"
  const val BURPEE = "burpee"

  /** Which clip the trainer plays for a session state, and whether it is frozen. */
  fun forState(screen: Screen): Pair<String, Boolean> =
      when (screen) {
        Screen.Home -> IDLE to false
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
 * The model is not in the public repo (Mixamo license); without it [create] returns null.
 */
class Trainer private constructor(val entity: Entity) {
  private var tracks: Map<String, Int> = emptyMap()
  private var clip = TrainerClips.IDLE
  private var startMs = System.currentTimeMillis()
  private var paused = false
  private var pausedAtSec = 0f

  /** Shows [requestedClip] (or idle when the model doesn't have it), frozen if [freeze]. */
  fun show(requestedClip: String, freeze: Boolean) {
    val name =
        if (tracks.isEmpty() || requestedClip in tracks) requestedClip else TrainerClips.IDLE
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

  private fun facing(head: Pose, x: Float, z: Float): Quaternion {
    // The model faces +Z; turn +Z toward the user.
    val yaw = Math.toDegrees(atan2((head.t.x - x).toDouble(), (head.t.z - z).toDouble()))
    return Quaternion(0f, yaw.toFloat(), 0f)
  }

  companion object {
    const val ASSET = "trainer.glb"
    private const val TAG = "Trainer"
    private const val FLOOR_Y = 0f

    fun create(assetNames: Array<String>?, sceneObjects: SceneObjectSystem): Trainer? {
      if (assetNames?.contains(ASSET) != true) {
        Log.i(TAG, "$ASSET not bundled; running without the 3D trainer")
        return null
      }
      val entity =
          Entity.create(
              listOf(
                  Mesh(Uri.parse("apk:///$ASSET")),
                  Transform(Pose(Vector3(-1f, FLOOR_Y, -2f))),
                  IsdkGrabbable(true, IsdkGrabState.NotGrabbed, IsdkGrabMovementType.AxialBillboard),
              )
          )
      val trainer = Trainer(entity)
      sceneObjects.getSceneObject(entity)?.thenAccept { so ->
        trainer.tracks = so.mesh?.animationNameToTrack ?: emptyMap()
        Log.i(TAG, "Trainer loaded, clips: ${trainer.tracks.keys}")
        trainer.apply()
      }
      return trainer
    }
  }
}
