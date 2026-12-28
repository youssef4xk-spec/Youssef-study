package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.auth.COMMON_COUNTRY_CODES
import com.example.auth.PhoneAuthState
import com.example.auth.PhoneVerificationHelper
import com.example.auth.findActivity
import com.example.auth.normalizePhoneNumber
import com.example.ui.theme.AbyssNight
import com.example.ui.theme.AuroraMint
import com.example.ui.theme.CoralRose
import com.example.ui.theme.GlacierCyan
import com.example.ui.theme.GlassRimMid
import com.example.ui.theme.IceWhite
import com.example.ui.theme.MistSecondary
import com.example.ui.theme.PeriwinkleIris
import com.example.ui.theme.SkyPrism
import com.google.firebase.auth.PhoneAuthProvider
import kotlinx.coroutines.delay

@Composable
fun PhoneVerificationSection(
    countryCode: String,
    onCountryCodeChange: (String) -> Unit,
    phoneInput: String,
    onPhoneInputChange: (String) -> Unit,
    phoneAuthState: PhoneAuthState,
    onStateChange: (PhoneAuthState) -> Unit,
    isOptionalLabel: Boolean = false,
    verifyButtonLabel: String = "Verify Code",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dropdownExpanded by remember { mutableStateOf(false) }
    var smsCode by remember { mutableStateOf("") }
    var lastVerificationId by remember { mutableStateOf<String?>(null) }
    var lastResendToken by remember { mutableStateOf<PhoneAuthProvider.ForceResendingToken?>(null) }
    var lastSentPhone by remember { mutableStateOf<String?>(null) }
    var resendSecondsLeft by remember { mutableIntStateOf(0) }

    LaunchedEffect(phoneAuthState) {
        if (phoneAuthState is PhoneAuthState.CodeSent) {
            lastVerificationId = phoneAuthState.verificationId
            lastResendToken = phoneAuthState.resendToken
            lastSentPhone = phoneAuthState.phoneNumber
            resendSecondsLeft = 60
        }
    }

    LaunchedEffect(resendSecondsLeft) {
        if (resendSecondsLeft > 0) {
            delay(1000L)
            resendSecondsLeft -= 1
        }
    }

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
        unfocusedLeadingIconColor = MistSecondary
    )

    val isSending = phoneAuthState is PhoneAuthState.Sending
    val isVerifying = phoneAuthState is PhoneAuthState.Verifying
    val isVerified = phoneAuthState is PhoneAuthState.Verified
    val hasActiveCode = lastVerificationId != null && !isVerified && !isSending

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isVerified) {
            LiquidGlassCard(
                cornerRadius = 16.dp,
                accentTint = AuroraMint,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "Phone verified",
                        tint = AuroraMint,
                        modifier = Modifier.size(20.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Phone Verified",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = AuroraMint
                        )
                        Text(
                            text = phoneAuthState.phoneNumber,
                            style = MaterialTheme.typography.bodySmall,
                            color = IceWhite
                        )
                    }
                    Text(
                        text = "Change",
                        style = MaterialTheme.typography.labelLarge,
                        color = GlacierCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .testTag("phone_change_button")
                            .clickable {
                                smsCode = ""
                                lastVerificationId = null
                                lastResendToken = null
                                lastSentPhone = null
                                resendSecondsLeft = 0
                                onStateChange(PhoneAuthState.Idle)
                            }
                            .padding(horizontal = 10.dp, vertical = 12.dp)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box {
                    Row(
                        modifier = Modifier
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .border(1.dp, GlassRimMid, RoundedCornerShape(18.dp))
                            .testTag("phone_country_code_button")
                            .clickable(enabled = !isSending && !isVerifying) { dropdownExpanded = true }
                            .padding(start = 12.dp, end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = countryCode,
                            style = MaterialTheme.typography.titleSmall,
                            color = IceWhite
                        )
                        Icon(
                            imageVector = Icons.Rounded.ArrowDropDown,
                            contentDescription = "Select country code",
                            tint = MistSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(
                        expanded = dropdownExpanded,
                        onDismissRequest = { dropdownExpanded = false }
                    ) {
                        COMMON_COUNTRY_CODES.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(option.label) },
                                onClick = {
                                    onCountryCodeChange(option.code)
                                    dropdownExpanded = false
                                }
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = phoneInput,
                    onValueChange = { value ->
                        val filtered = value.filter { it.isDigit() || it in listOf('+', ' ', '-', '(', ')') }
                        onPhoneInputChange(filtered)
                        if (phoneAuthState is PhoneAuthState.Error) {
                            onStateChange(PhoneAuthState.Idle)
                        }
                    },
                    label = {
                        Text(if (isOptionalLabel) "Phone (optional)" else "Phone Number")
                    },
                    leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                    singleLine = true,
                    enabled = !isSending && !isVerifying,
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Phone,
                        imeAction = ImeAction.Done
                    ),
                    shape = RoundedCornerShape(18.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("auth_phone_input")
                )
            }

            // Send / Resend Code button
            val canSend = !isSending && !isVerifying && (!hasActiveCode || resendSecondsLeft == 0)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(
                        if (hasActiveCode) {
                            Brush.linearGradient(
                                listOf(Color.White.copy(alpha = 0.12f), Color.White.copy(alpha = 0.08f))
                            )
                        } else {
                            Brush.linearGradient(listOf(GlacierCyan.copy(alpha = 0.28f), PeriwinkleIris.copy(alpha = 0.28f)))
                        }
                    )
                    .border(
                        1.dp,
                        if (canSend) GlacierCyan.copy(alpha = 0.7f) else GlassRimMid,
                        RoundedCornerShape(999.dp)
                    )
                    .testTag("send_verification_code_button")
                    .clickable(enabled = canSend) {
                        val normalized = normalizePhoneNumber(countryCode, phoneInput)
                        if (normalized == null) {
                            onStateChange(
                                PhoneAuthState.Error("Enter a valid phone number (e.g. 1001234567 or +201001234567).")
                            )
                            return@clickable
                        }
                        val activity = context.findActivity()
                        if (activity == null) {
                            onStateChange(PhoneAuthState.Error("Unable to start SMS verification from this screen."))
                            return@clickable
                        }
                        val tokenToUse = if (lastSentPhone == normalized) lastResendToken else null
                        PhoneVerificationHelper.sendVerificationCode(
                            activity = activity,
                            e164Phone = normalized,
                            resendToken = tokenToUse,
                            scope = scope,
                            isOptionalSignUp = isOptionalLabel,
                            onStateChange = onStateChange
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                if (isSending) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = GlacierCyan,
                            strokeWidth = 2.dp
                        )
                        Text(
                            text = "Sending SMS code...",
                            style = MaterialTheme.typography.labelLarge,
                            color = IceWhite
                        )
                    }
                } else {
                    val label = when {
                        hasActiveCode && resendSecondsLeft > 0 -> "Resend code in ${resendSecondsLeft}s"
                        hasActiveCode -> "Resend Verification Code"
                        else -> "Send Verification Code"
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = if (canSend) IceWhite else MistSecondary
                    )
                }
            }

            // Verification code input (shown once SMS code has been sent)
            AnimatedVisibility(visible = hasActiveCode) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Enter the 6-digit SMS code sent to ${lastSentPhone.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AuroraMint
                    )

                    OutlinedTextField(
                        value = smsCode,
                        onValueChange = { value ->
                            smsCode = value.filter { it.isDigit() }.take(6)
                            if (phoneAuthState is PhoneAuthState.Error) {
                                lastVerificationId?.let { vid ->
                                    onStateChange(
                                        PhoneAuthState.CodeSent(vid, lastResendToken, lastSentPhone.orEmpty())
                                    )
                                }
                            }
                        },
                        label = { Text("6-Digit Verification Code") },
                        leadingIcon = { Icon(Icons.Rounded.Sms, contentDescription = null) },
                        singleLine = true,
                        enabled = !isVerifying,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        shape = RoundedCornerShape(18.dp),
                        colors = fieldColors,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("auth_sms_code_input")
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(Brush.linearGradient(listOf(GlacierCyan, SkyPrism, PeriwinkleIris)))
                            .border(1.2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(999.dp))
                            .testTag("verify_sms_code_button")
                            .clickable(enabled = !isVerifying) {
                                val vid = lastVerificationId
                                val sentPhone = lastSentPhone
                                if (vid == null || sentPhone == null) {
                                    onStateChange(PhoneAuthState.Error("Please send a verification code first."))
                                    return@clickable
                                }
                                PhoneVerificationHelper.verifyCode(
                                    verificationId = vid,
                                    rawCode = smsCode,
                                    e164Phone = sentPhone,
                                    isOptionalSignUp = isOptionalLabel,
                                    onStateChange = onStateChange
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        if (isVerifying) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = AbyssNight,
                                    strokeWidth = 2.dp
                                )
                                Text(
                                    text = "Verifying code...",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = AbyssNight
                                )
                            }
                        } else {
                            Text(
                                text = verifyButtonLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = AbyssNight
                            )
                        }
                    }
                }
            }
        }

        if (phoneAuthState is PhoneAuthState.Error) {
            LiquidGlassCard(
                cornerRadius = 14.dp,
                accentTint = CoralRose,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = phoneAuthState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = CoralRose,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}
