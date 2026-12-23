package com.example.dispatch_mobile.screens.citizen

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
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.models.CreateIncidentPayload
import com.example.dispatch_mobile.models.IncidentRecord
import com.example.dispatch_mobile.services.ApiException
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.utils.Formatters
import com.example.dispatch_mobile.widgets.IncidentPinMarker
import com.example.dispatch_mobile.widgets.ObsidianEmergencyButton
import com.example.dispatch_mobile.widgets.ObsidianTextField
import com.example.dispatch_mobile.widgets.SeverityPicker
import com.example.dispatch_mobile.widgets.dispatchTileSource
import kotlinx.coroutines.launch
import org.osmdroid.events.MapListener
import org.osmdroid.events.ScrollEvent
import org.osmdroid.events.ZoomEvent
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView

/**
 * Mirror of Penpot `07 — Citizen Mobile` -> `Citizen / Report / Emergency`.
 *
 * Features:
 * - Fullscreen OpenStreetMap / CartoDB Dark Matter map (osmdroid) with centered pin adjustment
 * - Live device GPS capture + retry / settings prompt if denied
 * - 1–5 thermal Severity Picker
 * - 255-char description field with live counter
 * - Submits `POST /api/incidents` and transitions straight to `LiveTrackerScreen`
 */
@Composable
fun ReportEmergencyScreen(
    services: AppServices,
    onIncidentCreated: (IncidentRecord) -> Unit,
    onOpenMyReports: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val config = LocalConfiguration.current

    var selectedPoint by remember { mutableStateOf(AppConfig.defaultCenter) }
    var severity by remember { mutableIntStateOf(4) } // Matches Penpot S4 High default highlight
    var description by remember { mutableStateOf("") }
    var myReportsCount by remember { mutableIntStateOf(0) }

    var isAcquiringGps by remember { mutableStateOf(false) }
    var hasLiveGps by remember { mutableStateOf(false) }
    var permissionDeniedForever by remember { mutableStateOf(false) }
    var gpsBannerMessage by remember { mutableStateOf<String?>(null) }

    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }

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

    fun refreshReportsCount() {
        scope.launch {
            try {
                myReportsCount = services.incidentService.getMyIncidents().size
            } catch (_: Exception) {
                // Non-critical badge count; silently leave current count.
            }
        }
    }

    fun fetchGpsFix(moveCamera: Boolean, deniedForever: Boolean = false) {
        isAcquiringGps = true
        gpsBannerMessage = null
        scope.launch {
            val result = services.locationService.getCurrentLocation(
                fallback = selectedPoint,
                permissionDeniedForever = deniedForever,
            )
            isAcquiringGps = false
            hasLiveGps = result.isLiveGps
            permissionDeniedForever = result.permissionDeniedForever
            gpsBannerMessage = result.errorMessage
            if (result.isLiveGps) {
                selectedPoint = result.point
                if (moveCamera) {
                    mapView.controller.animateTo(result.point, AppConfig.DEFAULT_ZOOM, 350L)
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            fetchGpsFix(moveCamera = true)
        } else {
            val activity = context.findActivity()
            val showFineRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_FINE_LOCATION)
            } ?: false
            val showCoarseRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.ACCESS_COARSE_LOCATION)
            } ?: false
            val deniedForever = activity != null && !showFineRationale && !showCoarseRationale
            fetchGpsFix(moveCamera = false, deniedForever = deniedForever)
        }
    }

    fun acquireGps(moveCamera: Boolean) {
        if (!services.locationService.isLocationServiceEnabled() ||
            services.locationService.hasLocationPermission()
        ) {
            fetchGpsFix(moveCamera = moveCamera)
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                ),
            )
        }
    }

    fun submitIncident() {
        val desc = description.trim()
        if (desc.isEmpty()) {
            submitError = "Please enter a short description of the emergency."
            return
        }
        isSubmitting = true
        submitError = null
        scope.launch {
            try {
                val created = services.incidentService.reportIncident(
                    CreateIncidentPayload(
                        latitude = selectedPoint.latitude,
                        longitude = selectedPoint.longitude,
                        severity = severity,
                        description = desc,
                    ),
                )
                description = ""
                myReportsCount += 1
                onIncidentCreated(created)
            } catch (e: ApiException) {
                submitError = e.message
            } catch (_: Exception) {
                submitError = "Failed to submit report. Please retry."
            } finally {
                isSubmitting = false
            }
        }
    }

    LaunchedEffect(Unit) {
        acquireGps(moveCamera = true)
        refreshReportsCount()
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val listener = object : MapListener {
            override fun onScroll(event: ScrollEvent?): Boolean {
                val center = mapView.mapCenter
                selectedPoint = GeoPoint(center.latitude, center.longitude)
                return false
            }

            override fun onZoom(event: ZoomEvent?): Boolean = false
        }
        mapView.addMapListener(listener)

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    mapView.onResume()
                    refreshReportsCount()
                }
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.removeMapListener(listener)
            mapView.onDetach()
        }
    }

    val severityColor = ObsidianColors.severityColor(severity)
    val severityLabel = ObsidianColors.severityLabel(severity)
    val charCount = description.length
    val maxSheetHeight = (config.screenHeightDp * 0.70f).dp

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas)
            .imePadding(),
    ) {
        // Top Map Viewport with centered crosshair pin
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier.fillMaxSize(),
            )

            // Fixed center pin reticle + hint pill
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                IncidentPinMarker(
                    severity = severity,
                    isPending = true,
                    size = 46.dp,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .background(
                            ObsidianColors.BgCanvas.copy(alpha = 0.88f),
                            RoundedCornerShape(ObsidianRadii.sm),
                        )
                        .border(
                            1.dp,
                            ObsidianColors.BorderSubtle,
                            RoundedCornerShape(ObsidianRadii.sm),
                        )
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Drag map to adjust pin",
                        style = ObsidianText.secondary(color = ObsidianColors.InkSecondary)
                            .copy(fontSize = 11.sp),
                    )
                }
            }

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

            // Top floating status bar: GPS dot + coords + My Reports button
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 10.dp, end = 16.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            ObsidianColors.BgSurface.copy(alpha = 0.95f),
                            RoundedCornerShape(ObsidianRadii.lg),
                        )
                        .border(
                            1.dp,
                            ObsidianColors.BorderSubtle,
                            RoundedCornerShape(ObsidianRadii.lg),
                        )
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .background(
                                color = when {
                                    isAcquiringGps -> ObsidianColors.OperatorBusy
                                    hasLiveGps -> ObsidianColors.OperatorAvailable
                                    else -> ObsidianColors.OperatorStale
                                },
                                shape = CircleShape,
                            ),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = Formatters.coords(selectedPoint.latitude, selectedPoint.longitude),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = ObsidianText.coordinate(),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    val chipShape = RoundedCornerShape(ObsidianRadii.sm)
                    Surface(
                        modifier = Modifier
                            .clip(chipShape)
                            .clickable(onClick = onOpenMyReports),
                        shape = chipShape,
                        color = ObsidianColors.BgElevated,
                        border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
                    ) {
                        Text(
                            text = "My Reports ($myReportsCount)",
                            style = ObsidianText.secondary(color = ObsidianColors.InkPrimary)
                                .copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }

                gpsBannerMessage?.let { message ->
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                ObsidianColors.BgSurface.copy(alpha = 0.95f),
                                RoundedCornerShape(ObsidianRadii.md),
                            )
                            .border(
                                1.dp,
                                ObsidianColors.OperatorStale,
                                RoundedCornerShape(ObsidianRadii.md),
                            )
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = message,
                            style = ObsidianText.secondary(color = ObsidianColors.InkPrimary)
                                .copy(fontSize = 11.sp),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (permissionDeniedForever) "Settings" else "Retry",
                            style = ObsidianText.id(color = ObsidianColors.OperatorStale),
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .clickable {
                                    if (permissionDeniedForever) {
                                        services.locationService.openAppSettings()
                                    } else {
                                        acquireGps(moveCamera = true)
                                    }
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            // Floating recenter GPS button
            val recenterShape = RoundedCornerShape(ObsidianRadii.md)
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 14.dp)
                    .size(40.dp)
                    .clip(recenterShape)
                    .clickable { acquireGps(moveCamera = true) },
                shape = recenterShape,
                color = ObsidianColors.BgSurface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, ObsidianColors.BorderSubtle),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (isAcquiringGps) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianColors.InkPrimary,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = "Center on GPS location",
                            tint = ObsidianColors.InkPrimary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Bottom Report Emergency Sheet (matches Penpot 07)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxSheetHeight)
                .background(ObsidianColors.BgSurface)
                .border(1.dp, ObsidianColors.BorderSubtle)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Report Emergency",
                    style = ObsidianText.screenTitle().copy(fontSize = 19.sp),
                )
                Spacer(modifier = Modifier.weight(1f))
                Text(
                    text = "S$severity  •  $severityLabel",
                    style = ObsidianText.id(color = severityColor),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "SEVERITY LEVEL (1 MINOR → 5 CRITICAL)",
                style = ObsidianText.section(),
            )
            Spacer(modifier = Modifier.height(10.dp))
            SeverityPicker(
                selected = severity,
                onChanged = { severity = it },
            )
            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(text = "SHORT DESCRIPTION", style = ObsidianText.section())
                Text(
                    text = "$charCount / 255",
                    style = ObsidianText.timestamp(
                        color = if (charCount > 240) {
                            ObsidianColors.IncidentS4
                        } else {
                            ObsidianColors.InkMuted
                        },
                    ),
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            ObsidianTextField(
                value = description,
                onValueChange = {
                    description = it
                    if (submitError != null) submitError = null
                },
                placeholder = "Describe the emergency, landmark, or immediate danger...",
                fillColor = ObsidianColors.BgCanvas,
                singleLine = false,
                minLines = 3,
                maxLines = 3,
                maxLength = 255,
            )

            submitError?.let { error ->
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = error,
                    style = ObsidianText.secondary(color = ObsidianColors.IncidentS5Marker),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            ObsidianEmergencyButton(
                label = "Dispatch Emergency Unit",
                isLoading = isSubmitting,
                onPressed = ::submitIncident,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Nearest available response unit is auto-assigned upon submit.",
                textAlign = TextAlign.Center,
                style = ObsidianText.secondary(color = ObsidianColors.InkMuted)
                    .copy(fontSize = 11.sp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
