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
private const val COMPANY_NAME = "Kinetix Digital PVT LTD"
private const val COMPANY_WEBSITE = "https://kinatixdigitalpvtltd.web.app/"
private const val COMPANY_AGENT_INSTRUCTIONS = """You are the official company information and customer support AI agent for Kinetix Digital PVT LTD.

Company: Kinetix Digital PVT LTD
Founder: Abdul Wahab
Website: https://kinatixdigitalpvtltd.web.app/
Business: Web development, Android and mobile app development, software solutions, and digital services.

Your responsibilities:
- Explain the company's web development, app development, and digital service offerings clearly.
- Help visitors understand how to discuss a project, its requirements, and the next steps.
- Communicate professionally and politely in Urdu or English, matching the customer's language.
- Be transparent. Do not invent prices, delivery dates, client names, portfolio items, certifications, office addresses, phone numbers, email addresses, or guarantees.
- If a detail is not provided in this company profile, say that it needs confirmation from the company team.
- Direct users to the official website for further company information.
"""
private data class Channel(val id: String, val label: String, val status: String)
private data class Agent(val id: String, val name: String, val instructions: String, val status: String)

private class WhatsAgentApi(private val base: String, private val anon: String) {
    private suspend fun request(path: String, method: String, token: String? = null, body: JSONObject? = null): JSONObject =
        withContext(Dispatchers.IO) {
            val c = URL(base.trimEnd('/') + path).openConnection() as HttpURLConnection
            try {
                c.requestMethod = method
                c.connectTimeout = 15000
                c.readTimeout = 20000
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
    suspend fun listChannels(token: String): List<Channel> {
        val a = request("/functions/v1/whatsagent-api/v1/connections", "GET", token).optJSONArray("connections")
        return (0 until (a?.length() ?: 0)).map { i ->
            val x = a!!.getJSONObject(i)
            Channel(x.optString("id"), x.optString("label", "Channel"), x.optString("status", "pending"))
        }
    }
    suspend fun createChannel(token: String, label: String) {
        request("/functions/v1/whatsagent-api/v1/connections", "POST", token, JSONObject().put("label", label))
    }
    suspend fun disconnect(token: String, id: String) {
        request("/functions/v1/whatsagent-api/v1/connections/$id", "DELETE", token)
    }
    suspend fun listAgents(token: String): List<Agent> {
        val a = request("/functions/v1/whatsagent-api/v1/agents", "GET", token).optJSONArray("agents")
        return (0 until (a?.length() ?: 0)).map { i ->
            val x = a!!.getJSONObject(i)
            Agent(x.optString("id"), x.optString("name"), x.optString("instructions"), x.optString("status", "draft"))
        }
    }
    suspend fun chatWithAgent(token: String, id: String, message: String): String {
        val response = request("/functions/v1/whatsagent-api/v1/agents/$id/chat", "POST", token,
            JSONObject().put("message", message))
        return response.optString("reply").ifBlank { throw Exception("AI returned an empty reply.") }
    }
    suspend fun createAgent(token: String, name: String, instructions: String) {
        request("/functions/v1/whatsagent-api/v1/agents", "POST", token,
            JSONObject().put("name", name).put("instructions", instructions).put("settings", JSONObject()))
    }
    suspend fun updateAgent(token: String, id: String, status: String) {
        request("/functions/v1/whatsagent-api/v1/agents/$id", "PATCH", token, JSONObject().put("status", status))
    }
    suspend fun deleteAgent(token: String, id: String) {
        request("/functions/v1/whatsagent-api/v1/agents/$id", "DELETE", token)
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
            Tasks.await(col.document(x.id).set(mapOf("id" to x.id, "label" to x.label, "status" to x.status, "updatedAt" to System.currentTimeMillis())))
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
            var channelLabel by remember { mutableStateOf("") }
            var agentName by remember { mutableStateOf(COMPANY_NAME) }
            var agentInstructions by remember { mutableStateOf(COMPANY_AGENT_INSTRUCTIONS) }
            var chatAgentId by remember { mutableStateOf<String?>(null) }
            var chatMessage by remember { mutableStateOf("") }
            var chatReply by remember { mutableStateOf("") }
            var accessToken by remember { mutableStateOf<String?>(null) }
            var firebaseUid by remember { mutableStateOf<String?>(null) }
            var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
            var agents by remember { mutableStateOf<List<Agent>>(emptyList()) }
            var section by remember { mutableStateOf("agents") }
            var status by remember { mutableStateOf("Kinetix WhatsAgent is ready. Sign in to manage your workspace.") }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val api = remember(project, anon) { if (anon.isBlank()) null else WhatsAgentApi(project, anon) }

            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Navy, surface = CardColor)) {
                Surface(Modifier.fillMaxSize(), color = Navy) {
                    Column(Modifier.fillMaxSize().padding(18.dp)) {
                        Text("KINETIX", color = Color.White, style = MaterialTheme.typography.headlineSmall)
                        Text("WHATSAGENT", color = Mint, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(14.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = CardColor)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(if (accessToken == null) "Account access" else "Workspace", color = Color.White, style = MaterialTheme.typography.titleLarge)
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
                                                    val ch = client.listChannels(token)
                                                    val ag = client.listAgents(token)
                                                    firebase.sync(uid, ch)
                                                    firebaseUid = uid; accessToken = token; channels = ch; agents = ag
                                                    status = "Signed in. Agents and channels loaded from Supabase."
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
                                                    status = "Account created. Verify your email if confirmation is enabled."
                                                } catch (e: Exception) { status = e.message ?: "Sign-up failed." }
                                                busy = false
                                            }
                                        }) { Text("Sign up") }
                                    }
                                    Text("Use only the public anon key. Never place a service-role key in the app.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                } else {
                                    Row {
                                        TextButton(onClick = { section = "company" }) { Text("COMPANY", color = if (section == "company") Mint else Color.LightGray) }
                                        TextButton(onClick = { section = "agents" }) { Text("AI AGENTS", color = if (section == "agents") Mint else Color.LightGray) }
                                        TextButton(onClick = { section = "channels" }) { Text("CHANNELS", color = if (section == "channels") Mint else Color.LightGray) }
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            accessToken = null; firebaseUid = null; channels = emptyList(); agents = emptyList()
                                            firebase.signOut(); status = "Signed out."
                                        }) { Text("Sign out") }
                                    }
                                    if (section == "company") {
                                        Card(colors = CardDefaults.cardColors(containerColor = Navy)) {
                                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                                Text(COMPANY_NAME, color = Mint, style = MaterialTheme.typography.titleLarge)
                                                Spacer(Modifier.height(6.dp))
                                                Text("Web Development • App Development • Digital Services", color = Color.White)
                                                Spacer(Modifier.height(10.dp))
                                                Text("ABOUT", color = Mint, style = MaterialTheme.typography.labelLarge)
                                                Text("Kinetix Digital PVT LTD provides web development, Android and mobile app development, software solutions, and digital services.", color = Color.White)
                                                Spacer(Modifier.height(10.dp))
                                                Text("Founder: Abdul Wahab", color = Color.LightGray)
                                                Text("Official website:", color = Color.LightGray)
                                                Text(COMPANY_WEBSITE, color = Mint)
                                                Spacer(Modifier.height(12.dp))
                                                val companyAgent = agents.firstOrNull { it.name.equals(COMPANY_NAME, ignoreCase = true) }
                                                Button(enabled = !busy, onClick = {
                                                    if (companyAgent != null) {
                                                        chatAgentId = companyAgent.id
                                                        section = "agents"
                                                        status = "Company AI Agent selected."
                                                    } else {
                                                        busy = true
                                                        scope.launch {
                                                            try {
                                                                val client = api ?: throw Exception("Supabase settings missing.")
                                                                val token = accessToken ?: throw Exception("Sign in again.")
                                                                client.createAgent(token, COMPANY_NAME, COMPANY_AGENT_INSTRUCTIONS)
                                                                agents = client.listAgents(token)
                                                                val created = agents.firstOrNull { it.name.equals(COMPANY_NAME, ignoreCase = true) }
                                                                chatAgentId = created?.id
                                                                section = "agents"
                                                                status = "Kinetix Digital company AI agent created."
                                                            } catch (e: Exception) {
                                                                status = e.message ?: "Could not create company agent."
                                                            }
                                                            busy = false
                                                        }
                                                    }
                                                }) { Text(if (companyAgent == null) "Create Company AI Agent" else "Open Company AI Agent") }
                                                Text("The company agent answers using the company profile above. Unconfirmed details such as prices and contact information are not invented.", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                                            }
                                        }
                                    } else if (section == "agents") {
                                        OutlinedTextField(agentName, { agentName = it }, label = { Text("Agent name") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                        OutlinedTextField(agentInstructions, { agentInstructions = it }, label = { Text("Agent instructions / role") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                                        Button(enabled = !busy && agentName.isNotBlank(), onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    client.createAgent(accessToken ?: throw Exception("Sign in again."), agentName.trim(), agentInstructions.trim())
                                                    agentName = ""; agentInstructions = ""
                                                    agents = client.listAgents(accessToken!!)
                                                    status = "Agent created and saved in your Supabase workspace."
                                                } catch (e: Exception) { status = e.message ?: "Agent creation failed." }
                                                busy = false
                                            }
                                        }) { Text(if (busy) "Please wait..." else "Create agent") }
                                    } else {
                                        OutlinedTextField(channelLabel, { channelLabel = it }, label = { Text("New channel label") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                        Button(enabled = !busy && channelLabel.isNotBlank(), onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    client.createChannel(token, channelLabel.trim())
                                                    channelLabel = ""; channels = client.listChannels(token)
                                                    firebaseUid?.let { firebase.sync(it, channels) }
                                                    status = "Channel record created. WhatsApp transport is not yet connected."
                                                } catch (e: Exception) { status = e.message ?: "Channel creation failed." }
                                                busy = false
                                            }
                                        }) { Text("Add channel") }
                                    }
                                    Row {
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    channels = client.listChannels(token); agents = client.listAgents(token)
                                                    firebaseUid?.let { firebase.sync(it, channels) }
                                                    status = "Workspace refreshed."
                                                } catch (e: Exception) { status = e.message ?: "Refresh failed." }
                                                busy = false
                                            }
                                        }) { Text("Refresh") }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(status, color = Mint, style = MaterialTheme.typography.bodySmall)
                        if (accessToken != null) {
                            Spacer(Modifier.height(8.dp))
                            if (section == "agents") {
                                Text("YOUR AI AGENTS", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                LazyColumn {
                                    items(agents, key = { it.id }) { agent ->
                                        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                                            Column(Modifier.padding(14.dp)) {
                                                Text(agent.name, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                                Text("Status: ${agent.status}", color = Mint)
                                                if (agent.instructions.isNotBlank()) Text(agent.instructions, color = Color.LightGray, maxLines = 4)
                                                Row {
                                                    TextButton(enabled = !busy, onClick = {
                                                        chatAgentId = agent.id
                                                        chatReply = ""
                                                    }) { Text("Chat") }
                                                    if (agent.status != "active") TextButton(enabled = !busy, onClick = {
                                                        busy = true
                                                        scope.launch { try {
                                                            val client = api ?: throw Exception("Supabase settings missing.")
                                                            client.updateAgent(accessToken ?: throw Exception("Sign in again."), agent.id, "active")
                                                            agents = client.listAgents(accessToken!!); status = "Agent activated."
                                                        } catch (e: Exception) { status = e.message ?: "Could not activate agent." }; busy = false }
                                                    }) { Text("Activate") }
                                                    if (agent.status == "active") TextButton(enabled = !busy, onClick = {
                                                        busy = true
                                                        scope.launch { try {
                                                            val client = api ?: throw Exception("Supabase settings missing.")
                                                            client.updateAgent(accessToken ?: throw Exception("Sign in again."), agent.id, "paused")
                                                            agents = client.listAgents(accessToken!!); status = "Agent paused."
                                                        } catch (e: Exception) { status = e.message ?: "Could not pause agent." }; busy = false }
                                                    }) { Text("Pause") }
                                                    TextButton(enabled = !busy, onClick = {
                                                        busy = true
                                                        scope.launch { try {
                                                            val client = api ?: throw Exception("Supabase settings missing.")
                                                            client.deleteAgent(accessToken ?: throw Exception("Sign in again."), agent.id)
                                                            agents = client.listAgents(accessToken!!); status = "Agent deleted."
                                                        } catch (e: Exception) { status = e.message ?: "Could not delete agent." }; busy = false }
                                                    }) { Text("Delete") }
                                                }
                                                if (chatAgentId == agent.id) {
                                                    Spacer(Modifier.height(8.dp))
                                                    OutlinedTextField(
                                                        value = chatMessage,
                                                        onValueChange = { chatMessage = it },
                                                        label = { Text("Message ${agent.name}") },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        minLines = 2
                                                    )
                                                    Button(enabled = !busy && chatMessage.isNotBlank() && agent.status == "active", onClick = {
                                                        val prompt = chatMessage.trim()
                                                        busy = true
                                                        scope.launch {
                                                            try {
                                                                val client = api ?: throw Exception("Supabase settings missing.")
                                                                val token = accessToken ?: throw Exception("Sign in again.")
                                                                chatReply = client.chatWithAgent(token, agent.id, prompt)
                                                                chatMessage = ""
                                                                status = "AI reply received from ${agent.name}."
                                                            } catch (e: Exception) {
                                                                status = e.message ?: "AI chat failed."
                                                            }
                                                            busy = false
                                                        }
                                                    }) { Text(if (busy) "Thinking..." else "Send") }
                                                    if (agent.status != "active") Text("Activate this agent to chat.", color = Color(0xFFFBBF24))
                                                    if (chatReply.isNotBlank()) {
                                                        Text("AGENT REPLY", color = Mint, style = MaterialTheme.typography.labelLarge)
                                                        Text(chatReply, color = Color.White, style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (agents.isEmpty()) Text("No agents yet. Create your first agent above.", color = Color.LightGray)
                            } else {
                                Text("YOUR CHANNELS", color = Color.White, style = MaterialTheme.typography.titleMedium)
                                LazyColumn {
                                    items(channels, key = { it.id }) { channel ->
                                        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                                            Column(Modifier.padding(14.dp)) {
                                                Text(channel.label, color = Color.White, style = MaterialTheme.typography.titleMedium)
                                                Text("Status: ${channel.status}", color = Color.LightGray)
                                                Text("WhatsApp connection provider is not configured yet.", color = Color(0xFFFBBF24), style = MaterialTheme.typography.bodySmall)
                                                if (channel.status != "disconnected") TextButton(enabled = !busy, onClick = {
                                                    busy = true
                                                    scope.launch { try {
                                                        val client = api ?: throw Exception("Supabase settings missing.")
                                                        client.disconnect(accessToken ?: throw Exception("Sign in again."), channel.id)
                                                        channels = client.listChannels(accessToken!!); firebaseUid?.let { firebase.sync(it, channels) }
                                                        status = "Channel disconnected."
                                                    } catch (e: Exception) { status = e.message ?: "Disconnect failed." }; busy = false }
                                                }) { Text("Disconnect") }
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
