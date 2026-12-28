package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.auth.PhoneAuthState
import com.example.auth.PhoneVerificationHelper
import com.example.auth.findActivity
import com.example.ui.components.GlassBadge
import com.example.ui.components.LiquidGlassCard
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.ErrorGlassBg
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

@Composable
fun VerifyCodeScreen(
    phoneNumber: String,
    initialVerificationId: String,
    initialResendToken: PhoneAuthProvider.ForceResendingToken?,
    isSignUp: Boolean,
    onVerified: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }

    var smsCode by remember { mutableStateOf("") }
    var verificationId by remember(initialVerificationId) { mutableStateOf(initialVerificationId) }
    var resendToken by remember(initialResendToken) { mutableStateOf(initialResendToken) }
    var resendSecondsLeft by remember { mutableIntStateOf(60) }
    var isResending by remember { mutableStateOf(false) }
    var isVerifying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var infoMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        delay(250L)
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(resendSecondsLeft) {
        if (resendSecondsLeft > 0) {
            delay(1000L)
            resendSecondsLeft -= 1
        }
    }

    fun submitCode() {
        if (isVerifying || isResending) return
        if (smsCode.length != 6) {
            errorMessage = "Please enter all 6 digits of your SMS verification code."
            return
        }
        errorMessage = null
        infoMessage = null
        PhoneVerificationHelper.verifyCode(
            context = context,
            verificationId = verificationId,
            rawCode = smsCode,
            e164Phone = phoneNumber
        ) { state ->
            when (state) {
                PhoneAuthState.Verifying -> isVerifying = true
                is PhoneAuthState.Verified -> {
                    isVerifying = false
                    onVerified(state.phoneNumber)
                }
                is PhoneAuthState.Error -> {
                    isVerifying = false
                    errorMessage = state.message
                }
                else -> isVerifying = false
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .imePadding(),
        contentAlignment = Alignment.Center
    ) {
        // Top-left back navigation button
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .testTag("verify_code_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back to sign in",
                tint = IceWhite
            )
        }

        Column(
            modifier = Modifier
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(88.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(
                                GlacierCyan.copy(alpha = 0.28f),
                                PeriwinkleIris.copy(alpha = 0.28f)
                            )
                        )
                    )
                    .border(
                        width = 1.6.dp,
                        brush = Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.72f), GlacierCyan.copy(alpha = 0.4f))
                        ),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Sms,
                    contentDescription = "SMS verification code",
                    tint = GlacierCyan,
                    modifier = Modifier.size(40.dp)
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GlassBadge(text = "FULL MARK • v7.0", accent = GlacierCyan)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "Verify Your Phone",
                    style = MaterialTheme.typography.headlineLarge,
                    color = IceWhite,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Enter the 6-digit code sent to",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MistSecondary,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = phoneNumber,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = AuroraMint,
                    textAlign = TextAlign.Center
                )
            }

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
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // 6-digit OTP boxes backed by a hidden accessible BasicTextField
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { runCatching { focusRequester.requestFocus() } },
                        contentAlignment = Alignment.Center
                    ) {
                        BasicTextField(
                            value = smsCode,
                            onValueChange = { input ->
                                val digits = input.filter { it.isDigit() }.take(6)
                                smsCode = digits
                                errorMessage = null
                            },
                            enabled = !isVerifying,
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            modifier = Modifier
                                .size(1.dp)
                                .alpha(0.01f)
                                .focusRequester(focusRequester)
                                .testTag("verify_code_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            repeat(6) { index ->
                                val char = smsCode.getOrNull(index)?.toString().orEmpty()
                                val isActive = smsCode.length == index || (index == 5 && smsCode.length == 6)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (char.isNotEmpty()) {
                                                Color.White.copy(alpha = 0.14f)
                                            } else {
                                                Color.White.copy(alpha = 0.06f)
                                            }
                                        )
                                        .border(
                                            width = if (isActive) 1.8.dp else 1.dp,
                                            color = when {
                                                isActive -> GlacierCyan
                                                char.isNotEmpty() -> AuroraMint.copy(alpha = 0.7f)
                                                else -> GlassRimMid
                                            },
                                            shape = RoundedCornerShape(16.dp)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = char,
                                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                        color = IceWhite
                                    )
                                }
                            }
                        }
                    }

                    if (infoMessage != null) {
                        Text(
                            text = infoMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = AuroraMint,
                            textAlign = TextAlign.Center
                        )
                    }

                    if (errorMessage != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(ErrorGlassBg)
                                .border(1.dp, CoralRose.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = CoralRose,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(18.dp)
                            )
                            Text(
                                text = errorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = IceWhite,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris)))
                            .border(1.2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                            .testTag("verify_code_submit_button")
                            .clickable(enabled = !isVerifying && !isResending) { submitCode() },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVerifying) {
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
                                    text = "Verifying...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AbyssNight
                                )
                            }
                        } else {
                            Text(
                                text = if (isSignUp) "Verify & Create Account" else "Verify & Enter",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = AbyssNight
                            )
                        }
                    }

                    val canResend = resendSecondsLeft == 0 && !isResending && !isVerifying
                    Text(
                        text = when {
                            isResending -> "Sending new code..."
                            resendSecondsLeft > 0 -> "Resend code in ${resendSecondsLeft}s"
                            else -> "Resend Verification Code"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (canResend) GlacierCyan else MistSecondary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("verify_code_resend_button")
                            .clickable(enabled = canResend) {
                                val activity = context.findActivity()
                                if (activity == null) {
                                    errorMessage = "Unable to resend SMS from this screen."
                                    return@clickable
                                }
                                errorMessage = null
                                infoMessage = null
                                PhoneVerificationHelper.sendVerificationCode(
                                    activity = activity,
                                    e164Phone = phoneNumber,
                                    resendToken = resendToken
                                ) { state ->
                                    when (state) {
                                        PhoneAuthState.Sending -> isResending = true
                                        is PhoneAuthState.CodeSent -> {
                                            isResending = false
                                            verificationId = state.verificationId
                                            resendToken = state.resendToken
                                            resendSecondsLeft = 60
                                            smsCode = ""
                                            infoMessage = "A new 6-digit code was sent."
                                        }
                                        is PhoneAuthState.Verified -> {
                                            isResending = false
                                            onVerified(state.phoneNumber)
                                        }
                                        is PhoneAuthState.Error -> {
                                            isResending = false
                                            errorMessage = state.message
                                        }
                                        else -> isResending = false
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
            }

            Text(
                text = "Change Phone Number",
                style = MaterialTheme.typography.labelLarge,
                color = MistSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .testTag("verify_code_change_phone_button")
                    .clickable(onClick = onBack)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            )
        }
    }
}
