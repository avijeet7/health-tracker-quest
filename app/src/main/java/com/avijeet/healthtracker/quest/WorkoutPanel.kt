package com.avijeet.healthtracker.quest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow

/*
 * Panel size in the room. The SDK renders panels at 500 dp per meter, so 1.0 m x 0.66 m gives a
 * 500 x 330 dp canvas: every layout below has to fit in that.
 */
const val PANEL_WIDTH_M = 1.0f
const val PANEL_HEIGHT_M = 0.66f

private val Accent = Color(0xFF4ADE80)
private val RestColor = Color(0xFF60A5FA)
private val PausedColor = Color(0xFFFBBF24)
private val PanelBg = Color(0xE6121418)
private val PanelBgMoving = Color(0xE61B2A22)
private val CardBg = Color(0xFF1F2329)
private val TextDim = Color(0xFFB0B7C3)
private val TextFaint = Color(0xFF8B93A1)

@Composable
fun WorkoutPanel(
    screen: StateFlow<Screen>,
    onStart: (Workout) -> Unit,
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
  val tools: @Composable () -> Unit = {
    view?.let { TurnButton(it, onTurnTrainer) }
    Spacer(Modifier.width(8.dp))
    MoveButton(moving, onDragPress, onDragRelease)
  }
  MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(20.dp))
            .background(if (moving) PanelBgMoving else PanelBg)
    ) {
      // Grab surface behind the content: pinch (or trigger) and hold anywhere that isn't a button
      // to drag the panel; let go to leave it there. Buttons sit on top, so they still just click.
      Box(
          Modifier.matchParentSize().pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                  onDragPress()
                  tryAwaitRelease()
                  onDragRelease()
                }
            )
          }
      )
      Box(Modifier.fillMaxSize().padding(16.dp)) {
        when (val s = current) {
          Screen.Home -> HomeScreen(onStart, tools)
          is Screen.Running -> RunningScreen(s, onTogglePause, onSkip, onStop, onPrevious, tools)
        }
      }
    }
  }
}

@Composable
private fun HomeScreen(onStart: (Workout) -> Unit, tools: @Composable () -> Unit) {
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Column(Modifier.weight(1f)) {
        Text("Choose a workout", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(
            "Clear some floor space first. Pinch and hold the panel to move it.",
            fontSize = 12.sp,
            color = TextDim,
        )
      }
      tools()
    }
    Spacer(Modifier.height(10.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      items(Workouts.all, key = { it.id }) { workout -> WorkoutCard(workout) { onStart(workout) } }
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
    Text("Start ▶", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Accent)
  }
}

@Composable
private fun RunningScreen(
    running: Screen.Running,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onPrevious: () -> Unit,
    tools: @Composable () -> Unit,
) {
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
      Spacer(Modifier.height(24.dp))
      PrimaryButton("Back to workouts", onStop, Modifier.fillMaxWidth(0.7f))
    }
    return
  }

  val phaseColor =
      when (state.phase) {
        Phase.Work -> Accent
        else -> RestColor
      }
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
      Spacer(Modifier.width(10.dp))
      tools()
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
    // The clock itself is a big pause/resume target too.
    Text(
        SessionClock.format(state.remainingMs),
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onTogglePause).padding(horizontal = 20.dp),
        fontSize = 76.sp,
        lineHeight = 80.sp,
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
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
      SecondaryButton("⏮  Prev", onPrevious, Modifier.weight(1f))
      PrimaryButton(
          if (state.paused) "▶  Resume" else "❚❚  Pause",
          onTogglePause,
          Modifier.weight(1.5f),
          container = if (state.paused) Accent else PausedColor,
      )
      SecondaryButton("Skip  ⏭", onSkip, Modifier.weight(1f))
      SecondaryButton("Stop", onStop, Modifier.weight(1f))
    }
  }
}

@Composable
private fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    container: Color = Accent,
) {
  Button(
      onClick = onClick,
      modifier = modifier.height(48.dp),
      shape = RoundedCornerShape(14.dp),
      colors = ButtonDefaults.buttonColors(containerColor = container, contentColor = Color.Black),
  ) {
    Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Button(
      onClick = onClick,
      modifier = modifier.height(48.dp),
      shape = RoundedCornerShape(14.dp),
      colors = ButtonDefaults.buttonColors(containerColor = CardBg, contentColor = Color.White),
  ) {
    Text(text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
  }
}

/** Hold to drag the panel, like the panel background: press starts the drag, release ends it. */
@Composable
private fun MoveButton(moving: Boolean, onPress: () -> Unit, onRelease: () -> Unit) {
  val source = remember { MutableInteractionSource() }
  val pressed by source.collectIsPressedAsState()
  var wasPressed by remember { mutableStateOf(false) }
  LaunchedEffect(pressed) {
    if (pressed) onPress() else if (wasPressed) onRelease()
    wasPressed = pressed
  }
  ToolButton(if (moving) "Release to place" else "✥  Move", source, highlighted = moving) {}
}

/** Turns the trainer 45 degrees per tap, to watch the move from the side or back. */
@Composable
private fun TurnButton(angleDeg: Float, onTurn: () -> Unit) {
  ToolButton("↻  Trainer: ${Trainer.viewName(angleDeg)}", null, highlighted = false, onClick = onTurn)
}

@Composable
private fun ToolButton(
    text: String,
    source: MutableInteractionSource?,
    highlighted: Boolean,
    onClick: () -> Unit,
) {
  Button(
      onClick = onClick,
      interactionSource = source,
      modifier = Modifier.height(30.dp),
      shape = RoundedCornerShape(10.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
      colors =
          ButtonDefaults.buttonColors(
              containerColor = if (highlighted) Accent else CardBg,
              contentColor = if (highlighted) Color.Black else Color.White,
          ),
  ) {
    Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  }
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
