package com.aurapos.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurapos.LocalAppContainer
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.theme.PosColors
import kotlinx.coroutines.launch

/**
 * Staff sign in with Firebase Authentication (email + password). Their role is read from
 * Firestore staff/{uid} after sign-in. Staff logins are created by the admin on the Staff screen;
 * this screen only offers "Set up AURA POS" while no admin exists yet.
 */
@Composable
fun LoginScreen() {
    val container = LocalAppContainer.current
    val auth = container.auth
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var settingUp by remember { mutableStateOf(false) }
    var hasOwner by remember { mutableStateOf<Boolean?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) { hasOwner = runCatching { container.staff.hasOwner() }.getOrDefault(true) }

    fun submit() {
        if (email.isBlank() || password.length < 6) { error = "Enter your email and a password of at least 6 characters."; return }
        if (settingUp && name.isBlank()) { error = "Enter your name."; return }
        container.pendingName = name.trim()
        busy = true; error = null; info = null
        scope.launch {
            try {
                if (settingUp) auth.signUp(email, password) else auth.signIn(email, password)
            } catch (e: Throwable) {
                error = if (settingUp) e.message ?: "Couldn't create the account."
                else "Sign-in failed. Check your email and password, or ask your admin."
            } finally {
                busy = false
            }
        }
    }

    Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
        PosCard(Modifier.widthIn(max = 420.dp).fillMaxWidth(), padding = 24.dp) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    buildAnnotatedString {
                        append("AURA ")
                        withStyle(SpanStyle(color = PosColors.Orange)) { append("POS") }
                    },
                    fontSize = 30.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (settingUp) "Create the admin account. You add cashiers, order takers and kitchen staff after this."
                    else "Sign in with the email and password your admin gave you.",
                    color = PosColors.Muted,
                )
                if (settingUp) {
                    OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(
                    email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                OutlinedTextField(
                    password, { password = it }, label = { Text("Password") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                error?.let { Text(it, color = PosColors.Danger, style = MaterialTheme.typography.bodySmall) }
                info?.let { Text(it, color = PosColors.Green, style = MaterialTheme.typography.bodySmall) }
                PrimaryButton(
                    if (busy) "Please wait" else if (settingUp) "Create admin account" else "Sign in",
                    ::submit, Modifier.fillMaxWidth(), enabled = !busy,
                )
                if (!settingUp) {
                    TextButton(
                        onClick = {
                            if (email.isBlank()) {
                                error = "Type your email first."
                            } else scope.launch {
                                runCatching { auth.sendPasswordReset(email) }
                                    .onSuccess { info = "Password reset email sent to $email."; error = null }
                                    .onFailure { error = "Couldn't send the reset email: ${it.message}" }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Forgot password?") }
                }
                if (hasOwner == false || settingUp) {
                    TextButton(onClick = { settingUp = !settingUp; error = null }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (settingUp) "Back to sign in" else "First time? Set up AURA POS")
                    }
                }
            }
        }
    }
}
