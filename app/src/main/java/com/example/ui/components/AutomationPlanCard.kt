package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Launch
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ActionType
import com.example.model.AutomationStep
import com.example.model.StepStatus
import com.example.ui.theme.BioEmerald
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.MayraIris

@Composable
fun AutomationPlanCard(
    steps: List<AutomationStep>,
    onRunStep: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "EXECUTION PIPELINE (${steps.size} STEPS)",
                style = MaterialTheme.typography.labelSmall,
                color = JarvisCyan
            )

            steps.forEachIndexed { index, step ->
                AutomationStepRow(
                    index = index + 1,
                    step = step,
                    onRun = { onRunStep(step.stepId) }
                )
            }
        }
    }
}

@Composable
private fun AutomationStepRow(
    index: Int,
    step: AutomationStep,
    onRun: () -> Unit
) {
    val statusColor = when (step.status) {
        StepStatus.PENDING -> JarvisCyan
        StepStatus.RUNNING -> MayraIris
        StepStatus.DONE -> BioEmerald
        StepStatus.FAILED -> CrimsonAlert
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = MaterialTheme.shapes.small,
        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.28f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = actionIcon(step.actionType),
                contentDescription = step.actionType.label,
                tint = statusColor,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$index. ${step.title}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = step.statusNote.ifBlank { step.actionType.label }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = statusColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            when (step.status) {
                StepStatus.RUNNING -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MayraIris,
                        strokeWidth = 2.dp
                    )
                }
                StepStatus.DONE -> {
                    if (step.actionType.isInternalCloudAction) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Completed",
                            tint = BioEmerald,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        FilledTonalButton(
                            onClick = onRun,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .height(36.dp)
                                .testTag("relaunch_step_${step.stepId}"),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = BioEmerald.copy(alpha = 0.16f),
                                contentColor = BioEmerald
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Launch,
                                contentDescription = "Re-launch",
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Open", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                StepStatus.FAILED -> {
                    FilledTonalButton(
                        onClick = onRun,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("retry_step_${step.stepId}"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = CrimsonAlert.copy(alpha = 0.18f),
                            contentColor = CrimsonAlert
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = "Retry step",
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Retry", style = MaterialTheme.typography.labelSmall)
                    }
                }
                StepStatus.PENDING -> {
                    FilledTonalButton(
                        onClick = onRun,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("run_step_${step.stepId}"),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = JarvisCyan.copy(alpha = 0.18f),
                            contentColor = JarvisCyan
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "Execute step",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Run", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

private fun actionIcon(type: ActionType): ImageVector = when (type) {
    ActionType.CREATE_TASK -> Icons.Rounded.TaskAlt
    ActionType.SAVE_NOTE -> Icons.Rounded.NoteAdd
    ActionType.SAVE_ROUTINE -> Icons.Rounded.AutoMode
    ActionType.SET_ALARM -> Icons.Rounded.Alarm
    ActionType.SET_TIMER -> Icons.Rounded.Timer
    ActionType.CREATE_CALENDAR_EVENT -> Icons.Rounded.CalendarMonth
    ActionType.SEND_MESSAGE -> Icons.Rounded.Sms
    ActionType.COMPOSE_EMAIL -> Icons.Rounded.Email
    ActionType.DIAL_NUMBER -> Icons.Rounded.Call
    ActionType.WEB_SEARCH -> Icons.Rounded.Public
    ActionType.MAPS_NAVIGATE -> Icons.Rounded.Map
    ActionType.OPEN_SETTINGS -> Icons.Rounded.Settings
    ActionType.PLAY_MEDIA -> Icons.Rounded.MusicNote
}
