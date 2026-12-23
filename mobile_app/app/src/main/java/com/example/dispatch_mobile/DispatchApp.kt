package com.example.dispatch_mobile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.dispatch_mobile.models.IncidentRecord
import com.example.dispatch_mobile.models.UserRole
import com.example.dispatch_mobile.screens.auth.AuthScreen
import com.example.dispatch_mobile.screens.citizen.LiveTrackerScreen
import com.example.dispatch_mobile.screens.citizen.MyReportsScreen
import com.example.dispatch_mobile.screens.citizen.ReportEmergencyScreen
import com.example.dispatch_mobile.screens.operator.OperatorPlaceholderScreen
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.theme.ObsidianTheme
import com.example.dispatch_mobile.widgets.ObsidianPrimaryButton

private sealed interface CitizenRoute {
    data object Report : CitizenRoute
    data object MyReports : CitizenRoute
    data class LiveTracker(val incident: IncidentRecord) : CitizenRoute
}

@Composable
fun DispatchApp(services: AppServices) {
    var isBootstrapping by remember { mutableStateOf(true) }
    val session by services.authService.sessionFlow.collectAsState()
    val backStack = remember { mutableStateListOf<CitizenRoute>(CitizenRoute.Report) }

    LaunchedEffect(Unit) {
        services.authService.restoreSession()
        isBootstrapping = false
    }

    // Sign-out (manual or HTTP 401) must also close screens pushed above home.
    LaunchedEffect(session) {
        if (session == null) {
            backStack.clear()
            backStack.add(CitizenRoute.Report)
        }
    }

    ObsidianTheme {
        if (isBootstrapping) {
            BootSplash()
            return@ObsidianTheme
        }

        val activeSession = session
        if (activeSession == null) {
            AuthScreen(services = services)
            return@ObsidianTheme
        }

        when (activeSession.user.role) {
            UserRole.CITIZEN -> {
                BackHandler(enabled = backStack.size > 1) {
                    backStack.removeAt(backStack.lastIndex)
                }

                when (val route = backStack.lastOrNull() ?: CitizenRoute.Report) {
                    CitizenRoute.Report -> ReportEmergencyScreen(
                        services = services,
                        onIncidentCreated = { created ->
                            backStack.add(CitizenRoute.LiveTracker(created))
                        },
                        onOpenMyReports = {
                            backStack.add(CitizenRoute.MyReports)
                        },
                    )

                    CitizenRoute.MyReports -> MyReportsScreen(
                        services = services,
                        onBack = {
                            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
                        },
                        onOpenTracker = { incident ->
                            backStack.add(CitizenRoute.LiveTracker(incident))
                        },
                        onReportNew = {
                            backStack.clear()
                            backStack.add(CitizenRoute.Report)
                        },
                    )

                    is CitizenRoute.LiveTracker -> LiveTrackerScreen(
                        services = services,
                        initialIncident = route.incident,
                        onOpenMyReportsReplacing = {
                            if (backStack.size > 1) {
                                backStack[backStack.lastIndex] = CitizenRoute.MyReports
                            } else {
                                backStack.add(CitizenRoute.MyReports)
                            }
                        },
                        onReportAnother = {
                            backStack.clear()
                            backStack.add(CitizenRoute.Report)
                        },
                    )
                }
            }

            UserRole.OPERATOR -> OperatorPlaceholderScreen(
                services = services,
                user = activeSession.user,
            )

            UserRole.ADMIN -> AdminWebOnlyNotice(
                email = activeSession.user.email,
                onSignOut = { services.authService.logout() },
            )
        }
    }
}

@Composable
private fun BootSplash() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .width(32.dp)
                    .height(3.dp)
                    .background(ObsidianColors.IncidentS5Marker),
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Alexandria Dispatch",
                style = ObsidianText.screenTitle(),
            )
            Spacer(modifier = Modifier.height(20.dp))
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = ObsidianColors.InkSecondary,
            )
        }
    }
}

@Composable
private fun AdminWebOnlyNotice(
    email: String,
    onSignOut: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas)
            .safeDrawingPadding()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start,
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(3.dp)
                .background(ObsidianColors.OperatorStale),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Admin Console is Web-Only",
            style = ObsidianText.screenTitle(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Signed in as $email (ADMIN). The Admin Spectator City Map runs on desktop web. " +
                "Please sign in with a CITIZEN or OPERATOR account on mobile.",
            style = ObsidianText.secondary(),
        )
        Spacer(modifier = Modifier.height(24.dp))
        ObsidianPrimaryButton(
            label = "Sign Out",
            onPressed = onSignOut,
        )
    }
}
