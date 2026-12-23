package com.example.dispatch_mobile.screens.auth

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.dispatch_mobile.models.LoginPayload
import com.example.dispatch_mobile.models.SignupPayload
import com.example.dispatch_mobile.models.UserRole
import com.example.dispatch_mobile.services.ApiException
import com.example.dispatch_mobile.services.AppServices
import com.example.dispatch_mobile.theme.ObsidianColors
import com.example.dispatch_mobile.theme.ObsidianRadii
import com.example.dispatch_mobile.theme.ObsidianText
import com.example.dispatch_mobile.widgets.ObsidianPrimaryButton
import com.example.dispatch_mobile.widgets.ObsidianTextField
import kotlinx.coroutines.launch

/**
 * Mirror of Penpot `07 — Citizen Mobile` -> `Auth / Mobile / Login & Signup`.
 *
 * Supports Login (all roles) and Signup (CITIZEN / OPERATOR only; ADMIN is
 * web-only from seed data).
 */
@Composable
fun AuthScreen(services: AppServices) {
    val scope = rememberCoroutineScope()
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    var isSignup by remember { mutableStateOf(false) }
    var selectedRole by remember { mutableStateOf(UserRole.CITIZEN) }
    var obscurePassword by remember { mutableStateOf(true) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var nameError by remember { mutableStateOf<String?>(null) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var phoneError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }

    fun clearErrors() {
        nameError = null
        emailError = null
        phoneError = null
        passwordError = null
        errorMessage = null
    }

    fun validate(): Boolean {
        var valid = true
        if (isSignup) {
            val trimmedName = fullName.trim()
            nameError = when {
                trimmedName.isEmpty() -> "Full name is required"
                trimmedName.length > 100 -> "Max 100 characters"
                else -> null
            }
            if (nameError != null) valid = false

            val trimmedPhone = phone.trim()
            phoneError = if (selectedRole == UserRole.CITIZEN && trimmedPhone.isEmpty()) {
                "Phone number is required for citizens"
            } else {
                null
            }
            if (phoneError != null) valid = false
        }

        val trimmedEmail = email.trim()
        emailError = when {
            trimmedEmail.isEmpty() -> "Email is required"
            !trimmedEmail.contains("@") || !trimmedEmail.contains(".") ->
                "Enter a valid email address"
            else -> null
        }
        if (emailError != null) valid = false

        passwordError = when {
            password.isEmpty() -> "Password is required"
            isSignup && password.length < 6 -> "Password must be at least 6 characters"
            else -> null
        }
        if (passwordError != null) valid = false

        return valid
    }

    fun submit() {
        if (!validate()) return
        isSubmitting = true
        errorMessage = null
        scope.launch {
            try {
                if (isSignup) {
                    services.authService.signup(
                        SignupPayload(
                            fullName = fullName,
                            email = email,
                            password = password,
                            role = selectedRole,
                            phoneNumber = phone,
                        ),
                    )
                } else {
                    services.authService.login(
                        LoginPayload(
                            email = email,
                            password = password,
                        ),
                    )
                }
                // Root router in DispatchApp automatically routes by role via sessionFlow.
            } catch (e: ApiException) {
                errorMessage = e.message
            } catch (_: Exception) {
                errorMessage = "Something went wrong. Please verify your connection."
            } finally {
                isSubmitting = false
            }
        }
    }

    fun switchMode(signup: Boolean) {
        if (isSignup == signup) return
        isSignup = signup
        clearErrors()
    }

    val ctaLabel = if (isSignup) {
        if (selectedRole == UserRole.CITIZEN) {
            "Create Citizen Account"
        } else {
            "Create Operator Account"
        }
    } else {
        "Sign In"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianColors.BgCanvas)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        // Brand accent bar (Penpot: Auth / Brand Accent)
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(3.dp)
                .background(ObsidianColors.IncidentS5Marker),
        )
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = "Alexandria Dispatch",
            style = ObsidianText.screenTitle().copy(fontSize = 22.sp),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Rapid Response Mobile Network  •  Citizen & Operator",
            style = ObsidianText.secondary(),
        )
        Spacer(modifier = Modifier.height(24.dp))

        // Segmented Toggle: Sign In | Create Account
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .background(ObsidianColors.BgSurface, RoundedCornerShape(ObsidianRadii.md))
                .border(1.dp, ObsidianColors.BorderSubtle, RoundedCornerShape(ObsidianRadii.md))
                .padding(3.dp),
        ) {
            TabButton(
                label = "Sign In",
                active = !isSignup,
                onTap = { switchMode(false) },
                modifier = Modifier.weight(1f),
            )
            TabButton(
                label = "Create Account",
                active = isSignup,
                onTap = { switchMode(true) },
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        if (isSignup) {
            Text(text = "ACCOUNT ROLE", style = ObsidianText.section())
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                RoleCard(
                    title = "CITIZEN",
                    subtitle = "Report & track help",
                    selected = selectedRole == UserRole.CITIZEN,
                    onTap = { selectedRole = UserRole.CITIZEN },
                    modifier = Modifier.weight(1f),
                )
                RoleCard(
                    title = "OPERATOR",
                    subtitle = "Field response unit",
                    selected = selectedRole == UserRole.OPERATOR,
                    onTap = { selectedRole = UserRole.OPERATOR },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(20.dp))

            FieldLabel("FULL NAME")
            ObsidianTextField(
                value = fullName,
                onValueChange = {
                    fullName = it
                    nameError = null
                },
                placeholder = "Youssef El-Masry",
                errorText = nameError,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        FieldLabel("EMAIL ADDRESS")
        ObsidianTextField(
            value = email,
            onValueChange = {
                email = it
                emailError = null
            },
            placeholder = "youssef.masry@alexu.edu.eg",
            errorText = emailError,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                autoCorrectEnabled = false,
            ),
        )
        Spacer(modifier = Modifier.height(16.dp))

        if (isSignup) {
            FieldLabel(
                if (selectedRole == UserRole.CITIZEN) {
                    "PHONE NUMBER (REQUIRED FOR CITIZEN)"
                } else {
                    "PHONE NUMBER (OPTIONAL)"
                },
            )
            ObsidianTextField(
                value = phone,
                onValueChange = {
                    phone = it
                    phoneError = null
                },
                placeholder = "+20 100 555 0194",
                textStyle = ObsidianText.coordinate(),
                errorText = phoneError,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        FieldLabel(if (isSignup) "PASSWORD (MIN 6 CHARS)" else "PASSWORD")
        ObsidianTextField(
            value = password,
            onValueChange = {
                password = it
                passwordError = null
            },
            placeholder = "••••••••",
            errorText = passwordError,
            visualTransformation = if (obscurePassword) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            trailingIcon = {
                Icon(
                    imageVector = if (obscurePassword) {
                        Icons.Outlined.VisibilityOff
                    } else {
                        Icons.Outlined.Visibility
                    },
                    contentDescription = "Toggle password visibility",
                    tint = ObsidianColors.InkMuted,
                    modifier = Modifier
                        .size(18.dp)
                        .clickable { obscurePassword = !obscurePassword },
                )
            },
        )

        errorMessage?.let { msg ->
            Spacer(modifier = Modifier.height(16.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        ObsidianColors.IncidentS5Fill.copy(alpha = 0.18f),
                        RoundedCornerShape(ObsidianRadii.md),
                    )
                    .border(
                        1.dp,
                        ObsidianColors.IncidentS5Marker,
                        RoundedCornerShape(ObsidianRadii.md),
                    )
                    .padding(12.dp),
            ) {
                Text(
                    text = msg,
                    style = ObsidianText.secondary(color = ObsidianColors.InkPrimary),
                )
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        ObsidianPrimaryButton(
            label = ctaLabel,
            isLoading = isSubmitting,
            onPressed = ::submit,
        )

        Spacer(modifier = Modifier.height(28.dp))
        HorizontalDivider(color = ObsidianColors.BorderSubtle, thickness = 1.dp)
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = "Admin spectator accounts are pre-provisioned.\n" +
                "Use Sign In on desktop to open the City Map.",
            style = ObsidianText.secondary(color = ObsidianColors.InkMuted),
        )
    }
}

@Composable
private fun TabButton(
    label: String,
    active: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(ObsidianRadii.sm)
    Surface(
        modifier = modifier
            .fillMaxHeight()
            .clip(shape)
            .clickable(onClick = onTap),
        shape = shape,
        color = if (active) ObsidianColors.BgElevated else Color.Transparent,
        border = if (active) BorderStroke(1.dp, ObsidianColors.BorderStrong) else null,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = ObsidianText.secondary(
                    color = if (active) ObsidianColors.InkPrimary else ObsidianColors.InkSecondary,
                ).copy(
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                ),
            )
        }
    }
}

@Composable
private fun RoleCard(
    title: String,
    subtitle: String,
    selected: Boolean,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(ObsidianRadii.md)
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onTap),
        shape = shape,
        color = ObsidianColors.BgSurface,
        border = BorderStroke(
            width = if (selected) 1.4.dp else 1.dp,
            color = if (selected) ObsidianColors.InkPrimary else ObsidianColors.BorderSubtle,
        ),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)) {
            Text(
                text = title,
                style = ObsidianText.monoButton(
                    color = if (selected) ObsidianColors.InkPrimary else ObsidianColors.InkSecondary,
                ),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = ObsidianText.secondary(
                    color = if (selected) ObsidianColors.InkSecondary else ObsidianColors.InkMuted,
                ).copy(fontSize = 11.sp),
            )
        }
    }
}

@Composable
private fun FieldLabel(text: String) {
    Text(
        text = text,
        style = ObsidianText.section(),
        modifier = Modifier.padding(bottom = 7.dp),
    )
}
