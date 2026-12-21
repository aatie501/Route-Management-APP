package pk.aqibmediacentre

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { CustomerApp(getSharedPreferences("amc_session", Context.MODE_PRIVATE)) } }
    }
}

private data class Customer(val id:String, val name:String, val phone:String, val cnic:String, val address:String, val notes:String)
private fun request(path:String, token:String, method:String="GET", body:JSONObject?=null):String {
    val c=(URL(BuildConfig.SUPABASE_URL.trimEnd('/')+path).openConnection() as HttpURLConnection).apply {
        requestMethod=method; connectTimeout=20000; readTimeout=20000
        setRequestProperty("apikey",BuildConfig.SUPABASE_ANON_KEY)
        setRequestProperty("Authorization","Bearer $token")
        setRequestProperty("Content-Type","application/json")
        if(body!=null){doOutput=true;setRequestProperty("Prefer","return=representation")}
    }
    if(body!=null)c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
    val code=c.responseCode
    val text=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
    c.disconnect()
    if(code !in 200..299) throw IllegalStateException("Database request failed (HTTP $code): $text")
    return text
}
private fun loadCustomers(token:String):List<Customer>{
    val a=JSONArray(request("/rest/v1/customers?select=id,full_name,phone,cnic,address,notes&order=created_at.desc",token))
    return (0 until a.length()).map{ i -> val o=a.getJSONObject(i); Customer(o.getString("id"),o.optString("full_name"),o.optString("phone"),o.optString("cnic"),o.optString("address"),o.optString("notes")) }
}
private fun saveCustomer(token:String,id:String?,name:String,phone:String,cnic:String,address:String,notes:String){
    val b=JSONObject().put("full_name",name.trim()).put("phone",phone.trim()).put("cnic",cnic.trim()).put("address",address.trim()).put("notes",notes.trim())
    val path=if(id==null)"/rest/v1/customers" else "/rest/v1/customers?id=eq.$id"
    request(path,token,if(id==null)"POST" else "PATCH",b)
}
private fun deleteCustomer(token:String,id:String){request("/rest/v1/customers?id=eq.$id",token,"DELETE")}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerApp(prefs:android.content.SharedPreferences){
    var token by remember{mutableStateOf(prefs.getString("access_token",null) ?: "")}
    var email by remember{mutableStateOf(prefs.getString("email","") ?: "")}
    var password by remember{mutableStateOf("")}
    var rows by remember{mutableStateOf(listOf<Customer>())}
    var query by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}; var phone by remember{mutableStateOf("")}
    var cnic by remember{mutableStateOf("")}; var address by remember{mutableStateOf("")}; var notes by remember{mutableStateOf("")}
    var editing by remember{mutableStateOf<String?>(null)}
    var message by remember{mutableStateOf("Sign in with your administrator account.")}
    var busy by remember{mutableStateOf(false)}
    val scope= rememberCoroutineScope()
    fun refresh(){scope.launch{busy=true;try{rows=withContext(Dispatchers.IO){loadCustomers(token)};message="${rows.size} customer record(s) loaded from cloud."}catch(e:Exception){message=e.message?: "Unable to load customers."}finally{busy=false}}}
    fun clearForm(){editing=null;name="";phone="";cnic="";address="";notes=""}
    Scaffold(topBar={TopAppBar(title={Text("AQIB MEDIA CENTRE")},actions={if(token.isNotBlank())TextButton(onClick={prefs.edit().clear().apply();token="";email="";rows=emptyList();message="Signed out."}){Text("Sign out")}})}){padding->
        if(token.isBlank()){
            Column(Modifier.padding(padding).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("Administrator Login",style=MaterialTheme.typography.headlineSmall)
                OutlinedTextField(email,{email=it},label={Text("Email")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(password,{password=it},label={Text("Password")},modifier=Modifier.fillMaxWidth())
                Button(enabled=!busy&&email.isNotBlank()&&password.isNotBlank(),onClick={busy=true;scope.launch{try{val result=withContext(Dispatchers.IO){val c=(URL(BuildConfig.SUPABASE_URL.trimEnd('/')+"/auth/v1/token?grant_type=password").openConnection() as HttpURLConnection).apply{requestMethod="POST";doOutput=true;setRequestProperty("apikey",BuildConfig.SUPABASE_ANON_KEY);setRequestProperty("Content-Type","application/json")};c.outputStream.use{it.write(JSONObject().put("email",email.trim()).put("password",password).toString().toByteArray())};val code=c.responseCode;val body=(if(code in 200..299)c.inputStream else c.errorStream).bufferedReader().use{it.readText()};c.disconnect();if(code !in 200..299)throw Exception("Sign-in failed (HTTP $code): $body");JSONObject(body)};token=result.getString("access_token");email=result.getJSONObject("user").optString("email",email);prefs.edit().putString("access_token",token).putString("refresh_token",result.optString("refresh_token")).putString("email",email).apply();password="";refresh()}catch(e:Exception){message=e.message?: "Sign-in failed."}finally{busy=false}}}){Text("Sign in")}
                Text(message)
            }
        }else{
            Column(Modifier.padding(padding).padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text("Customer Management",style=MaterialTheme.typography.headlineSmall)
                Text("Signed in as $email",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(query,{query=it},label={Text("Search name, phone or CNIC")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Text(if(editing==null)"Add customer" else "Edit customer",style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(name,{name=it},label={Text("Full name *")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(phone,{phone=it},label={Text("Phone")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(cnic,{cnic=it},label={Text("CNIC")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(address,{address=it},label={Text("Address")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(notes,{notes=it},label={Text("Notes")},modifier=Modifier.fillMaxWidth())
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(enabled=!busy&&name.isNotBlank(),onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){saveCustomer(token,editing,name,phone,cnic,address,notes)};clearForm();refresh();message="Customer saved to cloud."}catch(e:Exception){message=e.message?: "Save failed."}finally{busy=false}}}){Text(if(editing==null)"Save customer" else "Update")}
                    if(editing!=null)OutlinedButton(onClick={ clearForm() }){Text("Cancel")}
                    OutlinedButton(enabled=!busy,onClick={ refresh() }){Text("Refresh")}
                }
                Text(message,style=MaterialTheme.typography.bodySmall)
                Divider()
                LazyColumn(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    items(rows.filter{listOf(it.name,it.phone,it.cnic).any{v->v.contains(query,true)}},key={it.id}){c->
                        Card(Modifier.fillMaxWidth()){
                            Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                                Text(c.name,style=MaterialTheme.typography.titleMedium)
                                Text(listOf(c.phone,c.cnic,c.address).filter{it.isNotBlank()}.joinToString(" • "))
                                if(c.notes.isNotBlank())Text(c.notes,style=MaterialTheme.typography.bodySmall)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                    TextButton(onClick={editing=c.id;name=c.name;phone=c.phone;cnic=c.cnic;address=c.address;notes=c.notes}){Text("Edit")}
                                    TextButton(onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){deleteCustomer(token,c.id)};refresh();message="Customer deleted."}catch(e:Exception){message=e.message?: "Delete failed."}finally{busy=false}}}){Text("Delete")}
                                }
                            }
                        }
                    }
                }
            }
            LaunchedEffect(token){ refresh() }
        }
    }
}
