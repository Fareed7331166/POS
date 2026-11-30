package com.easypos.ui.auth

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
import com.easypos.LocalAppContainer
import com.easypos.ui.components.PosCard
import com.easypos.ui.components.PrimaryButton
import com.easypos.ui.theme.PosColors
import kotlinx.coroutines.launch

@Composable
fun LoginScreen() {
    val container = LocalAppContainer.current
    val auth = container.auth
    var name by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        if (email.isBlank() || password.length < 6) { error = "Enter your email and a password of at least 6 characters."; return }
        if (creating && name.isBlank()) { error = "Enter your name so the admin knows who you are."; return }
        container.pendingName = name.trim()
        busy = true; error = null
        scope.launch {
            try {
                if (creating) auth.signUp(email, password) else auth.signIn(email, password)
            } catch (e: Throwable) {
                error = e.message ?: "Sign-in failed. Check your email and password."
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
                        append("Easy ")
                        withStyle(SpanStyle(color = PosColors.Orange)) { append("POS") }
                    },
                    fontSize = 30.sp, fontWeight = FontWeight.Bold,
                )
                Text(
                    if (creating) "Create a staff account. The first account becomes the admin; others wait for the admin to approve them."
                    else "Sign in to start taking orders",
                    color = PosColors.Muted,
                )
                if (creating) OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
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
                PrimaryButton(
                    if (busy) "Please wait" else if (creating) "Create account" else "Sign in",
                    ::submit, Modifier.fillMaxWidth(), enabled = !busy,
                )
                TextButton(onClick = { creating = !creating; error = null }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (creating) "I already have an account" else "Create an account")
                }
            }
        }
    }
}
