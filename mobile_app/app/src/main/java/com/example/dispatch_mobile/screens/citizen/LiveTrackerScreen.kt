package com.example.dispatch_mobile.screens.citizen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.models.AssignedOperatorSummary
import com.example.dispatch_mobile.models.IncidentRecord
import com.example.dispatch_mobile.models.IncidentStatus
import com.example.dispatch_mobile.models.WsEvent
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.services.WsConnectionState
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.utils.Formatters
import com.example.dispatch_mobile.widgets.LifecycleStepper
import com.example.dispatch_mobile.widgets.ObsidianSecondaryButton
import com.example.dispatch_mobile.widgets.SeverityDot
import com.example.dispatch_mobile.widgets.addCasedRoutePolylines
import com.example.dispatch_mobile.widgets.bearingRadians
import com.example.dispatch_mobile.widgets.createIncidentPinDrawable
import com.example.dispatch_mobile.widgets.createOperatorChevronDrawable
import com.example.dispatch_mobile.widgets.dispatchTileSource
import com.example.dispatch_mobile.widgets.orthogonalRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.util.Locale

/**
 * Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / Tracker / Live Mission`.
 *
 * Updates live via `WsClient.onEvent` AND automatically polls
 * `GET /api/incidents/{id}` every [AppConfig.TRACKER_POLL_INTERVAL_MS] when WS is
 * disconnected, while fetching real street routes from OSRM.
 */
@Composable
fun LiveTrackerScreen(
    services: AppServices,
    initialIncident: IncidentRecord,
    onOpenMyReportsReplacing: () -> Unit,
    onReportAnother: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current

    var incident by remember { mutableStateOf(initialIncident) }
    var route by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var routedFrom by remember { mutableStateOf<GeoPoint?>(null) }
    var routedAtMs by remember { mutableLongStateOf(0L) }
    var lastWsLocationAtMs by remember { mutableLongStateOf(0L) }
    var hasFittedBounds by remember { mutableStateOf(false) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val wsState by services.wsClient.connectionState.collectAsState()

    val mapView = remember {
        MapView(context).apply {
            setTileSource(dispatchTileSource())
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0
            controller.setZoom(15.2)
            controller.setCenter(initialIncident.location)
            setBackgroundColor(ObsidianColors.MapLand.toArgb())
        }
    }

    fun fitCameraToMission() {
        val opLocation = incident.assignment?.location ?: return
        try {
            val bounds = BoundingBox.fromGeoPoints(listOf(incident.location, opLocation))
            val density = context.resources.displayMetrics.density
            val paddingPx = (64 * density).toInt()
            mapView.post {
                try {
                    mapView.zoomToBoundingBox(bounds, true, paddingPx, 16.5, 350L)
                    hasFittedBounds = true
                } catch (_: Exception) {
                    // Map may not be laid out yet on first frame.
                }
            }
        } catch (_: Exception) {
            // Map may not be laid out yet on first frame.
        }
    }

    fun updateRoute() {
        val from = incident.assignment?.location ?: return
        if (!incident.isActive) return
        val currentMs = System.currentTimeMillis()
        // Stay within the public OSRM demo server's rate limits.
        if (currentMs - routedAtMs < 5_000L) return
        val prev = routedFrom
        if (prev != null && prev.distanceToAsDouble(from) < 30.0) return

        routedAtMs = currentMs
        val target = incident.location
        scope.launch {
            val points = services.routeService.fetch(from, target) ?: return@launch
            route = points
            routedFrom = from
        }
    }

    suspend fun refreshFromRest() {
        try {
            val latest = services.incidentService.getIncidentById(incident.incidentId)
            val prevLoc = incident.assignment?.location
            val nextLoc = latest.assignment?.location
            val assignmentChanged = prevLoc?.latitude != nextLoc?.latitude ||
                prevLoc?.longitude != nextLoc?.longitude ||
                latest.status != incident.status
            incident = latest
            updateRoute()
            if (assignmentChanged && !hasFittedBounds) {
                fitCameraToMission()
            }
        } catch (_: Exception) {
            // Transient polling errors shouldn't disrupt the live view.
        }
    }

    // Immediate refresh in case assignment landed right after POST return.
    LaunchedEffect(Unit) {
        refreshFromRest()
    }

    // Events sent while disconnected are lost, so re-read on every (re)connect.
    LaunchedEffect(wsState) {
        if (wsState == WsConnectionState.CONNECTED) {
            refreshFromRest()
        }
    }

    // Subscribe to real-time WebSocket events.
    LaunchedEffect(services.wsClient) {
        services.wsClient.onEvent.collect { event ->
            val sameIncident = event.incidentId == incident.incidentId
            val currentAssignment = incident.assignment
            val sameOperator = currentAssignment != null &&
                event.operatorId == currentAssignment.operatorId

            if (event.type == WsEvent.OPERATOR_LOCATION && sameOperator && incident.isActive) {
                val lat = event.operatorLatitude
                val lon = event.operatorLongitude
                if (lat != null && lon != null) {
                    lastWsLocationAtMs = System.currentTimeMillis()
                    incident = incident.copy(
                        assignment = AssignedOperatorSummary(
                            assignmentId = currentAssignment.assignmentId,
                            operatorId = currentAssignment.operatorId,
                            operatorName = currentAssignment.operatorName,
                            operatorStatus = event.status ?: currentAssignment.operatorStatus,
                            operatorLatitude = lat,
                            operatorLongitude = lon,
                            assignedAt = currentAssignment.assignedAt,
                            arrivedAt = currentAssignment.arrivedAt,
                            resolvedAt = currentAssignment.resolvedAt,
                        ),
                    )
                }
                updateRoute()
                return@collect
            }

            if (sameIncident && (
                    event.isAssignmentEvent ||
                        event.type == WsEvent.INCIDENT_UPDATED ||
                        event.type == WsEvent.ASSIGNMENT_CLEARED
                    )
            ) {
                refreshFromRest()
            }
        }
    }

    // 1-second UI timer for live elapsed / reported-ago counters.
    LaunchedEffect(incident.isActive) {
        while (incident.isActive) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Smart REST polling fallback (same logic as Flutter LiveTrackerScreen).
    LaunchedEffect(incident.isActive) {
        var pollTicks = 0
        while (incident.isActive) {
            delay(AppConfig.TRACKER_POLL_INTERVAL_MS)
            pollTicks++
            val wsConnected = services.wsClient.connectionState.value == WsConnectionState.CONNECTED
            val hasRecentWsLocation = lastWsLocationAtMs > 0L &&
                (System.currentTimeMillis() - lastWsLocationAtMs) < 10_000L
            val needsLocationPoll = incident.assignment != null && !hasRecentWsLocation
            if (!wsConnected || needsLocationPoll || pollTicks % 5 == 0) {
                refreshFromRest()
            }
        }
    }

    // Keep map overlays synced with live incident, operator, and OSRM route geometry.
    val assignment = incident.assignment
    val opLocation = if (incident.isActive) assignment?.location else null
    val incLocation = incident.location
    val distanceMeters = opLocation?.distanceToAsDouble(incLocation)
    val routePoints = if (opLocation != null && incident.status != IncidentStatus.RESOLVED) {
        if (route.isNotEmpty()) route else orthogonalRoute(opLocation, incLocation)
    } else {
        emptyList()
    }

    LaunchedEffect(incident, opLocation, routePoints) {
        mapView.overlays.clear()
        if (routePoints.isNotEmpty()) {
            addCasedRoutePolylines(mapView, routePoints)
        }

        val incidentMarker = Marker(mapView).apply {
            position = incLocation
            icon = createIncidentPinDrawable(
                context = context,
                severity = incident.severity,
                isPending = incident.status == IncidentStatus.PENDING,
            )
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
            infoWindow = null
        }
        mapView.overlays.add(incidentMarker)

        if (opLocation != null && assignment != null) {
            val label = Formatters.operatorCode(assignment.operatorId) +
                (distanceMeters?.let { " • ${Formatters.distanceMeters(it)}" } ?: "")
            val operatorMarker = Marker(mapView).apply {
                position = opLocation
                icon = createOperatorChevronDrawable(
                    context = context,
                    colorArgb = ObsidianColors.OperatorBusy.toArgb(),
                    label = label,
                    headingRadians = bearingRadians(opLocation, incLocation),
                )
                setAnchor(Marker.ANCHOR_CENTER, 0.80f)
                infoWindow = null
            }
            mapView.overlays.add(operatorMarker)
        }
        mapView.invalidate()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    if (opLocation != null && !hasFittedBounds) {
                        fitCameraToMission()
                    }
                }
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    val severityLabel = ObsidianColors.severityLabel(incident.severity)
    val startMs = incident.createdAt?.time ?: nowMs
    val endMs = if (incident.status == IncidentStatus.RESOLVED) {
        assignment?.resolvedAt?.time ?: assignment?.arrivedAt?.time ?: nowMs
    } else {
        nowMs
    }
    val elapsedMs = (endMs - startMs).coerceAtLeast(0L)
    val headline = when (incident.status) {
        IncidentStatus.PENDING -> "Finding Nearest Unit…"
        IncidentStatus.ASSIGNED -> "Unit Assigned — On the Way"
        IncidentStatus.ARRIVED -> "Unit Arrived — On Scene"
        IncidentStatus.RESOLVED -> "Incident Resolved"
    }
    val isWsLive = wsState == WsConnectionState.CONNECTED
    val dotColor = if (incident.status == IncidentStatus.RESOLVED || isWsLive) {
        ObsidianColors.OperatorAvailable
    } else {
        ObsidianColors.OperatorStale
    }
    val modeLabel = if (incident.status == IncidentStatus.RESOLVED) {
        "CLOSED"
    } else if (isWsLive) {
        "LIVE"
    } else {
        "SYNC"
    }
    val maxSheetHeight = (config.screenHeightDp * 0.60f).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas),
    ) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier.fillMaxSize(),
            )

            // Attribution chip
            Text(
                text = "© OpenStreetMap / CARTO",
                style = ObsidianText.timestamp(color = ObsidianColors.InkMuted).copy(fontSize = 9.sp),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 8.dp)
                    .background(
                        ObsidianColors.BgCanvas.copy(alpha = 0.72f),
                        RoundedCornerShape(3.dp),
                    )
                    .padding(horizontal = 5.dp, vertical = 2.dp),
            )

            // Top Floating Incident Status Bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 10.dp, end = 16.dp)
                    .background(
                        ObsidianColors.BgSurface.copy(alpha = 0.95f),
                        RoundedCornerShape(ObsidianRadii.lg),
                    )
                    .border(
                        1.dp,
                        ObsidianColors.BorderSubtle,
                        RoundedCornerShape(ObsidianRadii.lg),
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, CircleShape),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "INCIDENT ${Formatters.incidentCode(incident.incidentId)}  •  $modeLabel",
                        style = ObsidianText.id(),
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Reported ${Formatters.mmSs(elapsedMs)} ago",
                        style = ObsidianText.timestamp(),
                    )
                }
                val chipShape = RoundedCornerShape(ObsidianRadii.sm)
                Surface(
                    modifier = Modifier
                        .clip(chipShape)
                        .clickable(onClick = onOpenMyReportsReplacing),
                    shape = chipShape,
                    color = ObsidianColors.BgElevated,
                    border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
                ) {
                    Text(
                        text = "My Reports",
                        style = ObsidianText.secondary(color = ObsidianColors.InkPrimary)
                            .copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }

            // Fit camera button when operator location is present
            if (opLocation != null) {
                val btnShape = RoundedCornerShape(ObsidianRadii.md)
                Surface(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 14.dp)
                        .size(40.dp)
                        .clip(btnShape)
                        .clickable { fitCameraToMission() },
                    shape = btnShape,
                    color = ObsidianColors.BgSurface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Filled.CenterFocusStrong,
                            contentDescription = "Fit mission bounds",
                            tint = ObsidianColors.InkPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Bottom Live Mission Sheet (matches Penpot 07)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .background(ObsidianColors.BgSurface)
                .border(1.dp, ObsidianColors.BorderSubtle)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = headline,
                    style = ObsidianText.screenTitle().copy(fontSize = 18.sp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = Formatters.mmSs(elapsedMs),
                    style = ObsidianText.kpi(
                        color = if (incident.status == IncidentStatus.RESOLVED) {
                            ObsidianColors.OperatorAvailable
                        } else {
                            ObsidianColors.OperatorBusy
                        },
                    ).copy(fontSize = 16.sp),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))

            LifecycleStepper(status = incident.status)
            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)
            Spacer(modifier = Modifier.height(16.dp))

            // Assigned operator strip
            if (assignment != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(ObsidianColors.BgElevated, RoundedCornerShape(ObsidianRadii.md))
                            .border(1.dp, ObsidianColors.BorderStrong, RoundedCornerShape(ObsidianRadii.md)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = Formatters.initials(assignment.operatorName),
                            style = ObsidianText.id().copy(fontSize = 13.sp),
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = assignment.operatorName,
                            style = ObsidianText.panelTitle(),
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val statusTag = when (incident.status) {
                            IncidentStatus.ARRIVED -> "ON SCENE"
                            IncidentStatus.RESOLVED -> "COMPLETED"
                            else -> "EN ROUTE"
                        }
                        Text(
                            text = "RESPONSE UNIT ${Formatters.operatorCode(assignment.operatorId)}  •  $statusTag",
                            style = ObsidianText.timestamp(
                                color = if (incident.status == IncidentStatus.RESOLVED) {
                                    ObsidianColors.OperatorAvailable
                                } else {
                                    ObsidianColors.OperatorBusy
                                },
                            ),
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(ObsidianColors.BgElevated, RoundedCornerShape(ObsidianRadii.md))
                            .border(1.dp, ObsidianColors.BorderSubtle, RoundedCornerShape(ObsidianRadii.md)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianColors.OperatorStale,
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Awaiting Available Unit",
                            style = ObsidianText.panelTitle(),
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        val priorityText = String.format(Locale.US, "%.1f", incident.effectivePriority)
                        Text(
                            text = "AUTO-DISPATCH QUEUE  •  PRIORITY $priorityText",
                            style = ObsidianText.timestamp(color = ObsidianColors.OperatorStale),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)
            Spacer(modifier = Modifier.height(14.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                SeverityDot(severity = incident.severity)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "S${incident.severity} $severityLabel  •  " +
                        Formatters.coords(incident.latitude, incident.longitude),
                    style = ObsidianText.timestamp(color = ObsidianColors.InkSecondary),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = incident.description,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = ObsidianText.secondary(color = ObsidianColors.InkSecondary),
            )

            Spacer(modifier = Modifier.height(20.dp))
            ObsidianSecondaryButton(
                label = "Report Another Emergency",
                onPressed = onReportAnother,
            )
        }
    }
}
