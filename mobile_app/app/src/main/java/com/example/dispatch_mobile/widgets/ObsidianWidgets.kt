package com.example.dispatch_mobile.widgets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dispatch_mobile.models.IncidentStatus
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText

/** Primary Monochrome CTA (#F2F3F5 bg / #090A0B ink, 50dp height). */
@Composable
fun ObsidianPrimaryButton(
    label: String,
    onPressed: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    val enabled = onPressed != null && !isLoading
    val shape = RoundedCornerShape(ObsidianRadii.md)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .clickable(enabled = enabled) { onPressed?.invoke() },
        shape = shape,
        color = if (enabled) ObsidianColors.ActionPrimaryBg else ObsidianColors.BgElevated,
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianColors.ActionPrimaryFg,
                )
            } else {
                Text(
                    text = label,
                    style = ObsidianText.panelTitle(
                        color = if (enabled) ObsidianColors.ActionPrimaryFg else ObsidianColors.InkMuted,
                    ).copy(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

/** Smoked Oxblood Emergency CTA (#872326 fill, #A83337 60% hairline border). */
@Composable
fun ObsidianEmergencyButton(
    label: String,
    onPressed: (() -> Unit)?,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
) {
    val enabled = onPressed != null && !isLoading
    val shape = RoundedCornerShape(ObsidianRadii.md)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .clip(shape)
            .clickable(enabled = enabled) { onPressed?.invoke() },
        shape = shape,
        color = if (enabled) ObsidianColors.ActionEmergencyBg else ObsidianColors.BgElevated,
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) ObsidianColors.ActionEmergencyBorder else ObsidianColors.BorderSubtle,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianColors.InkPrimary,
                )
            } else {
                Text(
                    text = label.uppercase(),
                    style = ObsidianText.monoButton(
                        color = if (enabled) ObsidianColors.InkPrimary else ObsidianColors.InkMuted,
                    ),
                )
            }
        }
    }
}

/** Secondary Outlined Obsidian Button (#1B1D21 bg / #272A30 hairline border). */
@Composable
fun ObsidianSecondaryButton(
    label: String,
    onPressed: (() -> Unit)?,
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
) {
    val shape = RoundedCornerShape(ObsidianRadii.md)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .clickable(enabled = onPressed != null) { onPressed?.invoke() },
        shape = shape,
        color = ObsidianColors.BgElevated,
        border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = ObsidianText.panelTitle(color = ObsidianColors.InkPrimary)
                    .copy(fontSize = 13.5.sp),
            )
        }
    }
}

/** Compact severity thermal dot (Penpot S1..S5 color ramp). */
@Composable
fun SeverityDot(
    severity: Int,
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(ObsidianColors.severityColor(severity), CircleShape),
    )
}

/** 5-button segmented severity picker mirroring Penpot `Citizen / Report / Emergency`. */
@Composable
fun SeverityPicker(
    selected: Int,
    onChanged: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (s in 1..5) {
            SeverityTile(
                severity = s,
                isSelected = s == selected,
                onTap = { onChanged(s) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun SeverityTile(
    severity: Int,
    isSelected: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = ObsidianColors.severityColor(severity)
    val shape = RoundedCornerShape(ObsidianRadii.md)
    Surface(
        modifier = modifier
            .height(56.dp)
            .clip(shape)
            .clickable(onClick = onTap),
        shape = shape,
        color = if (isSelected) ObsidianColors.BgElevated else ObsidianColors.BgCanvas,
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = if (isSelected) accent else ObsidianColors.BorderSubtle,
        ),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = "$severity",
                style = ObsidianText.id(
                    color = if (isSelected) ObsidianColors.InkPrimary else ObsidianColors.InkSecondary,
                ).copy(fontSize = 14.sp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            SeverityDot(severity = severity, size = 7.dp)
        }
    }
}

/** 4-step lifecycle stepper: Reported -> Assigned -> On Scene -> Resolved. */
@Composable
fun LifecycleStepper(
    status: IncidentStatus,
    modifier: Modifier = Modifier,
) {
    val labels = listOf("Reported", "Assigned", "On Scene", "Resolved")
    val activeIndex = status.stepIndex

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in labels.indices) {
                StepNode(
                    isCompleted = i < activeIndex || (i == 3 && status == IncidentStatus.RESOLVED),
                    isCurrent = i == activeIndex && status != IncidentStatus.RESOLVED,
                )
                if (i < labels.lastIndex) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(2.dp)
                            .background(
                                if (i < activeIndex) {
                                    if (status == IncidentStatus.RESOLVED) {
                                        ObsidianColors.OperatorAvailable
                                    } else {
                                        ObsidianColors.OperatorBusy
                                    }
                                } else {
                                    ObsidianColors.BorderSubtle
                                },
                            ),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            labels.forEachIndexed { i, label ->
                Text(
                    text = label,
                    modifier = Modifier.width(64.dp),
                    textAlign = when (i) {
                        0 -> TextAlign.Start
                        labels.lastIndex -> TextAlign.End
                        else -> TextAlign.Center
                    },
                    style = ObsidianText.secondary(
                        color = when {
                            i == activeIndex -> ObsidianColors.InkPrimary
                            i < activeIndex -> ObsidianColors.InkSecondary
                            else -> ObsidianColors.InkMuted
                        },
                    ).copy(
                        fontSize = 10.5.sp,
                        fontWeight = if (i == activeIndex) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                )
            }
        }
    }
}

@Composable
private fun StepNode(
    isCompleted: Boolean,
    isCurrent: Boolean,
) {
    when {
        isCompleted -> Box(
            modifier = Modifier
                .size(14.dp)
                .background(ObsidianColors.OperatorAvailable, CircleShape),
        )
        isCurrent -> Box(
            modifier = Modifier
                .size(16.dp)
                .background(ObsidianColors.OperatorBusy, CircleShape)
                .border(2.dp, ObsidianColors.InkPrimary, CircleShape),
        )
        else -> Box(
            modifier = Modifier
                .size(14.dp)
                .background(ObsidianColors.BgCanvas, CircleShape)
                .border(1.5.dp, ObsidianColors.BorderStrong, CircleShape),
        )
    }
}

/** Crisp Matte Obsidian text input matching the Flutter InputDecorationTheme. */
@Composable
fun ObsidianTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = ObsidianText.body(),
    fillColor: Color = ObsidianColors.BgSurface,
    errorText: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 3,
    maxLength: Int? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    trailingIcon: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(ObsidianRadii.md)
    val borderColor = when {
        errorText != null -> ObsidianColors.IncidentS5Marker
        focused -> ObsidianColors.BorderStrong
        else -> ObsidianColors.BorderSubtle
    }
    val borderWidth = if (focused || errorText != null) 1.2.dp else 1.dp

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(fillColor, shape)
                .border(borderWidth, borderColor, shape)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
            Box(modifier = Modifier.weight(1f)) {
                if (value.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = textStyle.copy(color = ObsidianColors.InkMuted),
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = { next ->
                        if (maxLength == null || next.length <= maxLength) {
                            onValueChange(next)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused },
                    textStyle = textStyle,
                    singleLine = singleLine,
                    minLines = minLines,
                    maxLines = maxLines,
                    cursorBrush = SolidColor(ObsidianColors.InkPrimary),
                    keyboardOptions = keyboardOptions,
                    visualTransformation = visualTransformation,
                )
            }
            if (trailingIcon != null) {
                Spacer(modifier = Modifier.width(8.dp))
                trailingIcon()
            }
        }
        if (errorText != null) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = errorText,
                style = ObsidianText.secondary(color = ObsidianColors.IncidentS5Marker)
                    .copy(fontSize = 11.sp),
            )
        }
    }
}
