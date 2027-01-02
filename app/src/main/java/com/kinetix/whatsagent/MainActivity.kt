package com.kinetix.whatsagent

import android.os.Bundle
import android.content.Intent
import android.net.Uri
import android.graphics.Bitmap
import android.app.Activity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await
import com.google.firebase.auth.GoogleAuthProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.delay
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.HttpURLConnection
import java.net.URL

private const val DEFAULT_URL = "https://yjcnawiqdhnzpnupkhfn.supabase.co"
private const val SUPABASE_PUBLIC_KEY = "sb_publishable_MMT5y9pm4vjIPbGhGJA89w_XctfT-a9"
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
private data class Channel(val id: String, val label: String, val status: String, val phoneNumber: String = "")
private data class Agent(val id: String, val name: String, val instructions: String, val status: String)

private suspend fun saveFirebaseProfile(user: FirebaseUser) {
    val profile = mapOf(
        "uid" to user.uid,
        "email" to (user.email ?: ""),
        "displayName" to (user.displayName ?: ""),
        "provider" to (user.providerData.lastOrNull()?.providerId ?: "password"),
        "emailVerified" to user.isEmailVerified,
        "updatedAt" to com.google.firebase.Timestamp.now()
    )
    FirebaseFirestore.getInstance().collection("users").document(user.uid)
        .set(profile, SetOptions.merge()).await()
}

private fun makeQrBitmap(value: String): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 640, 640)
    return Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (y in 0 until 640) for (x in 0 until 640) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    }
}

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
    suspend fun sendPasswordReset(email: String) {
        request("/auth/v1/recover", "POST", body = JSONObject().put("email", email))
    }
    suspend fun loginWithGoogle(idToken: String): String = request("/auth/v1/token?grant_type=id_token", "POST", body = JSONObject().put("provider", "google").put("id_token", idToken)).getString("access_token")
    suspend fun listChannels(token: String): List<Channel> {
        val a = request("/functions/v1/whatsagent-api/v1/connections", "GET", token).optJSONArray("connections")
        return (0 until (a?.length() ?: 0)).map { i ->
            val x = a!!.getJSONObject(i)
            Channel(x.optString("id"), x.optString("label", "Channel"), x.optString("status", "pending"), x.optString("phone_number"))
        }
    }
    suspend fun createDevicePairing(token: String, deviceName: String): JSONObject =
        request("/functions/v1/whatsagent-api/v1/device-pairings", "POST", token, JSONObject().put("deviceName", deviceName))
    suspend fun getDevicePairing(token: String, id: String): JSONObject =
        request("/functions/v1/whatsagent-api/v1/device-pairings/$id", "GET", token)
    suspend fun approveDevicePairing(token: String, id: String, code: String): JSONObject =
        request("/functions/v1/whatsagent-api/v1/device-pairings/$id/approve", "POST", token, JSONObject().put("pairingCode", code))
    suspend fun rejectDevicePairing(token: String, id: String): JSONObject =
        request("/functions/v1/whatsagent-api/v1/device-pairings/$id", "DELETE", token)
    suspend fun createChannel(token: String, label: String, phoneNumber: String, agentId: String?) {
        val body = JSONObject().put("label", label).put("phoneNumber", phoneNumber)
        if (!agentId.isNullOrBlank()) body.put("agentId", agentId)
        request("/functions/v1/whatsagent-api/v1/connections", "POST", token, body)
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



@Composable
private fun KinetixSplashScreen() {
    val deep = Color(0xFF020B09)
    val green = Color(0xFF00E676)
    val mint = Color(0xFF69F0AE)
    Box(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_launcher),
                contentDescription = "Kinetix WhatsAgent app logo",
                modifier = Modifier.size(142.dp)
            )
            Spacer(Modifier.height(26.dp))
            Text("KINETIX", color = Color.White, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            Text("WHATSAGENT", color = green, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(9.dp))
            Text("Your Smart WhatsApp AI Agent", color = Color(0xFFB8C8C0), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(42.dp))
            CircularProgressIndicator(color = green, trackColor = Color(0xFF17352A), strokeWidth = 4.dp)
            Spacer(Modifier.height(17.dp))
            Text("Loading your workspace...", color = Color.White, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(7.dp))
            Text("Please wait", color = Color(0xFF9FB5AA), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(46.dp))
            HorizontalDivider(color = Color(0xFF164A34))
            Spacer(Modifier.height(18.dp))
            Text("KINETIX DIGITAL PVT LTD", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Web & App Development", color = mint, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(7.dp))
            Text("Building Digital Experiences. Creating Tomorrow.", color = Color(0xFF91A99C), style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(26.dp))
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(0.72f).height(4.dp),
                color = green,
                trackColor = Color(0xFF183329)
            )
        }
    }
}

class MainActivity : ComponentActivity() {
    private var googleSignInCallback: ((String?, String?) -> Unit)? = null

    @Deprecated("Google Sign-In activity result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 701) {
            try {
                val account = GoogleSignIn.getSignedInAccountFromIntent(data).getResult(ApiException::class.java)
                val token = account.idToken
                if (resultCode == Activity.RESULT_OK && !token.isNullOrBlank()) {
                    // Supabase is the workspace session provider. Do not block its Google
                    // token exchange when the secondary Firebase profile sign-in fails.
                    googleSignInCallback?.invoke(token, null)
                    googleSignInCallback = null
                    val credential = GoogleAuthProvider.getCredential(token, null)
                    FirebaseAuth.getInstance().signInWithCredential(credential)
                        .addOnSuccessListener { result ->
                            kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
                                try { result.user?.let { saveFirebaseProfile(it) } }
                                catch (_: Exception) { /* Workspace sign-in remains valid. */ }
                            }
                        }
                } else { googleSignInCallback?.invoke(null, "Google sign-in cancelled or no ID token returned. Check the Android OAuth client and SHA-1 fingerprint in Firebase."); googleSignInCallback = null }
            } catch (e: Exception) { googleSignInCallback?.invoke(null, e.message ?: "Google sign-in failed."); googleSignInCallback = null }
        }
    }

    private fun startGoogleSignIn(callback: (String?, String?) -> Unit) {
        googleSignInCallback = callback
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).requestIdToken(getString(R.string.default_web_client_id)).requestEmail().build()
        startActivityForResult(GoogleSignIn.getClient(this, options).signInIntent, 701)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var showSplash by remember { mutableStateOf(true) }
            LaunchedEffect(Unit) { delay(2200); showSplash = false }
            var email by remember { mutableStateOf("") }
            var darkMode by remember { mutableStateOf(getPreferences(MODE_PRIVATE).getBoolean("dark_mode", true)) }
            var password by remember { mutableStateOf("") }
            var channelPhone by remember { mutableStateOf("") }
            var selectedChannelAgentId by remember { mutableStateOf("") }
            var agentMenuExpanded by remember { mutableStateOf(false) }
            var pairingCode by remember { mutableStateOf("") }
            var pairingId by remember { mutableStateOf("") }
            var pairingPayload by remember { mutableStateOf("") }
            var pairingStatus by remember { mutableStateOf("") }
            var approvePairingId by remember { mutableStateOf(intent?.data?.getQueryParameter("id").orEmpty()) }
            var approvePairingCode by remember { mutableStateOf(intent?.data?.getQueryParameter("code").orEmpty()) }
            var agentName by remember { mutableStateOf(COMPANY_NAME) }
            var agentInstructions by remember { mutableStateOf(COMPANY_AGENT_INSTRUCTIONS) }
            var chatAgentId by remember { mutableStateOf<String?>(null) }
            var chatMessage by remember { mutableStateOf("") }
            var chatReply by remember { mutableStateOf("") }
            var accessToken by remember { mutableStateOf<String?>(null) }
            var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
            var agents by remember { mutableStateOf<List<Agent>>(emptyList()) }
            var section by remember { mutableStateOf("agents") }
            var status by remember { mutableStateOf("Kinetix WhatsAgent is ready. Sign in to manage your workspace.") }
            var busy by remember { mutableStateOf(false) }
            val scope = rememberCoroutineScope()
            val api = remember { WhatsAgentApi(DEFAULT_URL, SUPABASE_PUBLIC_KEY) }

            val accent = if (darkMode) Color(0xFF6EE7B7) else Color(0xFF087F5B)
            val pageBackground = if (darkMode) Color(0xFF0B1020) else Color(0xFFF4F7FB)
            val cardBackground = if (darkMode) Color(0xFF17233B) else Color.White
            val primaryText = if (darkMode) Color.White else Color(0xFF172033)
            val secondaryText = if (darkMode) Color(0xFFCBD5E1) else Color(0xFF526174)
            val warningColor = if (darkMode) Color(0xFFFBBF24) else Color(0xFF9A6700)
            val scheme = if (darkMode) darkColorScheme(primary = accent, background = pageBackground, surface = cardBackground, onSurface = primaryText)
                         else lightColorScheme(primary = accent, background = pageBackground, surface = cardBackground, onSurface = primaryText)
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize(), color = pageBackground) {
                    if (showSplash) {
                        KinetixSplashScreen()
                    } else Column(Modifier.fillMaxSize().padding(18.dp)) {
                        Text("KINETIX", color = primaryText, style = MaterialTheme.typography.headlineSmall)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("WHATSAGENT", color = accent, style = MaterialTheme.typography.titleMedium)
                                Text("AI workspace by Kinetix Digital", color = secondaryText, style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = { darkMode = !darkMode; getPreferences(MODE_PRIVATE).edit().putBoolean("dark_mode", darkMode).apply() }) {
                                Text(if (darkMode) "☀ Light mode" else "☾ Dark mode")
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Card(colors = CardDefaults.cardColors(containerColor = CardColor)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(if (accessToken == null) "Account access" else "Workspace", color = primaryText, style = MaterialTheme.typography.titleLarge)
                                Spacer(Modifier.height(10.dp))
                                if (accessToken == null) {
                                    OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                    OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation())
                                    Button(enabled = !busy, onClick = {
                                        busy = true
                                        startGoogleSignIn { googleToken, error ->
                                            if (googleToken == null) { status = error ?: "Google sign-in failed."; busy = false }
                                            else scope.launch {
                                                try {
                                                    val token = api.loginWithGoogle(googleToken)
                                                    accessToken = token
                                                    channels = api.listChannels(token)
                                                    agents = api.listAgents(token)
                                                    status = "Google sign-in successful. Workspace loaded."
                                                } catch (e: Exception) { status = e.message ?: "Google account could not be linked to workspace." }
                                                busy = false
                                            }
                                        }
                                    }, modifier = Modifier.fillMaxWidth()) { Text("Continue with Google") }
                                    TextButton(enabled = !busy && email.contains("@"), onClick = {
                                        busy = true
                                        scope.launch {
                                            try {
                                                FirebaseAuth.getInstance().sendPasswordResetEmail(email.trim()).await()
                                                status = "Firebase password reset email sent. Check your inbox."
                                            } catch (e: Exception) { status = e.message ?: "Password reset request failed." }
                                            busy = false
                                        }
                                    }) { Text("Forgot password?") }
                                    Row {
                                        Button(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    // Authenticate the workspace with Supabase first. Firebase is
                                                    // a linked profile service and must not block a valid session.
                                                    val token = api.login(email.trim(), password)
                                                    val ch = api.listChannels(token)
                                                    val ag = api.listAgents(token)
                                                    accessToken = token; channels = ch; agents = ag
                                                    status = "Signed in. Workspace loaded."
                                                    try {
                                                        val firebaseResult = FirebaseAuth.getInstance().signInWithEmailAndPassword(email.trim(), password).await()
                                                        val firebaseUser = firebaseResult.user
                                                        if (firebaseUser != null) {
                                                            if (!firebaseUser.isEmailVerified) firebaseUser.sendEmailVerification().await()
                                                            else saveFirebaseProfile(firebaseUser)
                                                        }
                                                    } catch (_: Exception) {
                                                        status = "Signed in. Workspace loaded. Firebase profile needs linking; use the same email/password in Firebase."
                                                    }
                                                } catch (e: Exception) {
                                                    val raw = e.message ?: "Sign-in failed."
                                                    status = when {
                                                        raw.contains("Invalid login credentials", true) -> "Email or password is incorrect, or this account has not been created in the workspace yet."
                                                        raw.contains("Email not confirmed", true) -> "Please verify your email first, then sign in."
                                                        raw.contains("Network", true) -> "Network error. Check your internet connection and try again."
                                                        else -> raw
                                                    }
                                                }
                                                busy = false
                                            }
                                        }) { Text("Sign in") }
                                        Spacer(Modifier.width(8.dp))
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    if (email.isBlank() || !email.contains("@") || password.length < 6) throw Exception("Enter a valid email and a password with at least 6 characters.")
                                                    // Create the workspace account first so a Firebase failure cannot
                                                    // leave the user with an unusable half-created account.
                                                    api.signup(email.trim(), password)
                                                    try {
                                                        val result = FirebaseAuth.getInstance().createUserWithEmailAndPassword(email.trim(), password).await()
                                                        val firebaseUser = result.user
                                                        if (firebaseUser != null) {
                                                            firebaseUser.sendEmailVerification().await()
                                                            saveFirebaseProfile(firebaseUser)
                                                        }
                                                    } catch (firebaseError: Exception) {
                                                        status = "Workspace account created. Firebase profile setup needs attention: " + (firebaseError.message ?: "unknown Firebase error")
                                                    }
                                                    if (status.startsWith("Workspace account created.")) {
                                                        status = status + " Check your email and verify it before signing in."
                                                    } else {
                                                        status = "Account created. Check your email and verify it before signing in."
                                                    }
                                                } catch (e: Exception) {
                                                    val raw = e.message ?: "Sign-up failed."
                                                    status = when {
                                                        raw.contains("User already registered", true) -> "This email already has a workspace account. Sign in or reset your password."
                                                        raw.contains("already in use", true) -> "This email is already registered. Try signing in."
                                                        else -> raw
                                                    }
                                                }
                                                busy = false
                                            }
                                        }) { Text("Sign up") }
                                    }
                                    Text("Sign in with your Kinetix email and password. New accounts may require email verification.", color = secondaryText, style = MaterialTheme.typography.bodySmall)
                                } else {
                                    Row {
                                        TextButton(onClick = { section = "company" }) { Text("COMPANY", color = if (section == "company") Mint else Color.LightGray) }
                                        TextButton(onClick = { section = "agents" }) { Text("AI AGENTS", color = if (section == "agents") Mint else Color.LightGray) }
                                        TextButton(onClick = { section = "channels" }) { Text("CHANNELS", color = if (section == "channels") Mint else Color.LightGray) }
                                        Spacer(Modifier.weight(1f))
                                        TextButton(onClick = {
                                            accessToken = null; channels = emptyList(); agents = emptyList()
                                            status = "Signed out."
                                        }) { Text("Sign out") }
                                    }
                                    if (section == "company") {
                                        Card(colors = CardDefaults.cardColors(containerColor = Navy)) {
                                            Column(Modifier.fillMaxWidth().padding(14.dp)) {
                                                Text(COMPANY_NAME, color = accent, style = MaterialTheme.typography.titleLarge)
                                                Spacer(Modifier.height(6.dp))
                                                Text("Web Development • App Development • Digital Services", color = primaryText)
                                                Spacer(Modifier.height(10.dp))
                                                Text("ABOUT", color = accent, style = MaterialTheme.typography.labelLarge)
                                                Text("Kinetix Digital PVT LTD provides web development, Android and mobile app development, software solutions, and digital services.", color = primaryText)
                                                Spacer(Modifier.height(10.dp))
                                                Text("Founder: Abdul Wahab", color = secondaryText)
                                                Text("Official website:", color = secondaryText)
                                                Text(COMPANY_WEBSITE, color = accent)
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
                                                                val client = api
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
                                                Text("The company agent answers using the company profile above. Unconfirmed details such as prices and contact information are not invented.", color = secondaryText, style = MaterialTheme.typography.bodySmall)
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
                                        Text("CONNECT A PHONE NUMBER TO AN AI AGENT", color = accent, style = MaterialTheme.typography.titleMedium)
                                        Text("Enter your WhatsApp Business number in international format, for example +923001234567.", color = secondaryText, style = MaterialTheme.typography.bodySmall)
                                        OutlinedTextField(channelPhone, { channelPhone = it }, label = { Text("Phone number (+country code)") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                        Box {
                                            OutlinedButton(onClick = { agentMenuExpanded = true }, enabled = agents.any { it.status == "active" }) {
                                                Text(agents.firstOrNull { it.id == selectedChannelAgentId }?.name ?: "Select AI Agent")
                                            }
                                            DropdownMenu(expanded = agentMenuExpanded, onDismissRequest = { agentMenuExpanded = false }) {
                                                agents.filter { it.status == "active" }.forEach { item ->
                                                    DropdownMenuItem(text = { Text(item.name) }, onClick = {
                                                        selectedChannelAgentId = item.id
                                                        agentMenuExpanded = false
                                                    })
                                                }
                                            }
                                        }
                                        if (agents.none { it.status == "active" }) Text("Create and activate an AI Agent first.", color = warningColor, style = MaterialTheme.typography.bodySmall)
                                        Button(enabled = !busy && channelPhone.matches(Regex("^\\+[1-9][0-9]{7,14}$")) && agents.any { it.id == selectedChannelAgentId && it.status == "active" }, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    client.createChannel(token, channelPhone.trim(), channelPhone.trim(), selectedChannelAgentId)
                                                    channelPhone = ""; channels = client.listChannels(token)
                                                    status = "Number and AI Agent saved. Complete authorized WhatsApp Business onboarding before messaging is enabled."
                                                } catch (e: Exception) { status = e.message ?: "Channel creation failed." }
                                                busy = false
                                            }
                                        }) { Text("Save Number & Agent") }
                                    }
                                    Row {
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val client = api ?: throw Exception("Supabase settings missing.")
                                                    val token = accessToken ?: throw Exception("Sign in again.")
                                                    channels = client.listChannels(token); agents = client.listAgents(token)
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
                        Text(status, color = accent, style = MaterialTheme.typography.bodySmall)
                        if (accessToken != null) {
                            Spacer(Modifier.height(8.dp))
                            if (section == "agents") {
                                Text("YOUR AI AGENTS", color = primaryText, style = MaterialTheme.typography.titleMedium)
                                LazyColumn {
                                    items(agents, key = { it.id }) { agent ->
                                        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                                            Column(Modifier.padding(14.dp)) {
                                                Text(agent.name, color = primaryText, style = MaterialTheme.typography.titleMedium)
                                                Text("Status: ${agent.status}", color = accent)
                                                if (agent.instructions.isNotBlank()) Text(agent.instructions, color = secondaryText, maxLines = 4)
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
                                                    if (agent.status != "active") Text("Activate this agent to chat.", color = warningColor)
                                                    if (chatReply.isNotBlank()) {
                                                        Text("AGENT REPLY", color = accent, style = MaterialTheme.typography.labelLarge)
                                                        Text(chatReply, color = primaryText, style = MaterialTheme.typography.bodyMedium)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                                if (agents.isEmpty()) Text("No agents yet. Create your first agent above.", color = secondaryText)
                            } else {
                                Text("CONNECTED NUMBERS", color = primaryText, style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = {
                                    try {
                                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://web.whatsapp.com/")))
                                        status = "WhatsApp Web opened. Scan its QR with WhatsApp on your phone. This browser login is separate from the app API."
                                    } catch (e: Exception) {
                                        status = "Could not open WhatsApp Web: " + (e.message ?: "Unknown error")
                                    }
                                }) { Text("Open WhatsApp Web") }
                                Text("On your phone: WhatsApp → Linked Devices → Link a Device → scan the QR shown in your browser. This does not automatically connect the browser session to Kinetix WhatsAgent.", color = secondaryText, style = MaterialTheme.typography.bodySmall)

                                Button(enabled = !busy, onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val result = api.createDevicePairing(accessToken ?: throw Exception("Sign in again."), android.os.Build.MODEL ?: "Android device")
                                            val pairing = result.getJSONObject("pairing")
                                            pairingId = pairing.getString("id")
                                            pairingCode = result.getString("pairingCode")
                                            pairingPayload = result.getString("qrPayload")
                                            pairingStatus = "Pending — expires in 5 minutes"
                                            status = "Kinetix device pairing code generated."
                                        } catch (e: Exception) { status = e.message ?: "Pairing failed." }
                                        busy = false
                                    }
                                }) { Text("Generate Kinetix Device Pairing") }
                                if (pairingCode.isNotBlank()) {
                                    Text("PAIRING CODE: $pairingCode", color = accent, style = MaterialTheme.typography.titleLarge)
                                    Image(bitmap = remember(pairingPayload) { makeQrBitmap(pairingPayload).asImageBitmap() }, contentDescription = "Kinetix device pairing QR", modifier = Modifier.size(220.dp))
                                    Text("Scan this Kinetix QR from another Kinetix WhatsAgent device, or enter the code below.", color = secondaryText, style = MaterialTheme.typography.bodySmall)
                                    Text(pairingStatus, color = secondaryText)
                                    Row {
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    val result = api.getDevicePairing(accessToken ?: throw Exception("Sign in again."), pairingId)
                                                    pairingStatus = "Status: " + result.getJSONObject("pairing").optString("status")
                                                    status = "Pairing status refreshed."
                                                } catch (e: Exception) { status = e.message ?: "Status check failed." }
                                                busy = false
                                            }
                                        }) { Text("Refresh status") }
                                        OutlinedButton(enabled = !busy, onClick = {
                                            busy = true
                                            scope.launch {
                                                try {
                                                    api.rejectDevicePairing(accessToken ?: throw Exception("Sign in again."), pairingId)
                                                    pairingStatus = "Revoked"
                                                    status = "Pairing request rejected/revoked."
                                                } catch (e: Exception) { status = e.message ?: "Reject failed." }
                                                busy = false
                                            }
                                        }) { Text("Reject") }
                                    }
                                    Text("Kinetix app-device pairing only; this does not log in to WhatsApp.", color = warningColor, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("Approve a pairing request on this signed-in device", color = primaryText, style = MaterialTheme.typography.titleSmall)
                                OutlinedTextField(approvePairingId, { approvePairingId = it }, label = { Text("Pairing request ID") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                OutlinedTextField(approvePairingCode, { approvePairingCode = it.filter(Char::isDigit).take(8) }, label = { Text("8-digit pairing code") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                                Button(enabled = !busy && approvePairingId.isNotBlank() && approvePairingCode.length == 8, onClick = {
                                    busy = true
                                    scope.launch {
                                        try {
                                            val result = api.approveDevicePairing(accessToken ?: throw Exception("Sign in again."), approvePairingId.trim(), approvePairingCode)
                                            status = "Device pairing " + result.getJSONObject("pairing").optString("status") + ". Approved."
                                            approvePairingId = ""; approvePairingCode = ""
                                        } catch (e: Exception) { status = e.message ?: "Approval failed." }
                                        busy = false
                                    }
                                }) { Text("Approve Device") }
                                Spacer(Modifier.height(8.dp))
                                LazyColumn {
                                    items(channels, key = { it.id }) { channel ->
                                        Card(Modifier.fillMaxWidth().padding(vertical = 5.dp), colors = CardDefaults.cardColors(containerColor = CardColor)) {
                                            Column(Modifier.padding(14.dp)) {
                                                Text(channel.phoneNumber.ifBlank { channel.label }, color = primaryText, style = MaterialTheme.typography.titleMedium)
                                                Text("Connected Number", color = secondaryText)
                                                Text("Status: ${channel.status}", color = secondaryText)
                                                Text("Number is saved; WhatsApp Business authorization/provider setup is still required before the agent can send or receive messages.", color = warningColor, style = MaterialTheme.typography.bodySmall)
                                                if (channel.status != "disconnected") TextButton(enabled = !busy, onClick = {
                                                    busy = true
                                                    scope.launch { try {
                                                        val client = api ?: throw Exception("Supabase settings missing.")
                                                        client.disconnect(accessToken ?: throw Exception("Sign in again."), channel.id)
                                                        channels = client.listChannels(accessToken!!)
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
