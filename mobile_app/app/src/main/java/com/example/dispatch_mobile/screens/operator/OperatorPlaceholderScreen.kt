package com.example.dispatch_mobile.screens.operator

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dispatch_mobile.config.AppConfig
import com.example.dispatch_mobile.models.UserSummary
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.services.WsConnectionState
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.utils.Formatters
import com.example.dispatch_mobile.widgets.ObsidianSecondaryButton

/**
 * Handoff shell for Operator Mobile Screens (Penpot page 05).
 *
 * Replace this composable inside `screens/operator/` using the already-wired
 * shared plumbing:
 *   - `services.operatorService` (`goOnDuty`, `goOffDuty`, `updateLocation`,
 *     `getMyAssignment`, `markArrived`, `markResolved`)
 *   - `services.wsClient.onEvent` (live assignment push + auto-reconnect)
 *   - `services.locationService` (runtime GPS permissions + position fixes)
 *   - `services.routeService` (real street routes via OSRM)
 *   - `widgets/MapMarkers.kt` (`IncidentPinMarker`,
 *     `createOperatorChevronDrawable`, `addCasedRoutePolylines`)
 */
@Composable
fun OperatorPlaceholderScreen(
    services: AppServices,
    user: UserSummary,
) {
    val wsState by services.wsClient.connectionState.collectAsState()
    val isConnected = wsState == WsConnectionState.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas)
            .safeDrawingPadding()
            .padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(3.dp)
                    .background(ObsidianColors.OperatorBusy),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = "OPERATOR SHELL  •  ${Formatters.operatorCode(user.id)}",
                style = ObsidianText.section(color = ObsidianColors.OperatorBusy),
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Ready for Student 4",
            style = ObsidianText.screenTitle(),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Signed in as ${user.fullName} (${user.email}). " +
                "Shared auth, REST, WebSocket, GPS, OSRM routing, and OSM map helpers are wired.",
            style = ObsidianText.secondary(),
        )
        Spacer(modifier = Modifier.height(24.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianColors.BgSurface, RoundedCornerShape(ObsidianRadii.lg))
                .border(1.dp, ObsidianColors.BorderSubtle, RoundedCornerShape(ObsidianRadii.lg))
                .padding(16.dp),
        ) {
            Text(text = "SHARED PLUMBING STATUS", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(12.dp))
            StatusRow(
                label = "REST API Base",
                value = AppConfig.apiBaseUrl,
                color = ObsidianColors.OperatorAvailable,
            )
            Spacer(modifier = Modifier.height(10.dp))
            StatusRow(
                label = "WebSocket",
                value = wsState.name,
                color = if (isConnected) ObsidianColors.OperatorAvailable else ObsidianColors.OperatorStale,
            )
            Spacer(modifier = Modifier.height(10.dp))
            StatusRow(
                label = "OperatorService",
                value = "READY (6 ENDPOINTS)",
                color = ObsidianColors.OperatorAvailable,
            )
        }

        Spacer(modifier = Modifier.height(20.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(ObsidianColors.BgSurface, RoundedCornerShape(ObsidianRadii.lg))
                .border(1.dp, ObsidianColors.BorderSubtle, RoundedCornerShape(ObsidianRadii.lg))
                .padding(16.dp),
        ) {
            Text(text = "PENPOT PAGE 05 SCREENS", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "• Operator / Standby / On Duty\n" +
                    "• Operator / Incident / En Route\n" +
                    "• Operator / Incident / On Scene\n" +
                    "• Operator / Incident / Chain-Dispatch Handoff",
                style = ObsidianText.secondary(color = ObsidianColors.InkSecondary)
                    .copy(lineHeight = 20.sp),
            )
        }

        Spacer(modifier = Modifier.weight(1f))
        ObsidianSecondaryButton(
            label = "Sign Out",
            onPressed = { services.authService.logout() },
        )
    }
}

@Composable
private fun StatusRow(
    label: String,
    value: String,
    color: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(color, CircleShape),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = ObsidianText.secondary())
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = value,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = ObsidianText.timestamp(color = color),
            )
        }
    }
}
