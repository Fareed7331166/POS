package com.aurapos.data

import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.app
import io.ktor.client.HttpClient
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Creates Firebase Authentication logins for staff from the admin's device.
 *
 * Uses the Firebase Auth REST endpoint (accounts:signUp) with the project's web API key, so the
 * new account is created WITHOUT signing the admin out (the SDK's createUser would switch the
 * current session to the new user). The role is then stored in Firestore at staff/{uid}.
 */
class StaffAccounts {
    private val http = HttpClient()
    private val json = Json { ignoreUnknownKeys = true }
    private val apiKey: String by lazy { Firebase.app.options.apiKey }

    /** Returns the new user's uid. */
    suspend fun createLogin(email: String, password: String): String {
        val body = buildJsonObject {
            put("email", email.trim())
            put("password", password)
            put("returnSecureToken", false)
        }
        val response = http.post("https://identitytoolkit.googleapis.com/v1/accounts:signUp") {
            parameter("key", apiKey)
            contentType(ContentType.Application.Json)
            setBody(body.toString())
        }
        val payload = json.parseToJsonElement(response.bodyAsText()).jsonObject
        if (!response.status.isSuccess()) {
            val code = payload["error"]?.jsonObject?.get("message")?.jsonPrimitive?.content ?: "UNKNOWN"
            error(
                when {
                    code.startsWith("EMAIL_EXISTS") -> "This email already has a login. Ask them to sign in; they'll appear in Staff for you to approve."
                    code.startsWith("WEAK_PASSWORD") -> "Use a password of at least 6 characters."
                    code.startsWith("INVALID_EMAIL") -> "Enter a valid email address."
                    code.startsWith("OPERATION_NOT_ALLOWED") -> "Turn on Email/Password sign-in in the Firebase console (Authentication > Sign-in method)."
                    else -> "Couldn't create the login ($code)."
                },
            )
        }
        return payload["localId"]?.jsonPrimitive?.content ?: error("Firebase didn't return the new user's id.")
    }
}
