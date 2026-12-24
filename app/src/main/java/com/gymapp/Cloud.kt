package com.gymapp

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

private class HttpError(val code: Int, message: String) : Exception(message)

/** Google sign-in plus backup of the whole app data to Supabase, one row per day. */
object Cloud {
    private val url = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val key = BuildConfig.SUPABASE_KEY
    val configured = url.isNotEmpty() && key.isNotEmpty() && BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotEmpty()

    var email by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("")
        private set
    /** A cloud copy exists and this phone also has data: the user must pick one. */
    var conflict by mutableStateOf<String?>(null)
        private set

    private val scope = MainScope()
    private val lock = Mutex() // one network job at a time, so tokens are refreshed only once
    private var file: File? = null
    private var session = JSONObject()
    private var pending: Job? = null

    fun init(context: Context) {
        if (file != null) return
        // noBackupFilesDir: Android must not copy the login or sync flags to a new install.
        val f = File(context.noBackupFilesDir, "cloud.json")
        file = f
        if (f.exists()) runCatching { session = JSONObject(f.readText()) }
        email = session.optString("email").ifEmpty { null }
        // If the local data could not be read, never upload until the user chooses again.
        if (Store.loadFailed) put("linked", false)
        Store.onChanged = {
            put("dirty", true)
            pending?.cancel()
            pending = scope.launch { delay(5000); sync() }
        }
    }

    private fun put(name: String, value: Any) {
        session.put(name, value)
        file?.writeText(session.toString())
    }

    fun signIn(activity: Context) = scope.launch {
        try {
            status = "Signing in…"
            val nonce = UUID.randomUUID().toString()
            val hashed = MessageDigest.getInstance("SHA-256").digest(nonce.toByteArray())
                .joinToString("") { "%02x".format(it) }
            val option = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).setNonce(hashed).build()
            val credential = CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
                .credential
            check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                "Unexpected sign-in result"
            }
            val idToken = GoogleIdTokenCredential.createFrom(credential.data).idToken
            lock.withLock {
                saveSession(
                    JSONObject(
                        request(
                            "POST", "/auth/v1/token?grant_type=id_token",
                            JSONObject().put("provider", "google").put("id_token", idToken).put("nonce", nonce).toString(),
                        )
                    )
                )
                reconcile()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            status = "Sign-in cancelled. If you did not cancel it, check the SHA-1 in Google Cloud."
        } catch (e: Exception) {
            status = "Sign-in failed: ${e.message}"
        }
    }

    fun signOut() {
        pending?.cancel()
        session = JSONObject()
        file?.delete()
        email = null
        conflict = null
        status = "Signed out. Data stays on this phone."
    }

    /** Uploads today's copy. Does nothing until this phone and the cloud have been matched once. */
    fun sync(force: Boolean = false) = scope.launch {
        if (email == null) return@launch
        try {
            lock.withLock {
                if (!session.optBoolean("linked")) {
                    if (conflict == null) reconcile()
                } else if (force || session.optBoolean("dirty")) {
                    upload()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            status = "Not backed up yet: ${e.message}"
        }
    }

    /** First contact: restore, upload, or ask. An empty phone never overwrites the cloud. */
    private suspend fun reconcile() {
        val rows = JSONArray(authed("GET", "/rest/v1/backups?select=data&order=day.desc&limit=1"))
        val remote = if (rows.length() == 0) null else rows.getJSONObject(0).getJSONObject("data").toString()
        when {
            remote == null -> { put("linked", true); upload() }
            Store.isEmpty() -> useRemote(remote)
            else -> { conflict = remote; status = "Choose which copy to keep." }
        }
    }

    private fun useRemote(remote: String) {
        check(Store.import(remote)) { "The cloud copy could not be read" }
        put("linked", true)
        put("dirty", false)
        pending?.cancel()
        status = "Restored from cloud"
    }

    fun resolve(useCloud: Boolean) {
        val remote = conflict ?: return
        conflict = null
        if (useCloud) {
            runCatching { useRemote(remote) }.onFailure { status = "Restore failed: ${it.message}" }
        } else {
            put("linked", true)
            sync(force = true)
        }
    }

    private suspend fun upload() {
        put("dirty", false)
        try {
            val row = JSONObject().put("day", today()).put("data", JSONObject(Store.export()))
            authed("POST", "/rest/v1/backups?on_conflict=user_id,day", row.toString(), "resolution=merge-duplicates,return=minimal")
            status = "Backed up"
        } catch (e: Exception) {
            put("dirty", true)
            throw e
        }
    }

    private fun saveSession(o: JSONObject) {
        put("access", o.getString("access_token"))
        put("refresh", o.getString("refresh_token"))
        put("expires", System.currentTimeMillis() / 1000 + o.getLong("expires_in"))
        o.optJSONObject("user")?.optString("email")?.let { put("email", it); email = it }
    }

    private suspend fun authed(method: String, path: String, body: String? = null, prefer: String? = null): String {
        if (System.currentTimeMillis() / 1000 > session.optLong("expires") - 60) {
            val refresh = JSONObject().put("refresh_token", session.getString("refresh"))
            try {
                saveSession(JSONObject(request("POST", "/auth/v1/token?grant_type=refresh_token", refresh.toString())))
            } catch (e: HttpError) {
                if (e.code == 400 || e.code == 401) { signOut(); status = "Please sign in again." }
                throw e
            }
        }
        return request(method, path, body, prefer, session.getString("access"))
    }

    private suspend fun request(
        method: String, path: String, body: String? = null, prefer: String? = null, token: String? = null,
    ): String = withContext(Dispatchers.IO) {
        val c = URL(url + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 20_000
            c.setRequestProperty("apikey", key)
            token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
            prefer?.let { c.setRequestProperty("Prefer", it) }
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = c.responseCode
            val text = (if (code < 300) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code >= 300) throw HttpError(code, "server said $code ${text.take(200)}")
            text
        } finally {
            c.disconnect()
        }
    }
}
