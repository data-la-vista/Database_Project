package com.example.dispatch_mobile.screens.operator

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.models.ActiveAssignmentResponse
import com.example.dispatch_mobile.models.IncidentStatus
import com.example.dispatch_mobile.models.UserSummary
import com.example.dispatch_mobile.models.WsEvent
import com.example.dispatch_mobile.services.ApiException
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.services.WsConnectionState
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.utils.Formatters
import com.example.dispatch_mobile.widgets.LifecycleStepper
import com.example.dispatch_mobile.widgets.ObsidianPrimaryButton
import com.example.dispatch_mobile.widgets.ObsidianSecondaryButton
import com.example.dispatch_mobile.widgets.SeverityDot
import com.example.dispatch_mobile.widgets.addCasedRoutePolylines
import com.example.dispatch_mobile.widgets.bearingRadians
import com.example.dispatch_mobile.widgets.createIncidentPinDrawable
import com.example.dispatch_mobile.widgets.createOperatorChevronDrawable
import com.example.dispatch_mobile.widgets.dispatchTileSource
import com.example.dispatch_mobile.widgets.orthogonalRoute
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.launch
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import java.util.Locale

private const val GPS_STREAM_INTERVAL_MS = 2_500L
private const val ROUTE_REFRESH_MIN_METERS = 25.0
private const val ROUTE_REFRESH_MIN_MS = 10_000L

/**
 * Full Operator Field Unit Screen (replaces `OperatorPlaceholderScreen`).
 *
 * Features:
 * - Duty toggle (`AVAILABLE` / `OFF_DUTY`) synced with `POST /api/operators/duty/on|off`
 * - Lifecycle-aware 2.5s GPS streaming (`POST /api/operators/location`) active ONLY while on duty
 *   and in foreground (cancels cleanly on off-duty, background, or screen disposal)
 * - Live OpenStreetMap (`osmdroid`) view showing operator chevron, assigned incident pin, and
 *   real street route via OSRM (`RouteService`)
 * - Real-time WebSocket assignment pushes (`ASSIGNMENT_CREATED`) with REST fallback polling
 * - State-guarded **Arrive** (`ASSIGNED -> ARRIVED`) and **Resolve** (`ARRIVED -> RESOLVED`)
 *   actions with chain-dispatch handoff when another incident is waiting
 */
@Composable
fun OperatorScreen(
    services: AppServices,
    user: UserSummary,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current

    var operatorStatus by remember { mutableStateOf("OFF_DUTY") }
    var activeAssignment by remember { mutableStateOf<ActiveAssignmentResponse?>(null) }

    var operatorLocation by remember { mutableStateOf(AppConfig.defaultCenter) }
    var hasLiveGps by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(services.locationService.hasLocationPermission())
    }
    var permissionDeniedForever by remember { mutableStateOf(false) }
    var gpsBannerMessage by remember { mutableStateOf<String?>(null) }
    var lastGpsSentAtMs by remember { mutableLongStateOf(0L) }
    var gpsPingCount by remember { mutableIntStateOf(0) }

    var routePoints by remember { mutableStateOf<List<GeoPoint>>(emptyList()) }
    var routedFrom by remember { mutableStateOf<GeoPoint?>(null) }
    var routedForIncidentId by remember { mutableIntStateOf(-1) }
    var routedAtMs by remember { mutableLongStateOf(0L) }
    var hasFittedBounds by remember { mutableStateOf(false) }

    var isHydrating by remember { mutableStateOf(true) }
    var isDutyLoading by remember { mutableStateOf(false) }
    var isActionLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var noticeMessage by remember { mutableStateOf<String?>(null) }
    var isForeground by remember { mutableStateOf(true) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }

    val wsState by services.wsClient.connectionState.collectAsState()
    val isOnDuty = operatorStatus != "OFF_DUTY"

    val mapView = remember {
        MapView(context).apply {
            setTileSource(dispatchTileSource())
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 4.0
            maxZoomLevel = 19.0
            controller.setZoom(AppConfig.DEFAULT_ZOOM)
            controller.setCenter(AppConfig.defaultCenter)
            setBackgroundColor(ObsidianColors.MapLand.toArgb())
        }
    }

    fun fitCameraToMissionOrSelf(assignment: ActiveAssignmentResponse?, self: GeoPoint) {
        if (assignment != null) {
            val inc = assignment.incidentLocation
            val north = maxOf(self.latitude, inc.latitude) + 0.0025
            val south = minOf(self.latitude, inc.latitude) - 0.0025
            val east = maxOf(self.longitude, inc.longitude) + 0.0025
            val west = minOf(self.longitude, inc.longitude) - 0.0025
            mapView.post {
                try {
                    mapView.zoomToBoundingBox(BoundingBox(north, east, south, west), true, 96)
                } catch (_: Exception) {
                    mapView.controller.animateTo(inc)
                }
            }
        } else {
            mapView.controller.animateTo(self)
        }
    }

    suspend fun refreshRouteIfNeeded(assignment: ActiveAssignmentResponse?, from: GeoPoint, force: Boolean = false) {
        if (assignment == null) {
            routePoints = emptyList()
            routedFrom = null
            routedForIncidentId = -1
            return
        }
        val to = assignment.incidentLocation
        val now = System.currentTimeMillis()
        val movedMeters = routedFrom?.distanceToAsDouble(from) ?: Double.MAX_VALUE
        val needsRefresh = force ||
            routedForIncidentId != assignment.incidentId ||
            routePoints.isEmpty() ||
            (movedMeters >= ROUTE_REFRESH_MIN_METERS && now - routedAtMs >= ROUTE_REFRESH_MIN_MS)

        if (!needsRefresh) return

        // Show clean orthogonal fallback immediately until OSRM returns.
        if (routePoints.isEmpty() || routedForIncidentId != assignment.incidentId) {
            routePoints = orthogonalRoute(from, to)
        }
        routedFrom = from
        routedForIncidentId = assignment.incidentId
        routedAtMs = now

        val osrm = services.routeService.fetch(from = from, to = to)
        if (!osrm.isNullOrEmpty() && activeAssignment?.incidentId == assignment.incidentId) {
            routePoints = osrm
        }
    }

    suspend fun hydrateActiveAssignment(autoFit: Boolean = false) {
        try {
            val current = services.operatorService.getMyAssignment()
            activeAssignment = current
            if (current != null) {
                operatorStatus = "BUSY"
                refreshRouteIfNeeded(current, operatorLocation, force = autoFit)
                if (autoFit || !hasFittedBounds) {
                    hasFittedBounds = true
                    fitCameraToMissionOrSelf(current, operatorLocation)
                }
            } else if (operatorStatus == "BUSY") {
                operatorStatus = "AVAILABLE"
                routePoints = emptyList()
                hasFittedBounds = false
            }
        } catch (e: ApiException) {
            errorMessage = e.message
        } catch (_: Exception) {
            errorMessage = "Unable to sync active mission with server."
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        hasLocationPermission = granted
        if (granted) {
            permissionDeniedForever = false
            gpsBannerMessage = null
            scope.launch {
                val fix = services.locationService.getCurrentLocation(operatorLocation)
                operatorLocation = fix.point
                hasLiveGps = fix.isLiveGps
                gpsBannerMessage = fix.errorMessage
                if (activeAssignment == null) {
                    mapView.controller.animateTo(fix.point)
                }
            }
        } else {
            val activity = context.findActivity()
            val canAskAgain = activity != null &&
                ActivityCompat.shouldShowRequestPermissionRationale(
                    activity,
                    Manifest.permission.ACCESS_FINE_LOCATION,
                )
            permissionDeniedForever = !canAskAgain
            gpsBannerMessage = if (permissionDeniedForever) {
                "Location permission permanently denied. Enable in Settings to stream live GPS."
            } else {
                "Location permission denied. Tap Retry to stream live GPS."
            }
        }
    }

    fun requestGpsPermissionOrFix() {
        if (!services.locationService.hasLocationPermission()) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
            return
        }
        hasLocationPermission = true
        scope.launch {
            val fix = services.locationService.getCurrentLocation(operatorLocation)
            operatorLocation = fix.point
            hasLiveGps = fix.isLiveGps
            gpsBannerMessage = fix.errorMessage
            mapView.controller.animateTo(fix.point)
        }
    }

    fun toggleDuty(targetOnDuty: Boolean) {
        if (isDutyLoading || isActionLoading) return
        if (!targetOnDuty && activeAssignment != null) {
            errorMessage = "Complete your active mission before going off duty."
            return
        }
        errorMessage = null
        noticeMessage = null
        isDutyLoading = true
        scope.launch {
            try {
                if (targetOnDuty) {
                    val fix = services.locationService.getCurrentLocation(
                        fallback = operatorLocation,
                        permissionDeniedForever = permissionDeniedForever,
                    )
                    operatorLocation = fix.point
                    hasLiveGps = fix.isLiveGps
                    gpsBannerMessage = fix.errorMessage

                    val resp = services.operatorService.goOnDuty(
                        latitude = operatorLocation.latitude,
                        longitude = operatorLocation.longitude,
                    )
                    operatorStatus = resp.status
                    lastGpsSentAtMs = System.currentTimeMillis()
                    if (resp.status == "BUSY" || resp.assignmentsTriggered > 0) {
                        hydrateActiveAssignment(autoFit = true)
                        noticeMessage = "On duty — incident assigned immediately."
                    } else {
                        noticeMessage = "On duty — streaming GPS every 2.5s."
                    }
                } else {
                    val resp = services.operatorService.goOffDuty()
                    operatorStatus = resp.status
                    activeAssignment = null
                    routePoints = emptyList()
                    noticeMessage = "Off duty — GPS streaming stopped."
                }
            } catch (e: ApiException) {
                errorMessage = e.message
            } catch (_: Exception) {
                errorMessage = "Network error while updating duty status."
            } finally {
                isDutyLoading = false
            }
        }
    }

    fun performArrive() {
        val mission = activeAssignment ?: return
        if (isActionLoading || mission.incidentStatus != IncidentStatus.ASSIGNED) return
        errorMessage = null
        noticeMessage = null
        isActionLoading = true
        scope.launch {
            try {
                val resp = services.operatorService.markArrived(mission.assignmentId)
                operatorStatus = resp.operatorStatus
                activeAssignment = mission.copy(incidentStatus = resp.incidentStatus)
                noticeMessage = "Marked ON SCENE for ${Formatters.incidentCode(mission.incidentId)}."
            } catch (e: ApiException) {
                errorMessage = e.message
                hydrateActiveAssignment()
            } catch (_: Exception) {
                errorMessage = "Failed to mark arrived. Please retry."
            } finally {
                isActionLoading = false
            }
        }
    }

    fun performResolve() {
        val mission = activeAssignment ?: return
        if (isActionLoading || mission.incidentStatus != IncidentStatus.ARRIVED) return
        errorMessage = null
        noticeMessage = null
        isActionLoading = true
        scope.launch {
            try {
                val resp = services.operatorService.markResolved(mission.assignmentId)
                operatorStatus = resp.operatorStatus
                if (resp.nextAssignmentsTriggered > 0 || resp.operatorStatus == "BUSY") {
                    hasFittedBounds = false
                    hydrateActiveAssignment(autoFit = true)
                    noticeMessage = "Resolved ${Formatters.incidentCode(mission.incidentId)} — next mission dispatched!"
                } else {
                    activeAssignment = null
                    routePoints = emptyList()
                    hasFittedBounds = false
                    noticeMessage = "Resolved ${Formatters.incidentCode(mission.incidentId)} — back on standby."
                }
            } catch (e: ApiException) {
                errorMessage = e.message
                hydrateActiveAssignment()
            } catch (_: Exception) {
                errorMessage = "Failed to resolve incident. Please retry."
            } finally {
                isActionLoading = false
            }
        }
    }

    // Lifecycle observer: pause/resume osmdroid AND pause GPS stream in background.
    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START, Lifecycle.Event.ON_RESUME -> {
                    isForeground = true
                    hasLocationPermission = services.locationService.hasLocationPermission()
                    mapView.onResume()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    mapView.onPause()
                }
                Lifecycle.Event.ON_STOP -> {
                    isForeground = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    // Initial bootstrap: request GPS permission/fix & hydrate any in-progress assignment.
    LaunchedEffect(Unit) {
        if (!services.locationService.hasLocationPermission()) {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        } else {
            val fix = services.locationService.getCurrentLocation(operatorLocation)
            operatorLocation = fix.point
            hasLiveGps = fix.isLiveGps
            gpsBannerMessage = fix.errorMessage
        }
        hydrateActiveAssignment(autoFit = true)
        isHydrating = false
    }

    // 1-second UI clock for elapsed mission time & last-GPS-sent telemetry.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMs = System.currentTimeMillis()
        }
    }

    // Lifecycle-aware 2.5s GPS streaming while ON DUTY and in foreground.
    // Automatically cancels when off-duty, backgrounded, or composable leaves composition.
    LaunchedEffect(isOnDuty, isForeground, hasLocationPermission) {
        if (!isOnDuty || !isForeground) return@LaunchedEffect

        services.locationService
            .locationUpdatesFlow(intervalMs = GPS_STREAM_INTERVAL_MS, fallback = operatorLocation)
            .conflate()
            .collect { fix ->
                operatorLocation = fix.point
                hasLiveGps = fix.isLiveGps
                gpsBannerMessage = fix.errorMessage
                try {
                    services.operatorService.updateLocation(
                        latitude = fix.point.latitude,
                        longitude = fix.point.longitude,
                    )
                    lastGpsSentAtMs = System.currentTimeMillis()
                    gpsPingCount += 1
                } catch (e: ApiException) {
                    gpsBannerMessage = "GPS sync error: ${e.message}"
                } catch (_: Exception) {
                    gpsBannerMessage = "GPS sync paused — retrying on next tick."
                }
                refreshRouteIfNeeded(activeAssignment, fix.point)
            }
    }

    // Real-time WebSocket assignment listener.
    LaunchedEffect(Unit) {
        services.wsClient.onEvent.collect { event ->
            val targetOpId = event.operatorId
            if (event.isAssignmentEvent && (targetOpId == null || targetOpId == user.id)) {
                hasFittedBounds = false
                hydrateActiveAssignment(autoFit = true)
                noticeMessage = "New emergency mission assigned!"
            } else if (event.type == WsEvent.OPERATOR_STATUS && targetOpId == user.id) {
                event.status?.let { newStatus ->
                    operatorStatus = newStatus
                    if (newStatus != "BUSY" && activeAssignment != null) {
                        hydrateActiveAssignment()
                    }
                }
            }
        }
    }

    // Fallback assignment poll ONLY while on duty, idle, and WebSocket is disconnected.
    LaunchedEffect(isOnDuty, activeAssignment?.assignmentId, wsState, isForeground) {
        if (!isOnDuty || !isForeground || activeAssignment != null || wsState == WsConnectionState.CONNECTED) {
            return@LaunchedEffect
        }
        while (true) {
            delay(AppConfig.TRACKER_POLL_INTERVAL_MS)
            hydrateActiveAssignment(autoFit = true)
            if (activeAssignment != null) break
        }
    }

    // Keep map overlays synced with live operator coordinates, incident marker, and street route.
    val statusColor = when (operatorStatus) {
        "AVAILABLE" -> ObsidianColors.OperatorAvailable
        "BUSY" -> ObsidianColors.OperatorBusy
        else -> ObsidianColors.OperatorOffDuty
    }

    LaunchedEffect(operatorLocation, activeAssignment, routePoints, operatorStatus) {
        mapView.overlays.clear()

        val mission = activeAssignment
        if (mission != null && routePoints.size >= 2) {
            addCasedRoutePolylines(mapView, routePoints)
        }

        if (mission != null) {
            val incMarker = Marker(mapView).apply {
                position = mission.incidentLocation
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
                icon = createIncidentPinDrawable(
                    context = context,
                    severity = mission.severity,
                    isPending = false,
                    sizeDp = 46f,
                )
                title = "${Formatters.incidentCode(mission.incidentId)} (S${mission.severity})"
                infoWindow = null
            }
            mapView.overlays.add(incMarker)
        }

        val heading = if (mission != null) {
            bearingRadians(operatorLocation, mission.incidentLocation)
        } else {
            0.0
        }
        val opMarker = Marker(mapView).apply {
            position = operatorLocation
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            icon = createOperatorChevronDrawable(
                context = context,
                colorArgb = statusColor.toArgb(),
                label = "${Formatters.operatorCode(user.id)} • $operatorStatus",
                headingRadians = heading,
            )
            infoWindow = null
        }
        mapView.overlays.add(opMarker)
        mapView.invalidate()
    }

    val sheetMaxHeight = (config.screenHeightDp * 0.50f).dp

    Box(modifier = Modifier.fillMaxSize().background(ObsidianColors.BgCanvas)) {
        // 1. Fullscreen live OSM map
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
        )

        // 2. Top floating telemetry bar (unit ID, WS status, Duty switch, Sign Out)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(ObsidianRadii.lg),
                color = ObsidianColors.BgSurface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .background(statusColor, CircleShape),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${Formatters.operatorCode(user.id)}  •  $operatorStatus",
                            style = ObsidianText.id(color = statusColor),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = user.fullName,
                            style = ObsidianText.timestamp(color = ObsidianColors.InkSecondary),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    // Live WS badge
                    val wsLive = wsState == WsConnectionState.CONNECTED
                    val wsColor = if (wsLive) ObsidianColors.OperatorAvailable else ObsidianColors.OperatorStale
                    Row(
                        modifier = Modifier
                            .background(wsColor.copy(alpha = 0.14f), RoundedCornerShape(ObsidianRadii.sm))
                            .border(1.dp, wsColor.copy(alpha = 0.5f), RoundedCornerShape(ObsidianRadii.sm))
                            .padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(modifier = Modifier.size(6.dp).background(wsColor, CircleShape))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (wsLive) "LIVE" else "SYNC",
                            style = ObsidianText.section(color = wsColor),
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Duty Switch
                    Switch(
                        checked = isOnDuty,
                        enabled = !isDutyLoading && activeAssignment == null,
                        onCheckedChange = { checked -> toggleDuty(checked) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianColors.BgCanvas,
                            checkedTrackColor = ObsidianColors.OperatorAvailable,
                            uncheckedThumbColor = ObsidianColors.InkSecondary,
                            uncheckedTrackColor = ObsidianColors.BgElevated,
                            disabledCheckedTrackColor = ObsidianColors.OperatorBusy.copy(alpha = 0.7f),
                        ),
                    )

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = "OUT",
                        style = ObsidianText.section(color = ObsidianColors.InkSecondary),
                        modifier = Modifier
                            .clip(RoundedCornerShape(ObsidianRadii.sm))
                            .clickable { services.authService.logout() }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
            }

            // Optional GPS permission/status banner
            if (gpsBannerMessage != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(ObsidianRadii.md),
                    color = ObsidianColors.BgSurface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, ObsidianColors.OperatorStale.copy(alpha = 0.7f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = gpsBannerMessage.orEmpty(),
                            style = ObsidianText.secondary(color = ObsidianColors.OperatorStale),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (permissionDeniedForever) "SETTINGS" else "RETRY",
                            style = ObsidianText.section(color = ObsidianColors.InkPrimary),
                            modifier = Modifier
                                .clip(RoundedCornerShape(ObsidianRadii.sm))
                                .clickable {
                                    if (permissionDeniedForever) {
                                        services.locationService.openAppSettings()
                                    } else {
                                        requestGpsPermissionOrFix()
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }

        // 3. Bottom Sheet + Recenter FAB
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable { fitCameraToMissionOrSelf(activeAssignment, operatorLocation) },
                    shape = CircleShape,
                    color = ObsidianColors.BgSurface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, ObsidianColors.BorderStrong),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (activeAssignment != null) {
                                Icons.Default.CenterFocusStrong
                            } else {
                                Icons.Default.MyLocation
                            },
                            contentDescription = "Recenter Map",
                            tint = ObsidianColors.InkPrimary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = sheetMaxHeight),
                shape = RoundedCornerShape(topStart = ObsidianRadii.xl, topEnd = ObsidianRadii.xl),
                color = ObsidianColors.BgSurface,
                border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                ) {
                    // Drag handle pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .width(36.dp)
                            .height(3.dp)
                            .background(ObsidianColors.BorderStrong, CircleShape),
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    if (errorMessage != null) {
                        InlineBanner(
                            message = errorMessage!!,
                            accent = ObsidianColors.IncidentS5Marker,
                            onDismiss = { errorMessage = null },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    } else if (noticeMessage != null) {
                        InlineBanner(
                            message = noticeMessage!!,
                            accent = ObsidianColors.OperatorAvailable,
                            onDismiss = { noticeMessage = null },
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    if (isHydrating) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = ObsidianColors.OperatorBusy,
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "Syncing operator status...",
                                style = ObsidianText.secondary(),
                            )
                        }
                    } else {
                        val mission = activeAssignment
                        if (mission == null) {
                            StandbyPanel(
                                operatorStatus = operatorStatus,
                                isOnDuty = isOnDuty,
                                isDutyLoading = isDutyLoading,
                                operatorLocation = operatorLocation,
                                hasLiveGps = hasLiveGps,
                                lastGpsSentAtMs = lastGpsSentAtMs,
                                gpsPingCount = gpsPingCount,
                                nowMs = nowMs,
                                onToggleDuty = { toggleDuty(!isOnDuty) },
                                onRefreshMission = { scope.launch { hydrateActiveAssignment(autoFit = true) } },
                            )
                        } else {
                            ActiveMissionPanel(
                                mission = mission,
                                operatorLocation = operatorLocation,
                                nowMs = nowMs,
                                lastGpsSentAtMs = lastGpsSentAtMs,
                                isActionLoading = isActionLoading,
                                onArrive = { performArrive() },
                                onResolve = { performResolve() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StandbyPanel(
    operatorStatus: String,
    isOnDuty: Boolean,
    isDutyLoading: Boolean,
    operatorLocation: GeoPoint,
    hasLiveGps: Boolean,
    lastGpsSentAtMs: Long,
    gpsPingCount: Int,
    nowMs: Long,
    onToggleDuty: () -> Unit,
    onRefreshMission: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (isOnDuty) "UNIT ON STANDBY" else "UNIT OFF DUTY",
                style = ObsidianText.section(
                    color = if (isOnDuty) ObsidianColors.OperatorAvailable else ObsidianColors.InkMuted,
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isOnDuty) {
                    "Listening for live assignments"
                } else {
                    "Go on duty to receive dispatches"
                },
                style = ObsidianText.panelTitle(),
            )
        }

        if (isOnDuty) {
            Text(
                text = "GPS 2.5s",
                style = ObsidianText.id(color = ObsidianColors.OperatorAvailable),
                modifier = Modifier
                    .background(
                        ObsidianColors.OperatorAvailable.copy(alpha = 0.14f),
                        RoundedCornerShape(ObsidianRadii.sm),
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }

    Spacer(modifier = Modifier.height(12.dp))
    HorizontalDivider(color = ObsidianColors.BorderSubtle)
    Spacer(modifier = Modifier.height(10.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(text = "CURRENT GPS", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = Formatters.coords(operatorLocation.latitude, operatorLocation.longitude),
                style = ObsidianText.coordinate(),
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(text = "TELEMETRY", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(2.dp))
            val gpsLabel = when {
                !isOnDuty -> "STREAM PAUSED"
                lastGpsSentAtMs == 0L -> if (hasLiveGps) "SYNCING..." else "FALLBACK FIX"
                else -> {
                    val ageSec = ((nowMs - lastGpsSentAtMs) / 1000L).coerceAtLeast(0L)
                    "SENT ${ageSec}s AGO (#$gpsPingCount)"
                }
            }
            Text(
                text = gpsLabel,
                style = ObsidianText.timestamp(
                    color = if (isOnDuty) ObsidianColors.OperatorAvailable else ObsidianColors.InkMuted,
                ),
            )
        }
    }

    Spacer(modifier = Modifier.height(16.dp))

    if (isOnDuty) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ObsidianSecondaryButton(
                label = "Check Mission",
                onPressed = if (!isDutyLoading) onRefreshMission else null,
                modifier = Modifier.weight(1f),
            )
            ObsidianSecondaryButton(
                label = if (isDutyLoading) "Updating..." else "Go Off Duty",
                onPressed = if (!isDutyLoading) onToggleDuty else null,
                modifier = Modifier.weight(1f),
            )
        }
    } else {
        ObsidianPrimaryButton(
            label = "Go On Duty (${operatorStatus.replace('_', ' ')})",
            onPressed = onToggleDuty,
            isLoading = isDutyLoading,
        )
    }
}

@Composable
private fun ActiveMissionPanel(
    mission: ActiveAssignmentResponse,
    operatorLocation: GeoPoint,
    nowMs: Long,
    lastGpsSentAtMs: Long,
    isActionLoading: Boolean,
    onArrive: () -> Unit,
    onResolve: () -> Unit,
) {
    val distanceMeters = operatorLocation.distanceToAsDouble(mission.incidentLocation)
    val elapsedMs = mission.assignedAt?.let { (nowMs - it.time).coerceAtLeast(0L) } ?: 0L
    val sevColor = ObsidianColors.severityColor(mission.severity)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SeverityDot(severity = mission.severity, size = 10.dp)
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = "${Formatters.incidentCode(mission.incidentId)}  •  S${mission.severity} ${ObsidianColors.severityLabel(mission.severity)}",
            style = ObsidianText.id(color = sevColor),
            modifier = Modifier.weight(1f),
        )
        Text(
            text = String.format(Locale.US, "PRIO %.1f", mission.effectivePriority),
            style = ObsidianText.timestamp(color = ObsidianColors.InkSecondary),
        )
    }

    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = mission.description.ifBlank { "Emergency dispatch incident" },
        style = ObsidianText.panelTitle(),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )

    Spacer(modifier = Modifier.height(12.dp))
    LifecycleStepper(status = mission.incidentStatus)
    Spacer(modifier = Modifier.height(12.dp))
    HorizontalDivider(color = ObsidianColors.BorderSubtle)
    Spacer(modifier = Modifier.height(10.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column {
            Text(text = "DISTANCE", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = Formatters.distanceMeters(distanceMeters), style = ObsidianText.kpi())
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text = "ELAPSED", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(2.dp))
            Text(text = Formatters.mmSs(elapsedMs), style = ObsidianText.kpi())
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(text = "GPS STREAM", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(2.dp))
            val pingAge = if (lastGpsSentAtMs > 0L) {
                "${((nowMs - lastGpsSentAtMs) / 1000L).coerceAtLeast(0L)}s"
            } else {
                "LIVE"
            }
            Text(
                text = pingAge,
                style = ObsidianText.kpi(color = ObsidianColors.OperatorAvailable),
            )
        }
    }

    Spacer(modifier = Modifier.height(8.dp))
    Text(
        text = "TARGET: ${Formatters.coords(mission.incidentLatitude, mission.incidentLongitude)}",
        style = ObsidianText.coordinate(color = ObsidianColors.InkSecondary),
    )

    Spacer(modifier = Modifier.height(14.dp))

    when (mission.incidentStatus) {
        IncidentStatus.ASSIGNED -> {
            ObsidianPrimaryButton(
                label = "Mark Arrived On Scene",
                onPressed = onArrive,
                isLoading = isActionLoading,
            )
        }
        IncidentStatus.ARRIVED -> {
            val shape = RoundedCornerShape(ObsidianRadii.md)
            val enabled = !isActionLoading
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(shape)
                    .clickable(enabled = enabled) { onResolve() },
                shape = shape,
                color = if (enabled) ObsidianColors.OperatorAvailable else ObsidianColors.BgElevated,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isActionLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianColors.BgCanvas,
                        )
                    } else {
                        Text(
                            text = "MARK INCIDENT RESOLVED",
                            style = ObsidianText.monoButton(color = ObsidianColors.BgCanvas),
                        )
                    }
                }
            }
        }
        else -> {
            ObsidianSecondaryButton(
                label = "Status: ${mission.incidentStatus.wireValue}",
                onPressed = null,
            )
        }
    }
}

@Composable
private fun InlineBanner(
    message: String,
    accent: Color,
    onDismiss: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ObsidianRadii.md),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = message,
                style = ObsidianText.secondary(color = ObsidianColors.InkPrimary),
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "✕",
                style = ObsidianText.id(color = accent),
                modifier = Modifier
                    .clickable { onDismiss() }
                    .padding(4.dp),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
