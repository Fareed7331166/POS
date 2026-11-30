package com.easypos.data

import com.easypos.model.CloudFile
import dev.gitlive.firebase.Firebase
import dev.gitlive.firebase.app
import dev.gitlive.firebase.auth.FirebaseAuth
import io.ktor.client.HttpClient
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Firebase Storage for files: product photos, Excel exports and cloud backups.
 *
 * Uses the same REST endpoints the Firebase SDKs call, authenticated with the signed-in user's
 * ID token, so storage.rules apply exactly as with the SDKs. Being plain HTTP through Ktor, the
 * same code runs on Android, iOS and the web.
 *
 * Note: data (orders, menu, kitchen, stock) syncs through Cloud Firestore, not Storage.
 */
class CloudStorage(private val auth: FirebaseAuth) {
    private val http = HttpClient()
    private val json = Json { ignoreUnknownKeys = true }

    private val bucket: String by lazy {
        Firebase.app.options.storageBucket?.takeIf { it.isNotBlank() }
            ?: error("No Storage bucket in the Firebase config. Enable Storage in the Firebase console and re-download the config.")
    }
    private val base get() = "https://firebasestorage.googleapis.com/v0/b/$bucket/o"

    private suspend fun idToken(): String =
        auth.currentUser?.getIdToken(false) ?: error("Sign in again to use cloud storage.")

    private suspend fun HttpResponse.ensureOk(action: String): HttpResponse {
        if (!status.isSuccess()) {
            val reason = when (status.value) {
                401, 403 -> "your account isn't allowed to do this"
                404 -> "the file wasn't found"
                else -> bodyAsText().take(200)
            }
            error("Couldn't $action: $reason")
        }
        return this
    }

    /** Uploads [bytes] to [path] and returns a long-lived download URL. */
    suspend fun upload(path: String, bytes: ByteArray, contentType: String): String {
        val response = http.post(base) {
            parameter("uploadType", "media")
            parameter("name", path)
            header(HttpHeaders.Authorization, "Firebase ${idToken()}")
            contentType(ContentType.parse(contentType))
            setBody(bytes)
        }.ensureOk("upload ${path.substringAfterLast('/')}")
        val meta = json.parseToJsonElement(response.bodyAsText()).jsonObject
        val token = meta["downloadTokens"]?.jsonPrimitive?.content?.substringBefore(',')
        return "$base/${path.encodeURLParameter()}?alt=media" + (token?.let { "&token=$it" } ?: "")
    }

    suspend fun download(path: String): ByteArray =
        http.get("$base/${path.encodeURLParameter()}") {
            parameter("alt", "media")
            header(HttpHeaders.Authorization, "Firebase ${idToken()}")
        }.ensureOk("download ${path.substringAfterLast('/')}").bodyAsBytes()

    suspend fun delete(path: String) {
        if (path.isBlank()) return
        http.delete("$base/${path.encodeURLParameter()}") {
            header(HttpHeaders.Authorization, "Firebase ${idToken()}")
        }.let { if (it.status.value != 404) it.ensureOk("delete ${path.substringAfterLast('/')}") }
    }

    /** Lists every file under [prefix] (all sub-folders), newest path first. */
    suspend fun list(prefix: String): List<CloudFile> {
        val files = mutableListOf<CloudFile>()
        var pageToken: String? = null
        do {
            val response = http.get(base) {
                parameter("prefix", prefix)
                pageToken?.let { parameter("pageToken", it) }
                header(HttpHeaders.Authorization, "Firebase ${idToken()}")
            }.ensureOk("list cloud files")
            val body = json.parseToJsonElement(response.bodyAsText()).jsonObject
            body["items"]?.jsonArray?.forEach { item ->
                item.jsonObject["name"]?.jsonPrimitive?.content?.let { files += CloudFile(it) }
            }
            pageToken = body["nextPageToken"]?.jsonPrimitive?.content
        } while (pageToken != null)
        return files.sortedByDescending { it.path }
    }
}
