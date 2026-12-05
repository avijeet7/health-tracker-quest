package com.avijeet.healthtracker.quest

import android.os.Bundle
import android.util.Log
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
import com.meta.spatial.runtime.ButtonBits
import com.meta.spatial.toolkit.AppSystemActivity
import com.meta.spatial.toolkit.Controller
import com.meta.spatial.toolkit.ControllerType
import com.meta.spatial.toolkit.DpPerMeterDisplayOptions
import com.meta.spatial.toolkit.PanelRegistration
import com.meta.spatial.toolkit.PanelStyleOptions
import com.meta.spatial.toolkit.QuadShapeOptions
import com.meta.spatial.toolkit.SceneObjectSystem
import com.meta.spatial.toolkit.Transform
import com.meta.spatial.toolkit.UIPanelSettings
import com.meta.spatial.toolkit.createPanelEntity
import com.meta.spatial.vr.LocomotionSystem
import com.meta.spatial.vr.VRFeature
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Mixed-reality workout timer: passthrough on, one floating panel in the user's room, voice and
 * beep cues. The panel sits off to the side at a comfortable distance; hold "Hold to move panel"
 * (pinch, trigger or grip) and point to drag it, let go to leave it there.
 */
class WorkoutActivity : AppSystemActivity() {
  private val activityScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private lateinit var coach: VoiceCoach
  private lateinit var controller: WorkoutController

  private var panel: Entity? = null
  private var trainer: Trainer? = null
  /** True when the panel should be moved next to the user on the next frame with tracking. */
  private var placePanelPending = true
  /** True when the trainer should be put on the floor beside the user on the next frame. */
  private var placeTrainerPending = false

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
            // Moved only with its "Hold to move panel" button (no system grab bar).
            Transform(Pose(Vector3(0.9f, 1.4f, -1.8f))),
        )
    selectTrainer(_selectedTrainer.value, remember = false)
    activityScope.launch {
      controller.screen.collect { screen ->
        val (clip, frozen) = TrainerClips.forState(screen)
        trainer?.show(clip, frozen)
      }
    }
  }

  override fun onSceneTick() {
    super.onSceneTick()
    val head = scene.getViewerPose()
    // The viewer pose sits at the floor origin until head tracking starts.
    if (head.t.y < 0.3f) return
    if (placePanelPending) {
      panel?.let { placeBeside(it, head) }
      placePanelPending = false
      placeTrainerPending = true
    }
    if (placeTrainerPending) {
      trainer?.let { t ->
        groundPoint(head, TRAINER_DISTANCE_M, TRAINER_SIDE_ANGLE_DEG)?.let { (x, z) -> t.placeAt(x, z, head) }
      }
      placeTrainerPending = false
    }
    trainer?.keepGrounded(head)
    if (dragStartPending) {
      dragStartPending = false
      beginDrag()
    }
    drag?.let { updateDrag(it, head) }
  }

  // ---- Moving the panel: pinch/press and hold on it, it follows your pointer, release to drop. ----

  /**
   * [distance] along the pointer ray to the grabbed spot; [grabRight]/[grabUp] where that spot is on
   * the panel, from its center along the panel's right and up axes. Keeping the grabbed spot (the
   * Move button) exactly under the ray means the press is never lost while dragging.
   */
  private class Drag(val pointer: Entity, val distance: Float, val grabRight: Float, val grabUp: Float)

  private var drag: Drag? = null
  @Volatile private var dragStartPending = false
  /** The panel UI reports the pinch/press as held. Hands only report it this way. */
  @Volatile private var dragHeldByUi = false
  private val _panelMoving = MutableStateFlow(false)

  /** The panel (background or Move button) was pressed: start dragging on the next frame. */
  private fun onDragPress() {
    dragHeldByUi = true
    dragStartPending = true
  }

  /** The pinch/press was released: the panel stays where it is. */
  private fun onDragRelease() {
    dragHeldByUi = false
  }

  private fun beginDrag() {
    val panelEntity = panel ?: return
    val panelPos = panelEntity.getComponent<Transform>().transform.t
    // The hand or controller doing the pressing: the active one aiming most directly at the panel,
    // preferring one with its trigger/grip held. (A hand's pinch doesn't show up as a button.)
    val pointer =
        Query.where { has(Controller.id) }
            .eval()
            .filter { it.isLocal() && it.getComponent<Controller>().isActive }
            .maxByOrNull {
              val held = if (isHolding(it.getComponent<Controller>())) 1f else 0f
              held + aimAt(it.getComponent<Transform>().transform, panelPos)
            }
    if (pointer == null) {
      Log.w(TAG, "Panel pressed but no active hand/controller found")
      return
    }
    val p = pointer.getComponent<Transform>().transform
    val panelPose = panelEntity.getComponent<Transform>().transform
    val fwd = p.q * Vector3.Forward
    val toPanel = panelPos - p.t
    val distance = (toPanel.x * fwd.x + toPanel.y * fwd.y + toPanel.z * fwd.z).coerceAtLeast(0.3f)
    val hit = p.t + fwd * distance
    val right = panelRight(panelPose.q)
    val fromCenter = hit - panelPos
    drag =
        Drag(
            pointer,
            distance,
            grabRight = fromCenter.x * right.x + fromCenter.z * right.z,
            grabUp = fromCenter.y,
        )
    _panelMoving.value = true
    val c = pointer.getComponent<Controller>()
    Log.i(TAG, "Panel drag started: ${c.type}, buttons=${c.buttonState}, distance=$distance")
  }

  private fun updateDrag(d: Drag, head: Pose) {
    val c = d.pointer.tryGetComponent<Controller>()
    val panelEntity = panel
    // Held while the Move button reports the press, or (controllers) while trigger/grip is down.
    val held = dragHeldByUi || (c != null && c.type == ControllerType.CONTROLLER && isHolding(c))
    if (c == null || !c.isActive || !held || panelEntity == null) {
      drag = null
      _panelMoving.value = false
      Log.i(TAG, "Panel drag ended")
      return
    }
    val p = d.pointer.getComponent<Transform>().transform
    val hit = p.t + (p.q * Vector3.Forward) * d.distance
    // Turn the panel to face the user, then place it so the grabbed spot sits exactly on the ray.
    val rotation = facing(head, hit)
    val right = panelRight(rotation)
    val center =
        Vector3(
            hit.x - right.x * d.grabRight,
            (hit.y - d.grabUp).coerceIn(0.4f, 2.6f),
            hit.z - right.z * d.grabRight,
        )
    panelEntity.setComponent(Transform(Pose(center, rotation)))
  }

  /** The panel's horizontal right axis for an upright [rotation]. */
  private fun panelRight(rotation: Quaternion): Vector3 = flat(rotation * Vector3.Right) ?: Vector3(1f, 0f, 0f)

  private fun isHolding(c: Controller): Boolean =
      (c.buttonState and
          (ButtonBits.ButtonTriggerL or
              ButtonBits.ButtonTriggerR or
              ButtonBits.ButtonSqueezeL or
              ButtonBits.ButtonSqueezeR)) != 0

  /** How directly [pointer] aims at [target]: 1 = straight at it. */
  private fun aimAt(pointer: Pose, target: Vector3): Float {
    val fwd = pointer.q * Vector3.Forward
    val to = target - pointer.t
    val len = sqrt(to.x * to.x + to.y * to.y + to.z * to.z).coerceAtLeast(0.001f)
    return (fwd.x * to.x + fwd.y * to.y + fwd.z * to.z) / len
  }

  // ---- Trainer: which model, and its view angle ----

  private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
  private val trainerModels by lazy { TrainerModel.available(assets.list(TrainerModel.DIR)) }
  /** The chosen model: the saved choice if it is still bundled, else the first one; null for none. */
  private val _selectedTrainer by lazy {
    val saved = prefs.getString(PREF_TRAINER, null)
    MutableStateFlow(
        when {
          saved == NO_TRAINER -> null
          trainerModels.any { it.id == saved } -> saved
          else -> trainerModels.firstOrNull()?.id
        })
  }
  private val _trainerView = MutableStateFlow<Float?>(null)

  /** Swaps the trainer for model [id] (null: none), in the same spot and facing the same way. */
  private fun selectTrainer(id: String?, remember: Boolean = true) {
    if (remember) prefs.edit().putString(PREF_TRAINER, id ?: NO_TRAINER).apply()
    _selectedTrainer.value = id
    val old = trainer
    if (old != null && old.model.id == id) return
    val pose = old?.pose()
    old?.destroy()
    val model = trainerModels.firstOrNull { it.id == id }
    trainer =
        model?.let { m ->
          Trainer.create(m, systemManager.findSystem<SceneObjectSystem>()).also { t ->
            t.viewAngleDeg = old?.viewAngleDeg ?: 0f
            // Same spot as the previous trainer; otherwise beside the user once tracking runs.
            if (pose != null) t.entity.setComponent(Transform(pose)) else placeTrainerPending = !placePanelPending
            val (clip, frozen) = TrainerClips.forState(controller.screen.value)
            t.show(clip, frozen)
          }
        }
    if (model == null && id != null) Log.w(TAG, "Trainer model $id is not bundled")
    _trainerView.value = trainer?.viewAngleDeg
  }

  private fun turnTrainer() {
    val t = trainer ?: return
    t.turn()
    _trainerView.value = t.viewAngleDeg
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
                        onChoose = controller::choose,
                        onBack = controller::stop,
                        onToggleExercise = controller::toggleExercise,
                        onPreview = controller::preview,
                        onStart = controller::startChosen,
                        trainers = trainerModels,
                        selectedTrainer = _selectedTrainer,
                        onSelectTrainer = { selectTrainer(it) },
                        onTogglePause = controller::togglePause,
                        onSkip = controller::skip,
                        onStop = controller::stop,
                        onPrevious = controller::previous,
                        panelMoving = _panelMoving,
                        onDragPress = ::onDragPress,
                        onDragRelease = ::onDragRelease,
                        trainerView = _trainerView,
                        onTurnTrainer = ::turnTrainer,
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

  /**
   * Puts the panel [PANEL_DISTANCE_M] away, [PANEL_SIDE_ANGLE_DEG] to the right of where the user
   * looks and a little below eye level, turned to face them. Leaves the space ahead free.
   */
  private fun placeBeside(entity: Entity, head: Pose) {
    val (x, z) = groundPoint(head, PANEL_DISTANCE_M, PANEL_SIDE_ANGLE_DEG) ?: return
    val pos = Vector3(x, head.t.y - PANEL_BELOW_EYES_M, z)
    entity.setComponent(Transform(Pose(pos, facing(head, pos))))
    Log.i(TAG, "Panel placed at $pos")
  }

  /**
   * The (x, z) point [distance] meters from the user, [angleDeg] to the right of where they look
   * (negative = left).
   */
  private fun groundPoint(head: Pose, distance: Float, angleDeg: Float): Pair<Float, Float>? {
    val forward = flat(head.q * Vector3.Forward) ?: return null
    val right = flat(head.q * Vector3.Right) ?: return null
    val angle = Math.toRadians(angleDeg.toDouble())
    val f = (cos(angle) * distance).toFloat()
    val r = (sin(angle) * distance).toFloat()
    return (head.t.x + forward.x * f + right.x * r) to (head.t.z + forward.z * f + right.z * r)
  }

  /** Upright rotation that turns a panel at [pos] to face the user. */
  private fun facing(head: Pose, pos: Vector3): Quaternion {
    // Yaw along the user -> panel direction points the panel's face back at the user.
    val yaw = Math.toDegrees(atan2((pos.x - head.t.x).toDouble(), (pos.z - head.t.z).toDouble()))
    return Quaternion(0f, yaw.toFloat(), 0f)
  }

  /** The horizontal part of [v], normalized; null if [v] points straight up or down. */
  private fun flat(v: Vector3): Vector3? {
    val len = sqrt(v.x * v.x + v.z * v.z)
    return if (len < 0.01f) null else Vector3(v.x / len, 0f, v.z / len)
  }

  private companion object {
    const val TAG = "WorkoutActivity"
    const val PREF_TRAINER = "trainer"
    const val NO_TRAINER = "none"
    const val PANEL_DISTANCE_M = 2.0f
    const val PANEL_SIDE_ANGLE_DEG = 30f
    const val PANEL_BELOW_EYES_M = 0.2f
    // The trainer stands on the floor to the left, opposite the panel.
    const val TRAINER_DISTANCE_M = 2.3f
    const val TRAINER_SIDE_ANGLE_DEG = -25f
  }
}
