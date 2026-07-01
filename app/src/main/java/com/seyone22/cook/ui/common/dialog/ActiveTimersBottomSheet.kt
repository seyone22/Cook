package com.seyone22.cook.ui.common.dialog

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.seyone22.cook.service.ActiveTimer
import com.seyone22.cook.service.TimerService

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActiveTimersBottomSheet(
    activeTimers: List<ActiveTimer>,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    var labelText by remember { mutableStateOf("") }
    var hoursInput by remember { mutableStateOf("") }
    var minutesInput by remember { mutableStateOf("") }
    var secondsInput by remember { mutableStateOf("") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        dragHandle = { BottomSheetDefaults.DragHandle() },
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 24.dp, vertical = 8.dp)
                .fillMaxWidth()
                .navigationBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cooking Timers",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                IconButton(onClick = onDismissRequest) {
                    Icon(imageVector = Icons.Default.Close, contentDescription = "Close")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Scrollable list of active timers
            if (activeTimers.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .maxHeight(300.dp)
                ) {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(activeTimers, key = { it.id }) { timer ->
                            TimerRowItem(timer = timer, context = context)
                        }
                    }
                }
            } else {
                Text(
                    text = "No active timers",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            // Add Custom Timer Form
            Text(
                text = "Add Custom Timer",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.align(Alignment.Start)
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Label field
            OutlinedTextField(
                value = labelText,
                onValueChange = { labelText = it },
                label = { Text("Label (e.g. Oven, Stove)") },
                placeholder = { Text("Timer") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Duration Input Grid (HH / MM / SS)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = hoursInput,
                    onValueChange = { hoursInput = it.take(2) },
                    label = { Text("HH") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                )
                OutlinedTextField(
                    value = minutesInput,
                    onValueChange = { minutesInput = it.take(2) },
                    label = { Text("MM") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                )
                OutlinedTextField(
                    value = secondsInput,
                    onValueChange = { secondsInput = it.take(2) },
                    label = { Text("SS") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                    textStyle = androidx.compose.ui.text.TextStyle(textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Add Button
            Button(
                onClick = {
                    val hours = hoursInput.toLongOrNull() ?: 0L
                    val minutes = minutesInput.toLongOrNull() ?: 0L
                    val seconds = secondsInput.toLongOrNull() ?: 0L
                    val totalSeconds = (hours * 3600) + (minutes * 60) + seconds
                    if (totalSeconds > 0L) {
                        val finalLabel = labelText.trim().ifEmpty { "Timer" }
                        TimerService.addTimer(context, totalSeconds, finalLabel)
                        // Clear inputs
                        labelText = ""
                        hoursInput = ""
                        minutesInput = ""
                        secondsInput = ""
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "Add")
                Spacer(modifier = Modifier.width(8.dp))
                Text("Start Timer")
            }
        }
    }
}

@Composable
fun TimerRowItem(timer: ActiveTimer, context: android.content.Context) {
    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val animatedColorState = infiniteTransition.animateColor(
        initialValue = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
        targetValue = if (timer.isRinging) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "errorPulse"
    )
    val cardColor = if (timer.isRinging) animatedColorState.value else MaterialTheme.colorScheme.surfaceVariant

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = cardColor),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = timer.label,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (timer.isRinging) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (timer.isRinging) "Finished!" else formatTime(timer.remainingSeconds),
                        style = MaterialTheme.typography.headlineSmall,
                        color = if (timer.isRinging) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                    )
                }

                // Controls
                Row(
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (timer.isRinging) {
                        Button(
                            onClick = { TimerService.deleteTimer(context, timer.id) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text("Dismiss")
                        }
                    } else {
                        IconButton(
                            onClick = {
                                if (timer.isRunning) {
                                    TimerService.pauseTimer(context, timer.id)
                                } else {
                                    TimerService.resumeTimer(context, timer.id)
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (timer.isRunning) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (timer.isRunning) "Pause" else "Play"
                            )
                        }
                        IconButton(onClick = { TimerService.deleteTimer(context, timer.id) }) {
                            Icon(imageVector = Icons.Default.Delete, contentDescription = "Delete")
                        }
                    }
                }
            }

            // Progress Bar (only if running or paused)
            if (!timer.isRinging) {
                Spacer(modifier = Modifier.height(8.dp))
                val progress = if (timer.totalDurationSeconds > 0) {
                    timer.remainingSeconds.toFloat() / timer.totalDurationSeconds.toFloat()
                } else {
                    0f
                }
                LinearProgressIndicator(
                    progress = progress,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)
                )
            }
        }
    }
}

private fun formatTime(secondsLeft: Long): String {
    val h = secondsLeft / 3600
    val m = (secondsLeft % 3600) / 60
    val s = secondsLeft % 60
    return if (h > 0) {
        String.format("%02d:%02d:%02d", h, m, s)
    } else {
        String.format("%02d:%02d", m, s)
    }
}

fun Modifier.maxHeight(maxHeight: androidx.compose.ui.unit.Dp): Modifier = this.heightIn(max = maxHeight)
