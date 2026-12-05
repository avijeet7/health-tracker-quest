package com.avijeet.healthtracker.quest

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.StateFlow

const val PANEL_WIDTH_M = 1.1f
const val PANEL_HEIGHT_M = 0.72f

private val Accent = Color(0xFF4ADE80)
private val RestColor = Color(0xFF60A5FA)
private val PanelBg = Color(0xE6121418)
private val CardBg = Color(0xFF1F2329)

@Composable
fun WorkoutPanel(
    screen: StateFlow<Screen>,
    onStart: (Workout) -> Unit,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
    onRecenter: () -> Unit,
) {
  val current by screen.collectAsState()
  MaterialTheme(colorScheme = darkColorScheme(primary = Accent)) {
    Box(
        Modifier.fillMaxSize()
            .clip(RoundedCornerShape(32.dp))
            .background(PanelBg)
            .padding(32.dp)
    ) {
      when (val s = current) {
        Screen.Home -> HomeScreen(onStart, onRecenter)
        is Screen.Running -> RunningScreen(s, onTogglePause, onSkip, onStop)
      }
    }
  }
}

@Composable
private fun HomeScreen(onStart: (Workout) -> Unit, onRecenter: () -> Unit) {
  Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text("Choose a workout", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Color.White)
      Spacer(Modifier.weight(1f))
      SecondaryButton("Move panel here", onRecenter)
    }
    Spacer(Modifier.height(8.dp))
    Text(
        "Clear some floor space around you before starting.",
        fontSize = 22.sp,
        color = Color(0xFFB0B7C3),
    )
    Spacer(Modifier.height(20.dp))
    LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
      items(Workouts.all, key = { it.id }) { workout -> WorkoutCard(workout) { onStart(workout) } }
    }
  }
}

@Composable
private fun WorkoutCard(workout: Workout, onClick: () -> Unit) {
  Row(
      Modifier.fillMaxWidth()
          .clip(RoundedCornerShape(24.dp))
          .background(CardBg)
          .clickable(onClick = onClick)
          .padding(horizontal = 28.dp, vertical = 22.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(workout.title, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
      Text(
          "${workout.steps.size} exercises · ${formatMinutes(workout.totalSeconds)} · " +
              if (workout.standingOnly) "standing only" else "includes floor",
          fontSize = 22.sp,
          color = Color(0xFFB0B7C3),
      )
      Text(workout.description, fontSize = 22.sp, color = Color(0xFF8B93A1))
    }
    Text("Start ▶", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Accent)
  }
}

@Composable
private fun RunningScreen(
    running: Screen.Running,
    onTogglePause: () -> Unit,
    onSkip: () -> Unit,
    onStop: () -> Unit,
) {
  val (workout, state) = running
  val steps = workout.steps
  val step = steps[state.stepIndex.coerceIn(steps.indices)]
  val color =
      when (state.phase) {
        Phase.Work -> Accent
        Phase.Rest,
        Phase.GetReady -> RestColor
        Phase.Done -> Accent
      }
  val label =
      when (state.phase) {
        Phase.GetReady -> "GET READY"
        Phase.Work -> "EXERCISE ${state.stepIndex + 1} OF ${steps.size}"
        Phase.Rest -> "REST · NEXT UP"
        Phase.Done -> "DONE"
      }

  Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(label, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = color)
    Spacer(Modifier.height(4.dp))
    if (state.phase == Phase.Done) {
      Spacer(Modifier.weight(1f))
      Text("Workout complete!", fontSize = 64.sp, fontWeight = FontWeight.Bold, color = Color.White)
      Text(
          "${workout.title} · ${formatMinutes(workout.totalSeconds)}",
          fontSize = 28.sp,
          color = Color(0xFFB0B7C3),
      )
      Spacer(Modifier.weight(1f))
      PrimaryButton("Back to workouts", onStop, Modifier.fillMaxWidth())
      return@Column
    }

    Text(
        step.exercise.name,
        fontSize = 56.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        textAlign = TextAlign.Center,
    )
    Text(
        SessionClock.format(state.remainingMs),
        fontSize = 140.sp,
        fontWeight = FontWeight.Bold,
        color = if (state.paused) Color(0xFF8B93A1) else color,
    )
    LinearProgressIndicator(
        progress = {
          if (state.phaseDurationMs == 0L) 1f
          else 1f - state.remainingMs.toFloat() / state.phaseDurationMs
        },
        modifier = Modifier.fillMaxWidth().height(12.dp).clip(RoundedCornerShape(6.dp)),
        color = color,
        trackColor = CardBg,
    )
    Spacer(Modifier.height(16.dp))
    Text(
        (if (step.exercise.floor) "Floor exercise · " else "") + step.exercise.howTo,
        fontSize = 24.sp,
        color = Color(0xFFB0B7C3),
        textAlign = TextAlign.Center,
    )
    Spacer(Modifier.weight(1f))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
      PrimaryButton(if (state.paused) "Resume" else "Pause", onTogglePause, Modifier.weight(1.4f))
      SecondaryButton("Skip", onSkip, Modifier.weight(1f))
      SecondaryButton("Stop", onStop, Modifier.weight(1f))
    }
  }
}

@Composable
private fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Button(
      onClick = onClick,
      modifier = modifier.height(88.dp),
      shape = RoundedCornerShape(24.dp),
      colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Color.Black),
  ) {
    Text(text, fontSize = 32.sp, fontWeight = FontWeight.Bold)
  }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
  Button(
      onClick = onClick,
      modifier = modifier.height(88.dp),
      shape = RoundedCornerShape(24.dp),
      colors = ButtonDefaults.buttonColors(containerColor = CardBg, contentColor = Color.White),
  ) {
    Text(text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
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
