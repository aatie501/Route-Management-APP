package pk.aqibmediacentre

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { CustomerApp(getSharedPreferences("amc_session", Context.MODE_PRIVATE)) } }
    }
}

private data class Customer(val id:String, val name:String, val phone:String, val cnic:String, val address:String, val notes:String)
private data class PermitApplication(val id:String, val customerId:String, val applicationNo:String, val routeDetails:String, val status:String, val submittedOn:String)
private data class StatusEntry(val id:String, val applicationId:String, val oldStatus:String, val newStatus:String, val note:String, val changedAt:String)

private val applicationStatuses = listOf("Submitted", "Under Process", "Objection / Correction Required", "Approved", "Delivered", "Rejected")

private fun request(path:String, token:String, method:String="GET", body:JSONObject?=null):String {
    val c=(URL(BuildConfig.SUPABASE_URL.trimEnd('/')+path).openConnection() as HttpURLConnection).apply {
        requestMethod=method; connectTimeout=20000; readTimeout=20000
        setRequestProperty("apikey",BuildConfig.SUPABASE_ANON_KEY)
        setRequestProperty("Authorization","Bearer " + token)
        setRequestProperty("Content-Type","application/json")
        if(body!=null){doOutput=true;setRequestProperty("Prefer","return=representation")}
    }
    if(body!=null)c.outputStream.use{it.write(body.toString().toByteArray(Charsets.UTF_8))}
    val code=c.responseCode
    val text=(if(code in 200..299)c.inputStream else c.errorStream)?.bufferedReader()?.use{it.readText()}.orEmpty()
    c.disconnect()
    if(code !in 200..299) throw IllegalStateException("Database request failed (HTTP " + code + "): " + text)
    return text
}

private fun loadCustomers(token:String):List<Customer>{
    val a=JSONArray(request("/rest/v1/customers?select=id,full_name,phone,cnic,address,notes&order=created_at.desc",token))
    return (0 until a.length()).map{ i -> val o=a.getJSONObject(i); Customer(o.getString("id"),o.optString("full_name"),o.optString("phone"),o.optString("cnic"),o.optString("address"),o.optString("notes")) }
}
private fun saveCustomer(token:String,id:String?,name:String,phone:String,cnic:String,address:String,notes:String){
    val b=JSONObject().put("full_name",name.trim()).put("phone",phone.trim()).put("cnic",cnic.trim()).put("address",address.trim()).put("notes",notes.trim())
    val path=if(id==null)"/rest/v1/customers" else "/rest/v1/customers?id=eq." + id
    request(path,token,if(id==null)"POST" else "PATCH",b)
}
private fun deleteCustomer(token:String,id:String){request("/rest/v1/customers?id=eq." + id,token,"DELETE")}

private fun loadApplications(token:String):List<PermitApplication>{
    val a=JSONArray(request("/rest/v1/applications?select=id,customer_id,application_no,route_details,status,submitted_on,created_at&order=created_at.desc",token))
    return (0 until a.length()).map{ i -> val o=a.getJSONObject(i); PermitApplication(
        o.getString("id"), o.optString("customer_id"), o.optString("application_no"),
        o.optString("route_details"), o.optString("status","Submitted"), o.optString("submitted_on")
    ) }
}
private fun loadStatusHistory(token:String):List<StatusEntry>{
    val a=JSONArray(request("/rest/v1/application_status_history?select=id,application_id,old_status,new_status,note,changed_at&order=changed_at.desc",token))
    return (0 until a.length()).map{ i -> val o=a.getJSONObject(i); StatusEntry(
        o.getString("id"), o.optString("application_id"),
        if(o.isNull("old_status")) "Created" else o.optString("old_status"),
        o.optString("new_status"), o.optString("note"), o.optString("changed_at")
    ) }
}
private fun createApplication(token:String,customerId:String,number:String,route:String,date:String):String{
    val body=JSONObject().put("customer_id",customerId)
        .put("route_details",route.trim()).put("status","Submitted")
    if(number.trim().isBlank()) body.put("application_no",JSONObject.NULL) else body.put("application_no",number.trim())
    if(date.isNotBlank()) body.put("submitted_on",date)
    val result=JSONArray(request("/rest/v1/applications",token,"POST",body))
    if(result.length()==0) throw IllegalStateException("Application was saved but no record was returned.")
    val id=result.getJSONObject(0).getString("id")
    request("/rest/v1/application_status_history",token,"POST",
        JSONObject().put("application_id",id).put("old_status",JSONObject.NULL).put("new_status","Submitted").put("note","Application registered from Android app."))
    return id
}
private fun updateApplicationStatus(token:String,app:PermitApplication,newStatus:String){
    if(app.status==newStatus)return
    request("/rest/v1/applications?id=eq." + app.id,token,"PATCH",JSONObject().put("status",newStatus))
    request("/rest/v1/application_status_history",token,"POST",
        JSONObject().put("application_id",app.id).put("old_status",app.status).put("new_status",newStatus).put("note","Status updated from Android app."))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerApp(prefs:android.content.SharedPreferences){
    var token by remember{mutableStateOf(prefs.getString("access_token",null) ?: "")}
    var email by remember{mutableStateOf(prefs.getString("email","") ?: "")}
    var password by remember{mutableStateOf("")}
    var rows by remember{mutableStateOf(listOf<Customer>())}
    var applications by remember{mutableStateOf(listOf<PermitApplication>())}
    var history by remember{mutableStateOf(listOf<StatusEntry>())}
    var query by remember{mutableStateOf("")}
    var name by remember{mutableStateOf("")}; var phone by remember{mutableStateOf("")}
    var cnic by remember{mutableStateOf("")}; var address by remember{mutableStateOf("")}; var notes by remember{mutableStateOf("")}
    var editing by remember{mutableStateOf<String?>(null)}
    var selectedCustomerId by remember{mutableStateOf("")}
    var customerMenu by remember{mutableStateOf(false)}
    var applicationNumber by remember{mutableStateOf("")}
    var routeDetails by remember{mutableStateOf("")}
    var submittedOn by remember{mutableStateOf(java.time.LocalDate.now().toString())}
    var expandedHistoryId by remember{mutableStateOf("")}
    var message by remember{mutableStateOf("Sign in with your administrator account.")}
    var busy by remember{mutableStateOf(false)}
    val scope= rememberCoroutineScope()

    fun refresh(){
        scope.launch {
            busy=true
            try {
                val data=withContext(Dispatchers.IO){Triple(loadCustomers(token),loadApplications(token),loadStatusHistory(token))}
                rows=data.first; applications=data.second; history=data.third
                message=rows.size.toString()+" customer record(s) and "+applications.size.toString()+" application record(s) loaded from cloud."
            } catch(e:Exception){message=e.message ?: "Unable to load cloud records."}
            finally{busy=false}
        }
    }
    fun clearCustomerForm(){editing=null;name="";phone="";cnic="";address="";notes=""}
    fun refreshApplicationsOnly(){
        scope.launch {
            busy=true
            try {
                val data=withContext(Dispatchers.IO){Pair(loadApplications(token),loadStatusHistory(token))}
                applications=data.first;history=data.second
                message=applications.size.toString()+" application record(s) loaded from cloud."
            } catch(e:Exception){message=e.message ?: "Unable to load applications."}
            finally{busy=false}
        }
    }

    Scaffold(topBar={TopAppBar(title={Text("AQIB MEDIA CENTRE")},actions={
        if(token.isNotBlank()) TextButton(onClick={
            prefs.edit().clear().apply();token="";email="";rows=emptyList();applications=emptyList();history=emptyList();message="Signed out."
        }){Text("Sign out")}
    })}){padding->
        if(token.isBlank()){
            Column(Modifier.padding(padding).padding(24.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                Text("Administrator Login",style=MaterialTheme.typography.headlineSmall)
                OutlinedTextField(email,{email=it},label={Text("Email")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(password,{password=it},label={Text("Password")},modifier=Modifier.fillMaxWidth())
                Button(enabled=!busy&&email.isNotBlank()&&password.isNotBlank(),onClick={
                    busy=true
                    scope.launch {
                        try {
                            val result=withContext(Dispatchers.IO){
                                val c=(URL(BuildConfig.SUPABASE_URL.trimEnd('/')+"/auth/v1/token?grant_type=password").openConnection() as HttpURLConnection).apply{
                                    requestMethod="POST";doOutput=true;setRequestProperty("apikey",BuildConfig.SUPABASE_ANON_KEY);setRequestProperty("Content-Type","application/json")
                                }
                                c.outputStream.use{it.write(JSONObject().put("email",email.trim()).put("password",password).toString().toByteArray())}
                                val code=c.responseCode;val body=(if(code in 200..299)c.inputStream else c.errorStream).bufferedReader().use{it.readText()};c.disconnect()
                                if(code !in 200..299)throw Exception("Sign-in failed (HTTP " + code + "): " + body)
                                JSONObject(body)
                            }
                            token=result.getString("access_token");email=result.getJSONObject("user").optString("email",email)
                            prefs.edit().putString("access_token",token).putString("refresh_token",result.optString("refresh_token")).putString("email",email).apply()
                            password=""
                            refresh()
                        } catch(e:Exception){message=e.message ?: "Sign-in failed."}
                        finally{busy=false}
                    }
                }){Text("Sign in")}
                Text(message)
            }
        } else {
            Column(Modifier.padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)){
                Text("Customer Management",style=MaterialTheme.typography.headlineSmall)
                Text("Signed in as " + email,style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(query,{query=it},label={Text("Search name, phone or CNIC")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Text(if(editing==null)"Add customer" else "Edit customer",style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(name,{name=it},label={Text("Full name *")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(phone,{phone=it},label={Text("Phone")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(cnic,{cnic=it},label={Text("CNIC")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(address,{address=it},label={Text("Address")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(notes,{notes=it},label={Text("Notes")},modifier=Modifier.fillMaxWidth())
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(enabled=!busy&&name.isNotBlank(),onClick={
                        busy=true
                        scope.launch{try{withContext(Dispatchers.IO){saveCustomer(token,editing,name,phone,cnic,address,notes)};clearCustomerForm();refresh();message="Customer saved to cloud."}
                            catch(e:Exception){message=e.message ?: "Save failed."}finally{busy=false}}
                    }){Text(if(editing==null)"Save customer" else "Update")}
                    if(editing!=null) OutlinedButton(onClick={clearCustomerForm()}){Text("Cancel")}
                    OutlinedButton(enabled=!busy,onClick={refresh()}){Text("Refresh")}
                }
                Text(message,style=MaterialTheme.typography.bodySmall)
                rows.filter{listOf(it.name,it.phone,it.cnic).any{v->v.contains(query,true)}}.forEach{c->
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(c.name,style=MaterialTheme.typography.titleMedium)
                            Text(listOf(c.phone,c.cnic,c.address).filter{it.isNotBlank()}.joinToString(" • "))
                            if(c.notes.isNotBlank())Text(c.notes,style=MaterialTheme.typography.bodySmall)
                            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                TextButton(onClick={editing=c.id;name=c.name;phone=c.phone;cnic=c.cnic;address=c.address;notes=c.notes}){Text("Edit")}
                                TextButton(enabled=!busy,onClick={
                                    busy=true
                                    scope.launch{try{withContext(Dispatchers.IO){deleteCustomer(token,c.id)};refresh();message="Customer deleted."}
                                        catch(e:Exception){message=e.message ?: "Delete failed."}finally{busy=false}}
                                }){Text("Delete")}
                            }
                        }
                    }
                }

                HorizontalDivider()
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){
                    Text("Application Management",style=MaterialTheme.typography.headlineSmall)
                    TextButton(enabled=!busy,onClick={refreshApplicationsOnly()}){Text("Refresh")}
                }
                Text("Register route-permit applications and review their status history.")
                Text("New application",style=MaterialTheme.typography.titleMedium)
                Box {
                    OutlinedTextField(
                        value=rows.firstOrNull{it.id==selectedCustomerId}?.name ?: "",
                        onValueChange={},readOnly=true,label={Text("Customer *")},
                        placeholder={Text("Select customer")},modifier=Modifier.fillMaxWidth(),
                        trailingIcon={TextButton(onClick={customerMenu=true}){Text("Choose")}}
                    )
                    DropdownMenu(expanded=customerMenu,onDismissRequest={customerMenu=false}) {
                        rows.forEach{c->DropdownMenuItem(text={Text(c.name)},onClick={selectedCustomerId=c.id;customerMenu=false})}
                    }
                }
                OutlinedTextField(applicationNumber,{applicationNumber=it},label={Text("Application number")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                OutlinedTextField(routeDetails,{routeDetails=it},label={Text("Route / vehicle / permit details")},modifier=Modifier.fillMaxWidth(),minLines=2)
                OutlinedTextField(submittedOn,{submittedOn=it},label={Text("Submission date (YYYY-MM-DD)")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                Button(enabled=!busy&&selectedCustomerId.isNotBlank()&&routeDetails.isNotBlank(),onClick={
                    busy=true
                    scope.launch{
                        try{
                            withContext(Dispatchers.IO){createApplication(token,selectedCustomerId,applicationNumber,routeDetails,submittedOn)}
                            selectedCustomerId="";applicationNumber="";routeDetails="";submittedOn=java.time.LocalDate.now().toString()
                            val data=withContext(Dispatchers.IO){Pair(loadApplications(token),loadStatusHistory(token))}
                            applications=data.first;history=data.second
                            message="Application saved. Initial status history recorded."
                        }catch(e:Exception){message=e.message ?: "Application save failed."}
                        finally{busy=false}
                    }
                }){Text("Save application")}

                Text("Application records",style=MaterialTheme.typography.titleLarge)
                if(applications.isEmpty()) Text("No application records found in the cloud.")
                applications.forEach{app->
                    val customerName=rows.firstOrNull{it.id==app.customerId}?.name ?: "Unknown customer"
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
                            Text((app.applicationNo.ifBlank{"Route Permit"})+" — "+customerName,style=MaterialTheme.typography.titleMedium)
                            Text("Status: "+app.status+" • Submitted: "+app.submittedOn)
                            if(app.routeDetails.isNotBlank())Text(app.routeDetails)
                            var statusMenu by remember(app.id){mutableStateOf(false)}
                            var selectedStatus by remember(app.id,app.status){mutableStateOf(app.status)}
                            Box {
                                OutlinedButton(onClick={statusMenu=true}){Text(selectedStatus)}
                                DropdownMenu(expanded=statusMenu,onDismissRequest={statusMenu=false}){
                                    applicationStatuses.forEach{s->DropdownMenuItem(text={Text(s)},onClick={selectedStatus=s;statusMenu=false})}
                                }
                            }
                            Button(enabled=!busy&&selectedStatus!=app.status,onClick={
                                busy=true
                                scope.launch{
                                    try{
                                        withContext(Dispatchers.IO){updateApplicationStatus(token,app,selectedStatus)}
                                        val data=withContext(Dispatchers.IO){Pair(loadApplications(token),loadStatusHistory(token))}
                                        applications=data.first;history=data.second
                                        message="Application status updated and history saved."
                                    }catch(e:Exception){message=e.message ?: "Status update failed."}
                                    finally{busy=false}
                                }
                            }){Text("Update status")}
                            val entries=history.filter{it.applicationId==app.id}
                            OutlinedButton(onClick={expandedHistoryId=if(expandedHistoryId==app.id)"" else app.id}){
                                Text(if(expandedHistoryId==app.id)"Hide status history ("+entries.size+")" else "View status history ("+entries.size+")")
                            }
                            if(expandedHistoryId==app.id){
                                if(entries.isEmpty())Text("No status history entries found.")
                                entries.forEach{entry->
                                    Text(entry.oldStatus+" → "+entry.newStatus,style=MaterialTheme.typography.bodyMedium)
                                    Text(entry.changedAt.replace("T"," ").take(19)+(if(entry.note.isNotBlank())" — "+entry.note else ""),style=MaterialTheme.typography.bodySmall)
                                    HorizontalDivider()
                                }
                            }
                        }
                    }
                }
                Text(message,style=MaterialTheme.typography.bodySmall)
            }
            LaunchedEffect(token){refresh()}
        }
    }
}
