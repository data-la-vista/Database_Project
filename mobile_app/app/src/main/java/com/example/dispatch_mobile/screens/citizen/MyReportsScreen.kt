package com.example.dispatch_mobile.screens.citizen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dispatch_mobile.models.IncidentRecord
import com.example.dispatch_mobile.models.IncidentStatus
import com.example.dispatch_mobile.services.ApiException
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.utils.Formatters
import com.example.dispatch_mobile.widgets.ObsidianEmergencyButton
import com.example.dispatch_mobile.widgets.ObsidianSecondaryButton
import com.example.dispatch_mobile.widgets.SeverityDot
import kotlinx.coroutines.launch

/**
 * Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / History / My Reports`.
 *
 * Displays the citizen's active reports (tappable to jump into `LiveTrackerScreen`)
 * and resolved history loaded from `GET /api/incidents/mine`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyReportsScreen(
    services: AppServices,
    onBack: () -> Unit,
    onOpenTracker: (IncidentRecord) -> Unit,
    onReportNew: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var incidents by remember { mutableStateOf<List<IncidentRecord>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    suspend fun loadReports(pullRefresh: Boolean = false) {
        if (pullRefresh) {
            isRefreshing = true
        } else {
            isLoading = true
        }
        errorMessage = null
        try {
            incidents = services.incidentService.getMyIncidents()
        } catch (e: ApiException) {
            errorMessage = e.message
        } catch (_: Exception) {
            errorMessage = "Failed to load your reports. Pull to retry."
        } finally {
            isLoading = false
            isRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        loadReports()
    }

    val active = incidents.filter { it.isActive }
    val resolved = incidents.filter { !it.isActive }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas)
            .safeDrawingPadding(),
    ) {
        // Top bar matching Penpot (← Map | My Reports | N TOTAL + Sign out)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .background(ObsidianColors.BgCanvas)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back to map",
                    tint = ObsidianColors.InkSecondary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Map",
                    style = ObsidianText.secondary(color = ObsidianColors.InkSecondary),
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "My Reports",
                    style = ObsidianText.panelTitle().copy(fontSize = 16.sp),
                )
            }
            Text(
                text = "${incidents.size} TOTAL",
                style = ObsidianText.timestamp(color = ObsidianColors.InkMuted),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Logout,
                contentDescription = "Sign Out",
                tint = ObsidianColors.InkMuted,
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .clickable { services.authService.logout() }
                    .padding(8.dp),
            )
        }
        HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)

        // Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                isLoading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(
                        color = ObsidianColors.InkPrimary,
                        strokeWidth = 2.dp,
                    )
                }

                errorMessage != null -> Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = errorMessage.orEmpty(),
                            textAlign = TextAlign.Center,
                            style = ObsidianText.secondary(color = ObsidianColors.InkSecondary),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        ObsidianSecondaryButton(
                            label = "Retry",
                            height = 40.dp,
                            onPressed = { scope.launch { loadReports() } },
                            modifier = Modifier.width(140.dp),
                        )
                    }
                }

                else -> PullToRefreshBox(
                    isRefreshing = isRefreshing,
                    onRefresh = { scope.launch { loadReports(pullRefresh = true) } },
                    modifier = Modifier.fillMaxSize(),
                ) {
                    if (incidents.isEmpty()) {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            item {
                                Spacer(modifier = Modifier.height(80.dp))
                                Text(
                                    text = "No emergency reports yet.",
                                    textAlign = TextAlign.Center,
                                    style = ObsidianText.panelTitle(),
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Tap below whenever you need rapid response dispatch.",
                                    textAlign = TextAlign.Center,
                                    style = ObsidianText.secondary(),
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            if (active.isNotEmpty()) {
                                item {
                                    Text(
                                        text = "ACTIVE REPORT (${active.size})",
                                        style = ObsidianText.section(),
                                    )
                                }
                                items(active, key = { "active-${it.incidentId}" }) { inc ->
                                    ActiveReportCard(
                                        incident = inc,
                                        onTap = { onOpenTracker(inc) },
                                    )
                                }
                                item { Spacer(modifier = Modifier.height(4.dp)) }
                            }

                            item {
                                Column {
                                    Text(
                                        text = "RESOLVED HISTORY (${resolved.size})",
                                        style = ObsidianText.section(),
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)
                                }
                            }

                            if (resolved.isEmpty()) {
                                item {
                                    Text(
                                        text = "No resolved reports yet.",
                                        style = ObsidianText.secondary(color = ObsidianColors.InkMuted),
                                        modifier = Modifier.padding(vertical = 8.dp),
                                    )
                                }
                            } else {
                                items(resolved, key = { "resolved-${it.incidentId}" }) { inc ->
                                    ResolvedReportRow(
                                        incident = inc,
                                        onTap = { onOpenTracker(inc) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Pinned bottom emergency CTA
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 16.dp),
        ) {
            ObsidianEmergencyButton(
                label = "Report New Emergency",
                onPressed = onReportNew,
            )
        }
    }
}

@Composable
private fun ActiveReportCard(
    incident: IncidentRecord,
    onTap: () -> Unit,
) {
    val borderColor = if (incident.status == IncidentStatus.PENDING) {
        ObsidianColors.OperatorStale
    } else {
        ObsidianColors.OperatorBusy
    }
    val assignment = incident.assignment
    val footerText = if (assignment != null) {
        val state = if (incident.status == IncidentStatus.ARRIVED) "on scene" else "en route"
        "${Formatters.operatorCode(assignment.operatorId)} ${assignment.operatorName} $state  •  Tap to track live →"
    } else {
        "Searching for nearest available unit  •  Tap to track live →"
    }
    val shape = RoundedCornerShape(ObsidianRadii.lg)

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(onClick = onTap),
        shape = shape,
        color = ObsidianColors.BgSurface,
        border = BorderStroke(1.2.dp, borderColor),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeverityDot(severity = incident.severity)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "S${incident.severity} ${ObsidianColors.severityLabel(incident.severity)}  •  " +
                        Formatters.incidentCode(incident.incidentId),
                    style = ObsidianText.id(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = incident.status.wireValue,
                    style = ObsidianText.timestamp(color = borderColor)
                        .copy(fontWeight = FontWeight.Bold),
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = incident.description,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = ObsidianText.body(),
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = footerText,
                style = ObsidianText.timestamp(color = borderColor),
            )
        }
    }
}

@Composable
private fun ResolvedReportRow(
    incident: IncidentRecord,
    onTap: () -> Unit,
) {
    val assignment = incident.assignment
    val resolvedDate = assignment?.resolvedAt ?: incident.createdAt
    val responseMs = incident.responseDurationMs
    val metaParts = buildList {
        if (resolvedDate != null) add("RESOLVED ${Formatters.shortDate(resolvedDate)}")
        if (responseMs != null) add("Response ${Formatters.mmSs(responseMs)}")
        if (assignment != null) add(Formatters.operatorCode(assignment.operatorId))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onTap),
    ) {
        Column(modifier = Modifier.padding(vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SeverityDot(severity = incident.severity)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "S${incident.severity} ${ObsidianColors.severityLabel(incident.severity)}  •  " +
                        Formatters.incidentCode(incident.incidentId),
                    style = ObsidianText.id(),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = "RESOLVED",
                    style = ObsidianText.timestamp(color = ObsidianColors.OperatorAvailable)
                        .copy(fontWeight = FontWeight.Bold),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = incident.description,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = ObsidianText.secondary(color = ObsidianColors.InkSecondary),
            )
            if (metaParts.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = metaParts.joinToString("  •  "),
                    style = ObsidianText.timestamp(color = ObsidianColors.InkMuted),
                )
            }
        }
        HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)
    }
}
