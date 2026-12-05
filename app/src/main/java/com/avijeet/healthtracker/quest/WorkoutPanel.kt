package com.avijeet.healthtracker.quest

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow

/*
 * Panel size in the room. The SDK renders panels at 500 dp per meter, so 1.0 m x 0.72 m gives a
 * 500 x 360 dp canvas: every layout below has to fit in that.
 */
const val PANEL_WIDTH_M = 1.0f
const val PANEL_HEIGHT_M = 0.72f

private val Accent = Color(0xFF4ADE80)
private val RestColor = Color(0xFF60A5FA)
private val PausedColor = Color(0xFFFBBF24)
private val PanelBg = Color(0xE6121418)
private val PanelBgMoving = Color(0xE61B2A22)
private val CardBg = Color(0xFF1F2329)
private val ToolBg = Color(0xFF2A3038)
private val PreviewBg = Color(0xFF24402E)
private val TextDim = Color(0xFFB0B7C3)
private val TextFaint = Color(0xFF8B93A1)

@Composable
fun WorkoutPanel(
    screen: StateFlow<Screen>,
    onChoose: (Workout) -> Unit,
    onBack: () -> Unit,
    onToggleExercise: (Int) -> Unit,
    onPreview: (Int) -> Unit,
    onStart: () -> Unit,
    /** Bundled trainer models; empty when the app has none. */
    trainers: List<TrainerModel>,
    /** The chosen model's id, or null for no trainer. */
    selectedTrainer: StateFlow<String?>,
    onSelectTrainer: (String?) -> Unit,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onPrevious: () -> Unit,
    panelMoving: StateFlow<Boolean>,
    onDragPress: () -> Unit,
    onDragRelease: () -> Unit,
    /** The trainer's view angle in degrees, or null when the app runs without a trainer. */
    trainerView: StateFlow<Float?>,
    onTurnTrainer: () -> Unit,
) {
  val current by screen.collectAsState()
  val moving by panelMoving.collectAsState()
  val view by trainerView.collectAsState()
  val trainerId by selectedTrainer.collectAsState()
  MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
    Column(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(if (moving) PanelBgMoving else PanelBg)
            .padding(16.dp)
    ) {
      Box(Modifier.weight(1f).fillMaxWidth()) {
        when (val s = current) {
          Screen.Home -> HomeScreen(onChoose, trainers, trainerId, onSelectTrainer)
          is Screen.Setup -> SetupScreen(s, onBack, onToggleExercise, onPreview, onStart)
          is Screen.Running -> RunningScreen(s, onStop)
        }
      }
      Spacer(Modifier.height(10.dp))
      // Every control lives in this bottom bar.
      val running = current as? Screen.Running
      if (running != null && running.state.phase != Phase.Done) {
        WorkoutControls(running.state.paused, onPrevious, onTogglePause, onSkip, onStop)
        Spacer(Modifier.height(8.dp))
      }
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (view != null) {
          BarButton(
              "Turn trainer · ${Trainer.viewName(view!!)}",
              Icon.Turn,
              onClick = onTurnTrainer,
              modifier = Modifier.weight(1f),
          )
        }
        MoveGrip(moving, onDragPress, onDragRelease, Modifier.weight(1.3f))
      }
    }
  }
}

@Composable
private fun HomeScreen(
    onChoose: (Workout) -> Unit,
    trainers: List<TrainerModel>,
    trainerId: String?,
    onSelectTrainer: (String?) -> Unit,
) {
  Column(Modifier.fillMaxSize()) {
    Text("Choose a workout", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
    Text("Clear some floor space around you first.", fontSize = 12.sp, color = TextDim)
    Spacer(Modifier.height(8.dp))
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
      items(Workouts.all, key = { it.id }) { workout -> WorkoutCard(workout) { onChoose(workout) } }
    }
    if (trainers.isNotEmpty()) {
      Spacer(Modifier.height(8.dp))
      Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Trainer", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextDim)
        Spacer(Modifier.width(10.dp))
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          trainers.forEach { model ->
            Chip(model.displayName, selected = model.id == trainerId) { onSelectTrainer(model.id) }
          }
          Chip("None", selected = trainerId == null) { onSelectTrainer(null) }
        }
      }
    }
  }
}

@Composable
private fun WorkoutCard(workout: Workout, onClick: () -> Unit) {
  Row(
      Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(14.dp))
          .background(CardBg)
          .clickable(onClick = onClick)
          .padding(horizontal = 14.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(workout.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
      Text(
          "${workout.steps.size} exercises · ${formatMinutes(workout.totalSeconds)} · " +
              if (workout.standingOnly) "standing only" else "includes floor",
          fontSize = 12.sp,
          color = TextDim,
      )
      Text(workout.description, fontSize = 12.sp, color = TextFaint)
    }
    DrawnIcon(Icon.Next, Accent)
  }
}

/**
 * The step between choosing a workout and starting it: its exercises (tap one to have the trainer
 * demonstrate it, toggle one to leave it out) and a big Start button.
 */
@Composable
private fun SetupScreen(
    setup: Screen.Setup,
    onBack: () -> Unit,
    onToggleExercise: (Int) -> Unit,
    onPreview: (Int) -> Unit,
    onStart: () -> Unit,
) {
  val workout = setup.workout
  val chosen = setup.chosen()
  Column(Modifier.fillMaxSize()) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Chip("Back", selected = false, icon = Icon.Previous, onClick = onBack)
      Spacer(Modifier.width(12.dp))
      Column(Modifier.weight(1f)) {
        Text(
            workout.title,
            fontSize = 19.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Tap an exercise to see it", fontSize = 12.sp, color = TextDim)
      }
    }
    Spacer(Modifier.height(8.dp))
    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
      items(workout.steps.size) { i ->
        val step = workout.steps[i]
        val included = i in setup.included
        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(if (setup.previewIndex == i) PreviewBg else CardBg)
                .clickable { onPreview(i) }
                .padding(start = 12.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(Modifier.weight(1f)) {
            Text(
                step.exercise.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (included) Color.White else TextFaint,
            )
            Text(
                "${step.workSeconds} s" + if (step.exercise.floor) " · floor" else "",
                fontSize = 11.sp,
                color = TextFaint,
            )
          }
          Chip(if (included) "Included" else "Skipped", selected = included) { onToggleExercise(i) }
        }
      }
    }
    Spacer(Modifier.height(8.dp))
    BarButton(
        "Start · ${chosen.steps.size} exercises · ${formatMinutes(chosen.totalSeconds)}",
        Icon.Play,
        onClick = onStart,
        modifier = Modifier.fillMaxWidth(),
        container = Accent,
        content = Color.Black,
    )
  }
}

/** A small pill button: trainer choice, include/skip, back. */
@Composable
private fun Chip(text: String, selected: Boolean, icon: Icon? = null, onClick: () -> Unit) {
  val fg = if (selected) Color.Black else Color.White
  Row(
      Modifier.height(36.dp)
          .clip(RoundedCornerShape(18.dp))
          .background(if (selected) Accent else ToolBg)
          .clickable(onClick = onClick)
          .padding(horizontal = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    if (icon != null) {
      DrawnIcon(icon, fg)
      Spacer(Modifier.width(6.dp))
    }
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, maxLines = 1)
  }
}

@Composable
private fun RunningScreen(running: Screen.Running, onDone: () -> Unit) {
  val (workout, state) = running
  val steps = workout.steps
  val step = steps[state.stepIndex.coerceIn(steps.indices)]

  if (state.phase == Phase.Done) {
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
      Text("Workout complete!", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.White)
      Text(
          "${workout.title} · ${formatMinutes(workout.totalSeconds)}",
          fontSize = 15.sp,
          color = TextDim,
      )
      Spacer(Modifier.height(20.dp))
      BarButton(
          "Back to workouts",
          null,
          onClick = onDone,
          modifier = Modifier.fillMaxWidth(0.6f),
          container = Accent,
          content = Color.Black,
      )
    }
    return
  }

  val phaseColor = if (state.phase == Phase.Work) Accent else RestColor
  val color = if (state.paused) PausedColor else phaseColor
  val label =
      when {
        state.paused -> "PAUSED"
        state.phase == Phase.GetReady -> "GET READY"
        state.phase == Phase.Rest -> "REST · NEXT UP"
        else -> "EXERCISE"
      }

  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = color)
      Spacer(Modifier.weight(1f))
      Text("${state.stepIndex + 1} / ${steps.size}", fontSize = 13.sp, color = TextDim)
    }
    Text(
        step.exercise.name,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        SessionClock.format(state.remainingMs),
        fontSize = 66.sp,
        lineHeight = 70.sp,
        fontWeight = FontWeight.Bold,
        color = color,
    )
    LinearProgressIndicator(
        progress = {
          if (state.phaseDurationMs == 0L) 1f
          else 1f - state.remainingMs.toFloat() / state.phaseDurationMs
        },
        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
        color = color,
        trackColor = CardBg,
    )
    Spacer(Modifier.height(8.dp))
    Text(
        (if (step.exercise.floor) "Floor exercise · " else "") + step.exercise.howTo,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        color = TextDim,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
  }
}

/** Prev · Pause/Resume · Skip · Stop, all the same height with icons centered beside labels. */
@Composable
private fun WorkoutControls(
    paused: Boolean,
    onPrevious: () -> Unit,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
) {
  Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    BarButton("Prev", Icon.Previous, onClick = onPrevious, modifier = Modifier.weight(1f))
    BarButton(
        if (paused) "Resume" else "Pause",
        if (paused) Icon.Play else Icon.Pause,
        onClick = onTogglePause,
        modifier = Modifier.weight(1.4f),
        container = if (paused) Accent else PausedColor,
        content = Color.Black,
    )
    BarButton("Skip", Icon.Next, onClick = onSkip, modifier = Modifier.weight(1f), iconAfter = true)
    BarButton("Stop", Icon.Stop, onClick = onStop, modifier = Modifier.weight(1f))
  }
}

/**
 * The one place to grab the panel: press and hold (pinch, trigger or grip), move, let go to leave
 * the panel there. Reacts on press, not on click.
 */
@Composable
private fun MoveGrip(
    moving: Boolean,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier,
) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  var wasPressed by remember { mutableStateOf(false) }
  LaunchedEffect(pressed) {
    if (pressed) onPress() else if (wasPressed) onRelease()
    wasPressed = pressed
  }
  BarButton(
      if (moving) "Moving · let go to place" else "Hold to move panel",
      Icon.Move,
      onClick = {},
      modifier = modifier,
      container = if (moving) Accent else ToolBg,
      content = if (moving) Color.Black else Color.White,
      source = source,
  )
}

@Composable
private fun BarButton(
    text: String,
    icon: Icon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = CardBg,
    content: Color = Color.White,
    iconAfter: Boolean = false,
    source: MutableInteractionSource? = null,
) {
  Button(
      onClick = onClick,
      modifier = modifier.height(46.dp),
      shape = RoundedCornerShape(14.dp),
      contentPadding = PaddingValues(horizontal = 10.dp),
      interactionSource = source,
      colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = content),
  ) {
    ButtonContent(text, icon, iconAfter)
  }
}

@Composable
private fun RowScope.ButtonContent(text: String, icon: Icon?, iconAfter: Boolean) {
  val color = LocalContentColor.current
  if (icon != null && !iconAfter) {
    DrawnIcon(icon, color)
    Spacer(Modifier.width(8.dp))
  }
  Text(text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
  if (icon != null && iconAfter) {
    Spacer(Modifier.width(8.dp))
    DrawnIcon(icon, color)
  }
}

/** Simple icons drawn as shapes, so they line up exactly with the text (no font glyph offsets). */
private enum class Icon {
  Previous,
  Next,
  Play,
  Pause,
  Stop,
  Turn,
  Move,
}

@Composable
private fun DrawnIcon(icon: Icon, color: Color) {
  Canvas(Modifier.size(16.dp)) {
    val w = size.width
    val h = size.height
    when (icon) {
      Icon.Play -> triangle(color, 0.15f * w, 0.9f * w, h, pointRight = true)
      Icon.Pause -> {
        drawRect(color, Offset(0.18f * w, 0.1f * h), Size(0.22f * w, 0.8f * h))
        drawRect(color, Offset(0.6f * w, 0.1f * h), Size(0.22f * w, 0.8f * h))
      }
      Icon.Stop -> drawRect(color, Offset(0.15f * w, 0.15f * h), Size(0.7f * w, 0.7f * h))
      Icon.Previous -> {
        drawRect(color, Offset(0.1f * w, 0.12f * h), Size(0.14f * w, 0.76f * h))
        triangle(color, 0.24f * w, 0.9f * w, h, pointRight = false)
      }
      Icon.Next -> {
        triangle(color, 0.1f * w, 0.76f * w, h, pointRight = true)
        drawRect(color, Offset(0.76f * w, 0.12f * h), Size(0.14f * w, 0.76f * h))
      }
      Icon.Turn -> {
        val stroke = 0.13f * w
        drawArc(
            color,
            startAngle = -60f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = Offset(0.15f * w, 0.15f * h),
            size = Size(0.7f * w, 0.7f * h),
            style = Stroke(stroke, cap = StrokeCap.Round),
        )
        val tip = Path().apply {
          moveTo(0.95f * w, 0.05f * h)
          lineTo(0.95f * w, 0.45f * h)
          lineTo(0.55f * w, 0.3f * h)
          close()
        }
        drawPath(tip, color)
      }
      Icon.Move -> {
        val stroke = 0.1f * w
        drawLine(color, Offset(0.5f * w, 0.12f * h), Offset(0.5f * w, 0.88f * h), stroke)
        drawLine(color, Offset(0.12f * w, 0.5f * h), Offset(0.88f * w, 0.5f * h), stroke)
        arrowHead(color, Offset(0.5f * w, 0f), 0f)
        arrowHead(color, Offset(w, 0.5f * h), 90f)
        arrowHead(color, Offset(0.5f * w, h), 180f)
        arrowHead(color, Offset(0f, 0.5f * h), 270f)
      }
    }
  }
}

private fun DrawScope.triangle(color: Color, left: Float, right: Float, h: Float, pointRight: Boolean) {
  val path = Path().apply {
    if (pointRight) {
      moveTo(left, 0.1f * h)
      lineTo(right, 0.5f * h)
      lineTo(left, 0.9f * h)
    } else {
      moveTo(right, 0.1f * h)
      lineTo(left, 0.5f * h)
      lineTo(right, 0.9f * h)
    }
    close()
  }
  drawPath(path, color)
}

/** A small arrow head with its tip at [tip], pointing at [angleDeg] (0 = up, clockwise). */
private fun DrawScope.arrowHead(color: Color, tip: Offset, angleDeg: Float) {
  val s = size.width * 0.22f
  val rad = Math.toRadians(angleDeg.toDouble())
  fun rot(x: Float, y: Float) =
      Offset(
          tip.x + (x * Math.cos(rad) - y * Math.sin(rad)).toFloat(),
          tip.y + (x * Math.sin(rad) + y * Math.cos(rad)).toFloat(),
      )
  val path = Path().apply {
    val a = rot(0f, 0f)
    val b = rot(-s, s)
    val c = rot(s, s)
    moveTo(a.x, a.y)
    lineTo(b.x, b.y)
    lineTo(c.x, c.y)
    close()
  }
  drawPath(path, color)
}

private fun formatMinutes(seconds: Int): String {
  val m = (seconds + 30) / 60
  return if (m < 1) "<1 min" else "$m min"
}

object SessionClock {
  /** "0:30" style clock, rounding up so it never shows 0:00 while time is left. */
  fun format(remainingMs: Long): String {
    val total = WorkoutSession.ceilSeconds(remainingMs)
    return "%d:%02d".format(total / 60, total % 60)
  }
}
