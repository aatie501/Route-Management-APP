package pk.aqibmediacentre

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { AuthApp(getSharedPreferences("amc_session", Context.MODE_PRIVATE)) } }
    }
}

private data class AuthResult(val accessToken: String, val refreshToken: String, val email: String)

private fun login(email: String, password: String): AuthResult {
    val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/token?grant_type=password")
    val conn = (endpoint.openConnection() as HttpURLConnection).apply {
        requestMethod = "POST"
        connectTimeout = 15000
        readTimeout = 15000
        doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
    }
    conn.outputStream.use { it.write(JSONObject().put("email", email).put("password", password).toString().toByteArray()) }
    val code = conn.responseCode
    val body = (if (code in 200..299) conn.inputStream else conn.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
    conn.disconnect()
    if (code !in 200..299) {
        val message = runCatching { JSONObject(body).optString("msg").ifBlank { JSONObject(body).optString("message") } }.getOrDefault("")
        throw IllegalStateException(message.ifBlank { "Sign-in failed (HTTP $code)" })
    }
    val json = JSONObject(body)
    val userEmail = json.optJSONObject("user")?.optString("email") ?: email
    val accessToken = json.getString("access_token")
    val db = (URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/rest/v1/customers?select=id&limit=1").openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 15000
        readTimeout = 15000
        setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
        setRequestProperty("Authorization", "Bearer $accessToken")
    }
    val dbCode = db.responseCode
    db.disconnect()
    if (dbCode !in 200..299) throw IllegalStateException("Signed in, but administrator database access failed (HTTP $dbCode). Check the admin role and RLS policies.")
    return AuthResult(accessToken, json.getString("refresh_token"), userEmail)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthApp(prefs: android.content.SharedPreferences) {
    var email by remember { mutableStateOf("danieaqib@gmail.com") }
    var password by remember { mutableStateOf("") }
    var token by remember { mutableStateOf(prefs.getString("access_token", null)) }
    var signedInEmail by remember { mutableStateOf(prefs.getString("email", "") ?: "") }
    var message by remember { mutableStateOf("Sign in with your Supabase administrator account.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    if (token.isNullOrBlank()) {
        Scaffold(topBar = { TopAppBar(title = { Text("AQIB MEDIA CENTRE") }) }) { padding ->
            Column(Modifier.padding(padding).padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Administrator Login", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(password, { password = it }, label = { Text("Password") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                Button(
                    enabled = !busy && email.isNotBlank() && password.isNotBlank(),
                    onClick = {
                        busy = true
                        message = "Signing in…"
                        scope.launch {
                            try {
                                val result = withContext(Dispatchers.IO) { login(email.trim(), password) }
                                prefs.edit().putString("access_token", result.accessToken).putString("refresh_token", result.refreshToken).putString("email", result.email).apply()
                                token = result.accessToken
                                signedInEmail = result.email
                                password = ""
                                message = "Signed in successfully."
                            } catch (e: Exception) {
                                message = e.message ?: "Unable to sign in."
                            } finally { busy = false }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (busy) "Please wait…" else "Sign in") }
                Text(message, style = MaterialTheme.typography.bodyMedium)
                Text("Use your existing Supabase Auth password. This app never asks for your database secret key.", style = MaterialTheme.typography.bodySmall)
            }
        }
    } else {
        Scaffold(topBar = { TopAppBar(title = { Text("AQIB MEDIA CENTRE") }, actions = {
            TextButton(onClick = {
                prefs.edit().clear().apply()
                token = null
                signedInEmail = ""
                message = "Signed out."
            }) { Text("Sign out") }
        }) }) { padding ->
            Column(Modifier.padding(padding).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Welcome", style = MaterialTheme.typography.headlineMedium)
                Text(signedInEmail)
                Text("Authenticated session stored on this device.")
                Text("Customer, application, invoice and payment modules will be enabled after authenticated database access is tested.")
            }
        }
    }
}
