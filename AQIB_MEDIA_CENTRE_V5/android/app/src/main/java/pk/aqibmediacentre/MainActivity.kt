package pk.aqibmediacentre

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Dashboard() } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Dashboard() {
    var selected by remember { mutableStateOf("Dashboard") }
    var connectionStatus by remember { mutableStateOf("Not tested") }
    var checking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val sections = listOf("Dashboard", "Customers", "Applications", "Invoices", "Payments", "Expenses", "Reports", "Settings")

    Scaffold(topBar = { TopAppBar(title = { Text("AQIB MEDIA CENTRE") }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            Text("Route Management V5", style = MaterialTheme.typography.headlineSmall)
            Text("Native Android • Supabase cloud connection", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            Text("Choose a module", style = MaterialTheme.typography.titleMedium)
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                items(sections.size) { index ->
                    val name = sections[index]
                    OutlinedButton(onClick = { selected = name }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                }
            }
            Text("Selected: $selected")
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Cloud: $connectionStatus", modifier = Modifier.weight(1f))
                Button(
                    enabled = !checking,
                    onClick = {
                        checking = true
                        connectionStatus = "Checking…"
                        scope.launch {
                            connectionStatus = withContext(Dispatchers.IO) {
                                try {
                                    val endpoint = URL(BuildConfig.SUPABASE_URL.trimEnd('/') + "/auth/v1/health")
                                    val connection = (endpoint.openConnection() as HttpURLConnection).apply {
                                        requestMethod = "GET"
                                        connectTimeout = 10000
                                        readTimeout = 10000
                                        setRequestProperty("apikey", BuildConfig.SUPABASE_ANON_KEY)
                                    }
                                    val code = connection.responseCode
                                    connection.disconnect()
                                    if (code in 200..299) "Connected (HTTP $code)" else "Reachable, HTTP $code"
                                } catch (error: Exception) {
                                    "Connection failed: ${error.message ?: "unknown error"}"
                                }
                            }
                            checking = false
                        }
                    }
                ) { Text(if (checking) "Testing" else "Test cloud") }
            }
            Text(
                "Connection test only. Sign-in and live business records are the next setup stage.",
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}
