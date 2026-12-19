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
    val sections = listOf("Dashboard", "Customers", "Applications", "Invoices", "Payments", "Expenses", "Reports", "Settings")
    Scaffold(topBar = { TopAppBar(title = { Text("AQIB MEDIA CENTRE") }) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp)) {
            Text("Route Management V5", style = MaterialTheme.typography.headlineSmall)
            Text("Native Android • Cloud-ready foundation", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(16.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Text("Choose a module", style = MaterialTheme.typography.titleMedium) }
                items(sections.size) { index ->
                    val name = sections[index]
                    OutlinedButton(onClick = { selected = name }, modifier = Modifier.fillMaxWidth()) { Text(name) }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Selected: $selected")
            Text("Connect your Supabase project to enable live shared records.")
        }
    }
}
