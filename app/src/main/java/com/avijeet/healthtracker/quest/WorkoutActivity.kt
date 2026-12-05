package com.avijeet.healthtracker.quest

import android.os.Bundle
import androidx.compose.ui.platform.ComposeView
import com.meta.spatial.castinputforward.CastInputForwardFeature
import com.meta.spatial.compose.ComposeFeature
import com.meta.spatial.compose.ComposeViewPanelRegistration
import com.meta.spatial.core.Entity
import com.meta.spatial.core.Pose
import com.meta.spatial.core.Quaternion
import com.meta.spatial.core.Query
import com.meta.spatial.core.SpatialFeature
import com.meta.spatial.core.SpatialSDKExperimentalAPI
import com.meta.spatial.core.Vector3
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.AvatarAttachment
import com.meta.spatial.toolkit.DpPerMeterDisplayOptions
import com.meta.spatial.toolkit.Grabbable
import com.meta.spatial.toolkit.GrabbableType
import com.meta.spatial.toolkit.PanelRegistration
import com.meta.spatial.toolkit.PanelStyleOptions
import com.meta.spatial.toolkit.QuadShapeOptions
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.UIPanelSettings
import com.meta.spatial.toolkit.createPanelEntity
import com.meta.spatial.vr.LocomotionSystem
import com.meta.spatial.vr.VRFeature
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Mixed-reality workout timer: passthrough on, one floating panel in the user's room, voice and
 * beep cues. The panel can be grabbed and moved, or re-placed in front of the user.
 */
class WorkoutActivity : AppSystemActivity() {
  private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private lateinit var coach: VoiceCoach
  private lateinit var controller: WorkoutController

  private var panel: Entity? = null
  /** True when the panel should be moved in front of the user on the next frame with tracking. */
  private var placePanelPending = true

  override fun registerFeatures(): List<SpatialFeature> {
    val features = mutableListOf<SpatialFeature>(VRFeature(this), ComposeFeature())
    if (BuildConfig.DEBUG) features.add(CastInputForwardFeature(this))
    return features
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    coach = VoiceCoach(this)
    controller = WorkoutController(activityScope, coach)
    super.onCreate(savedInstanceState)

    // Mixed reality: show the real room and don't move the user around with the thumbsticks.
    systemManager.findSystem<LocomotionSystem>().enableLocomotion(false)
    scene.enablePassthrough(true)
  }

  override fun onSceneReady() {
    super.onSceneReady()
    panel =
        Entity.createPanelEntity(
            R.id.workout_panel,
            Transform(Pose(Vector3(0f, 1.3f, -1.4f))),
            Grabbable(true, GrabbableType.FACE),
        )
  }

  override fun onSceneTick() {
    super.onSceneTick()
    if (placePanelPending) {
      val head = headPose() ?: return
      // Head pose is all zeros until tracking starts.
      if (head.t.y < 0.3f) return
      panel?.let { placeInFront(it, head) }
      placePanelPending = false
    }
  }

  override fun onPause() {
    // Headset taken off or app left: never let the timer run on unseen.
    if (::controller.isInitialized) controller.pauseQuietly()
    super.onPause()
  }

  override fun onDestroy() {
    activityScope.cancel()
    if (::coach.isInitialized) coach.release()
    super.onDestroy()
  }

  @OptIn(SpatialSDKExperimentalAPI::class)
  override fun registerPanels(): List<PanelRegistration> =
      listOf(
          ComposeViewPanelRegistration(
              R.id.workout_panel,
              composeViewCreator = { _, context ->
                ComposeView(context).apply {
                  setContent {
                    WorkoutPanel(
                        screen = controller.screen,
                        onStart = controller::start,
                        onTogglePause = controller::togglePause,
                        onSkip = controller::skip,
                        onStop = controller::stop,
                        onRecenter = { placePanelPending = true },
                    )
                  }
                }
              },
              settingsCreator = {
                UIPanelSettings(
                    shape = QuadShapeOptions(width = PANEL_WIDTH_M, height = PANEL_HEIGHT_M),
                    style = PanelStyleOptions(themeResourceId = R.style.PanelAppThemeTransparent),
                    display = DpPerMeterDisplayOptions(),
                )
              },
          )
      )

  private fun headPose(): Pose? =
      Query.where { has(AvatarAttachment.id) }
          .eval()
          .firstOrNull { it.isLocal() && it.getComponent<AvatarAttachment>().type == "head" }
          ?.getComponent<Transform>()
          ?.transform

  /** Puts the panel about 1.3 m ahead of the user, slightly below eye level, facing them. */
  private fun placeInFront(entity: Entity, head: Pose) {
    val forward = head.q * Vector3.Forward
    // Keep it level: ignore whether the user is looking up or down.
    val len = sqrt(forward.x * forward.x + forward.z * forward.z).takeIf { it > 0.01f } ?: return
    val flat = Vector3(forward.x / len, 0f, forward.z / len)
    val pos = Vector3(head.t.x + flat.x * PANEL_DISTANCE_M, head.t.y - 0.15f, head.t.z + flat.z * PANEL_DISTANCE_M)
    val facing = Vector3(pos.x - head.t.x, 0f, pos.z - head.t.z)
    entity.setComponent(Transform(Pose(pos, Quaternion.lookRotation(facing))))
  }

  private companion object {
    const val PANEL_DISTANCE_M = 1.3f
  }
}
