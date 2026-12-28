package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.auth.AuthResult
import com.example.auth.LocalAccount
import com.example.auth.LocalAccountStore
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.example.ui.theme.SlateMuted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class AuthMode(val label: String) {
    LOGIN("Log In"),
    SIGN_UP("Sign Up")
}

@Composable
fun AuthScreen(
    accountStore: LocalAccountStore,
    onAuthSuccess: (LocalAccount) -> Unit,
    onBackToFeatures: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()

    var mode by remember { mutableStateOf(AuthMode.LOGIN) }
    var username by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirmPassword by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = IceWhite,
        unfocusedTextColor = IceWhite,
        focusedBorderColor = GlacierCyan,
        unfocusedBorderColor = GlassRimMid,
        focusedLabelColor = GlacierCyan,
        unfocusedLabelColor = MistSecondary,
        focusedContainerColor = Color.White.copy(alpha = 0.08f),
        unfocusedContainerColor = Color.White.copy(alpha = 0.05f),
        cursorColor = GlacierCyan,
        focusedLeadingIconColor = GlacierCyan,
        unfocusedLeadingIconColor = MistSecondary,
        focusedTrailingIconColor = GlacierCyan,
        unfocusedTrailingIconColor = MistSecondary
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Glowing Liquid Glass Mascot Halo
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                GlacierCyan.copy(alpha = 0.35f),
                                PeriwinkleIris.copy(alpha = 0.28f)
                            )
                        )
                    )
                    .border(
                        width = 1.6.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = 0.72f), GlacierCyan.copy(alpha = 0.35f))
                        ),
                        shape = CircleShape
                    )
                    .padding(5.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_full_mark_mascot_1798426604435),
                    contentDescription = "Full Mark mascot icon",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                GlassBadge(text = "FULL MARK • v4.0", accent = GlacierCyan)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (mode == AuthMode.LOGIN) "Welcome Back" else "Create Account",
                    style = MaterialTheme.typography.headlineLarge,
                    color = IceWhite,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = if (mode == AuthMode.LOGIN) {
                        "Log in with your email and password to continue studying."
                    } else {
                        "Sign up with your email and choose a password to get started."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistSecondary,
                    textAlign = TextAlign.Center
                )
            }

            // Main Liquid Glass Auth Card
            LiquidGlassCard(
                elevated = true,
                cornerRadius = 28.dp,
                accentTint = GlacierCyan,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Log In / Sign Up segmented toggle
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(999.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AuthMode.entries.forEach { entry ->
                            val selected = mode == entry
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(
                                        if (selected) {
                                            Brush.linearGradient(
                                                listOf(
                                                    GlacierCyan.copy(alpha = 0.34f),
                                                    PeriwinkleIris.copy(alpha = 0.28f)
                                                )
                                            )
                                        } else {
                                            Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
                                        }
                                    )
                                    .border(
                                        width = if (selected) 1.dp else 0.dp,
                                        color = if (selected) Color.White.copy(alpha = 0.55f) else Color.Transparent,
                                        shape = RoundedCornerShape(999.dp)
                                    )
                                    .testTag(if (entry == AuthMode.LOGIN) "auth_tab_login" else "auth_tab_signup")
                                    .clickable(enabled = !isLoading) {
                                        mode = entry
                                        errorMessage = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = entry.label,
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                                    ),
                                    color = if (selected) IceWhite else MistSecondary
                                )
                            }
                        }
                    }

                    AnimatedContent(
                        targetState = mode,
                        transitionSpec = { fadeIn() togetherWith fadeOut() },
                        label = "auth_fields"
                    ) { activeMode ->
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (activeMode == AuthMode.SIGN_UP) {
                                OutlinedTextField(
                                    value = username,
                                    onValueChange = { username = it; errorMessage = null },
                                    label = { Text("Username (optional)") },
                                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auth_username_input")
                                )
                            }

                            OutlinedTextField(
                                value = email,
                                onValueChange = { email = it; errorMessage = null },
                                label = { Text("Email") },
                                leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Email,
                                    imeAction = ImeAction.Next
                                ),
                                shape = RoundedCornerShape(18.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_email_input")
                            )

                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it; errorMessage = null },
                                label = {
                                    Text(if (activeMode == AuthMode.LOGIN) "Password" else "New Password")
                                },
                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                trailingIcon = {
                                    IconButton(onClick = { showPassword = !showPassword }) {
                                        Icon(
                                            imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = if (showPassword) "Hide password" else "Show password"
                                        )
                                    }
                                },
                                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Password,
                                    imeAction = if (activeMode == AuthMode.LOGIN) ImeAction.Done else ImeAction.Next
                                ),
                                shape = RoundedCornerShape(18.dp),
                                colors = fieldColors,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("auth_password_input")
                            )

                            if (activeMode == AuthMode.SIGN_UP) {
                                OutlinedTextField(
                                    value = confirmPassword,
                                    onValueChange = { confirmPassword = it; errorMessage = null },
                                    label = { Text("Confirm Password") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                                    trailingIcon = {
                                        IconButton(onClick = { showConfirmPassword = !showConfirmPassword }) {
                                            Icon(
                                                imageVector = if (showConfirmPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (showConfirmPassword) "Hide confirm password" else "Show confirm password"
                                            )
                                        }
                                    },
                                    visualTransformation = if (showConfirmPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(
                                        keyboardType = KeyboardType.Password,
                                        imeAction = ImeAction.Done
                                    ),
                                    shape = RoundedCornerShape(18.dp),
                                    colors = fieldColors,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("auth_confirm_password_input")
                                )
                            }
                        }
                    }

                    if (errorMessage != null) {
                        LiquidGlassCard(
                            cornerRadius = 14.dp,
                            accentTint = CoralRose,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = CoralRose,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    // Primary submit button
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris)))
                            .border(1.2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                            .testTag(if (mode == AuthMode.LOGIN) "email_login_button" else "email_signup_button")
                            .clickable(enabled = !isLoading) {
                                errorMessage = null
                                isLoading = true
                                val currentMode = mode
                                val emailSnap = email
                                val passSnap = password
                                val confirmSnap = confirmPassword
                                val userSnap = username
                                scope.launch {
                                    val result = withContext(Dispatchers.Default) {
                                        if (currentMode == AuthMode.LOGIN) {
                                            accountStore.logIn(emailSnap, passSnap)
                                        } else {
                                            accountStore.signUp(emailSnap, passSnap, confirmSnap, userSnap)
                                        }
                                    }
                                    isLoading = false
                                    when (result) {
                                        is AuthResult.Success -> onAuthSuccess(result.account)
                                        is AuthResult.Error -> errorMessage = result.message
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = AbyssNight,
                                    strokeWidth = 2.2.dp
                                )
                                Text(
                                    text = if (mode == AuthMode.LOGIN) "Logging in..." else "Creating account...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AbyssNight
                                )
                            }
                        } else {
                            Text(
                                text = if (mode == AuthMode.LOGIN) "Log In" else "Create Account",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = AbyssNight
                            )
                        }
                    }

                    // Switch mode convenience link
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (mode == AuthMode.LOGIN) {
                                "Don't have an account? Sign Up"
                            } else {
                                "Already have an account? Log In"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = GlacierCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable(enabled = !isLoading) {
                                    mode = if (mode == AuthMode.LOGIN) AuthMode.SIGN_UP else AuthMode.LOGIN
                                    errorMessage = null
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }

            if (onBackToFeatures != null) {
                Text(
                    text = "View features again",
                    style = MaterialTheme.typography.labelLarge,
                    color = MistSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .testTag("auth_view_features_button")
                        .clickable(onClick = onBackToFeatures)
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                )
            }

            Text(
                text = "Passwords are salted and hashed securely on your device.",
                style = MaterialTheme.typography.labelSmall,
                color = SlateMuted,
                textAlign = TextAlign.Center
            )
        }
    }
}
