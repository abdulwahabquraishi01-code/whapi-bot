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
            val connection = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                connection.requestMethod = method
                connection.connectTimeout = 15000
                connection.readTimeout = 15000
                connection.setRequestProperty("apikey", anon)
                connection.setRequestProperty("Content-Type", "application/json")
                if (token != null) connection.setRequestProperty("Authorization", "Bearer " + token)
                if (body != null) {
                    connection.doOutput = true
                    connection.outputStream.use { it.write(body.toString().toByteArray()) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val text = stream?.bufferedReader()?.use { it.readText() } ?: "{}"
                val json = if (text.isBlank()) JSONObject() else JSONObject(text)
                if (code !in 200..299) throw Exception(json.optString("msg", json.optString("error_description", json.optString("error", "HTTP " + code))))
                json
            } finally { connection.disconnect() }
        }

    suspend fun login(email: String, password: String): String =
        request("/auth/v1/token?grant_type=password", "POST", body = JSONObject().put("email", email).put("password", password)).getString("access_token")

    suspend fun signup(email: String, password: String) {
        request("/auth/v1/signup", "POST", body = JSONObject().put("email", email).put("password", password))
    }

    suspend fun list(token: String): List<Channel> {
        val array = request("/functions/v1/whatsagent-api/v1/connections", "GET", token).optJSONArray("connections")
        return (0 until (array?.length() ?: 0)).map { i ->
            val item = array!!.getJSONObject(i)
            Channel(item.optString("id"), item.optString("label", "Channel"), item.optString("status", "pending"))
        }
    }

    suspend fun create(token: String, label: String) {
        request("/functions/v1/whatsagent-api/v1/connections", "POST", token, JSONObject().put("label", label))
    }

    suspend fun disconnect(token: String, id: String) {
        request("/functions/v1/whatsagent-api/v1/connections/" + id, "DELETE", token)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("kinetix_whatsagent", MODE_PRIVATE)
        setContent {
            var project by remember { mutableStateOf(prefs.getString("project", DEFAULT_URL) ?: DEFAULT_URL) }
            var anon by remember { mutableStateOf(prefs.getString("anon", "") ?: "") }
            var email by remember { mutableStateOf("") }
            var password by remember { mutableStateOf("") }
            var label by remember { mutableStateOf("") }
            var accessToken by remember { mutableStateOf<String?>(null) }
            var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
            var status by remember { mutableStateOf("Enter your Supabase public anon key to start.") }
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
                                    OutlinedTextField(anon, { anon = it }, label = { Text("Public anon key") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    Row {
                                        Button(enabled = !busy, onClick = {
                                            busy = true
                                            prefs.edit().putString("project", project).putString("anon", anon).apply()
                                            scope.launch {
                                                try {
                                                    accessToken = (api ?: throw Exception("Public anon key is required.")).login(email.trim(), password)
                                                    channels = api.list(accessToken!!)
                                                    status = "Signed in successfully."
                                                } catch (e: Exception) { status = e.message ?: "Sign-in failed." }
                                                busy = false
                                            }
                                        }) { Text("Sign in") }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    (api ?: throw Exception("Public anon key is required.")).signup(email.trim(), password)
                                                    status = "Sign-up submitted. Check email if confirmation is enabled."
                                                } catch (e: Exception) { status = e.message ?: "Sign-up failed." }
                                                busy = false
                                            }
                                        }) { Text("Sign up") }
                                    }
                                    Text("Use only the public anon key. Never put a service-role key in the app.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                } else {
                                    OutlinedTextField(label, { label = it }, label = { Text("New channel label") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    Row {
                                        Button(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    api!!.create(accessToken!!, label.trim())
                                                    label = ""
                                                    channels = api.list(accessToken!!)
                                                    status = "Channel record created."
                                                } catch (e: Exception) { status = e.message ?: "Create failed." }
                                                busy = false
                                            }
                                        }) { Text("Add channel") }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try { channels = api!!.list(accessToken!!); status = "Channels refreshed." }
                                                catch (e: Exception) { status = e.message ?: "Refresh failed." }
                                                busy = false
                                            }
                                        }) { Text("Refresh") }
                                        Spacer(Modifier.width(8.dp))
                                        TextButton(onClick = { accessToken = null; channels = emptyList(); status = "Signed out." }) { Text("Sign out") }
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
                                            Text("WhatsApp device is not linked. QR/pairing transport is not configured.", color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
                                            if (channel.status != "disconnected") {
                                                TextButton(enabled = !busy, onClick = {
                                                    busy = true
                                                    scope.launch {
                                                        try {
                                                            api!!.disconnect(accessToken!!, channel.id)
                                                            channels = api.list(accessToken!!)
                                                            status = "Channel record disconnected."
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
