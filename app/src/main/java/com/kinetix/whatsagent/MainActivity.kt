package com.kinetix.whatsagent

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

private const val DEFAULT_URL = "https://yjcnawiqdhnzpnupkhfn.supabase.co"
private val Mint = Color(0xFF6EE7B7)
private val Navy = Color(0xFF0B1020)
private val CardColor = Color(0xFF17233B)
private data class Channel(val id: String, val label: String, val status: String)

private class WhatsAgentApi(private val base: String, private val anon: String) {
    private suspend fun request(path: String, method: String, token: String? = null, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15000
                c.readTimeout = 15000
                c.setRequestProperty("apikey", anon)
                c.setRequestProperty("Content-Type", "application/json")
                if (token != null) c.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toString().toByteArray()) } }
                val code = c.responseCode
                val stream = if (code in 200..299) c.inputStream else c.errorStream
                val raw = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
                val json = if (raw.isBlank()) JSONObject() else JSONObject(raw)
                if (code !in 200..299) throw Exception(json.optString("msg", json.optString("error_description", json.optString("error", "HTTP $code"))))
                json
            } finally { c.disconnect() }
        }
    suspend fun login(email: String, password: String): String =
        request("/auth/v1/token?grant_type=password", "POST", body = JSONObject().put("email", email).put("password", password)).getString("access_token")
    suspend fun signup(email: String, password: String) {
        request("/auth/v1/signup", "POST", body = JSONObject().put("email", email).put("password", password))
    }
    suspend fun list(token: String): List<Channel> {
        val a = request("/functions/v1/whatsagent-api/v1/connections", "GET", token).optJSONArray("connections")
        return (0 until (a?.length() ?: 0)).map { i ->
            val x = a!!.getJSONObject(i)
            Channel(x.optString("id"), x.optString("label", "Channel"), x.optString("status", "pending"))
        }
    }
    suspend fun create(token: String, label: String) {
        request("/functions/v1/whatsagent-api/v1/connections", "POST", token, JSONObject().put("label", label))
    }
    suspend fun disconnect(token: String, id: String) {
        request("/functions/v1/whatsagent-api/v1/connections/$id", "DELETE", token)
    }
}

private class FirebaseStore {
    private val auth = FirebaseAuth.getInstance()
    private val db = FirebaseFirestore.getInstance()
    suspend fun signIn(email: String, password: String): String = withContext(Dispatchers.IO) {
        Tasks.await(auth.signInWithEmailAndPassword(email, password))
        auth.currentUser?.uid ?: throw Exception("Firebase user ID missing.")
    }
    suspend fun signUp(email: String, password: String): String = withContext(Dispatchers.IO) {
        Tasks.await(auth.createUserWithEmailAndPassword(email, password))
        auth.currentUser?.uid ?: throw Exception("Firebase user ID missing.")
    }
    suspend fun sync(uid: String, channels: List<Channel>) = withContext(Dispatchers.IO) {
        val col = db.collection("users").document(uid).collection("channels")
        channels.forEach { x ->
            Tasks.await(col.document(x.id).set(mapOf(
                "id" to x.id, "label" to x.label, "status" to x.status,
                "updatedAt" to System.currentTimeMillis()
            )))
        }
    }
    fun signOut() = auth.signOut()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("kinetix_whatsagent", MODE_PRIVATE)
        val firebase = FirebaseStore()
        setContent {
            var project by remember { mutableStateOf(prefs.getString("project", DEFAULT_URL) ?: DEFAULT_URL) }
            var anon by remember { mutableStateOf(prefs.getString("anon", "") ?: "") }
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var label by remember { mutableStateOf("") }
            var accessToken by remember { mutableStateOf<String?>(null) }
            var firebaseUid by remember { mutableStateOf<String?>(null) }
            var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
            var status by remember { mutableStateOf("Firebase Auth + Firestore and Supabase Functions are configured.") }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val api = remember(project, anon) { if (anon.isBlank()) null else WhatsAgentApi(project, anon) }

            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Navy, surface = CardColor)) {
                Surface(Modifier.fillMaxSize(), color = Navy) {
                    Column(Modifier.fillMaxSize().padding(18.dp)) {
                        Text("KINETIX", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Text("WHATSAGENT", color = Mint, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(18.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = CardColor)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(if (accessToken == null) "Account access" else "Channel manager", color = Color.White, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.height(10.dp))
                                if (accessToken == null) {
                                    OutlinedTextField(project, { project = it }, label = { Text("Supabase URL") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(anon, { anon = it }, label = { Text("Supabase public anon key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    Row {
                                        Button(enabled = !busy, onClick = {
                                            busy = true
                                            prefs.edit().putString("project", project).putString("anon", anon).apply()
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Enter the Supabase public anon key.")
                                                    val uid = firebase.signIn(email.trim(), password)
                                                    val token = client.login(email.trim(), password)
                                                    val items = client.list(token)
                                                    firebase.sync(uid, items)
                                                    firebaseUid = uid; accessToken = token; channels = items
                                                    status = "Signed in. Channel records synced to Firebase Firestore."
                                                } catch (e: Exception) { status = e.message ?: "Sign-in failed." }
                                                busy = false
                                            }
                                        }) { Text("Sign in") }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Enter the Supabase public anon key.")
                                                    firebase.signUp(email.trim(), password)
                                                    client.signup(email.trim(), password)
                                                    status = "Created in Firebase and Supabase. Verify email if confirmation is enabled."
                                                } catch (e: Exception) { status = e.message ?: "Sign-up failed." }
                                                busy = false
                                            }
                                        }) { Text("Sign up") }
                                    }
                                    Text("Enable Email/Password in Firebase Authentication and Supabase Auth. Only use the public anon key; never put a service-role key in the app.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                } else {
                                    OutlinedTextField(label, { label = it }, label = { Text("New channel label") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    Row {
                                        Button(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    val uid = firebaseUid ?: throw Exception("Firebase session missing.")
                                                    if (label.isBlank()) throw Exception("Enter a channel label.")
                                                    client.create(token, label.trim())
                                                    label = ""
                                                    channels = client.list(token)
                                                    firebase.sync(uid, channels)
                                                    status = "Created by Supabase Function and saved in Firestore."
                                                } catch (e: Exception) { status = e.message ?: "Create failed." }
                                                busy = false
                                            }
                                        }) { Text("Add channel") }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    channels = client.list(token)
                                                    firebaseUid?.let { firebase.sync(it, channels) }
                                                    status = "Refreshed and synced to Firestore."
                                                } catch (e: Exception) { status = e.message ?: "Refresh failed." }
                                                busy = false
                                            }
                                        }) { Text("Refresh") }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = { accessToken = null; firebaseUid = null; channels = emptyList(); firebase.signOut(); status = "Signed out." }) { Text("Sign out") }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(status, color = Mint, style = MaterialTheme.typography.bodySmall)
                        if (accessToken != null) {
                            Spacer(Modifier.height(12.dp))
                            Text("YOUR CHANNELS", color = Color.White, style = MaterialTheme.typography.titleMedium)
                            LazyColumn {
                                items(channels, key = { it.id }) { channel ->
                                    Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                                        Column(Modifier.padding(14.dp)) {
                                            Text(channel.label, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                            Text("Status: " + channel.status, color = Color.LightGray)
                                            Text("WhatsApp linking is not active yet: supported QR/pairing transport is not configured.", color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
                                            if (channel.status != "disconnected") {
                                                TextButton(enabled = !busy, onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        try {
                                                            val client = api ?: throw Exception("Supabase settings missing.")
                                                            val token = accessToken ?: throw Exception("Sign in again.")
                                                            val uid = firebaseUid ?: throw Exception("Firebase session missing.")
                                                            client.disconnect(token, channel.id)
                                                            channels = client.list(token)
                                                            firebase.sync(uid, channels)
                                                            status = "Disconnected record and synced Firestore."
                                                        } catch (e: Exception) { status = e.message ?: "Disconnect failed." }
                                                        busy = false
                                                    }
                                                }) { Text("Disconnect record") }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
