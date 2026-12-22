package pk.aqibmediacentre

import android.content.Context
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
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

private data class InvoiceRecord(val id:String,val customerId:String,val invoiceNo:String,val date:String,val total:Double,val notes:String)
private data class PaymentRecord(val id:String,val invoiceId:String,val amount:Double,val date:String,val method:String,val reference:String)
private data class ExpenseRecord(val id:String,val title:String,val category:String,val amount:Double,val date:String,val notes:String)

private fun loadInvoices(token:String):List<InvoiceRecord>{
    val a=JSONArray(request("/rest/v1/invoices?select=id,customer_id,invoice_no,invoice_date,total_amount,notes&order=created_at.desc",token))
    return (0 until a.length()).map{i->val o=a.getJSONObject(i);InvoiceRecord(o.getString("id"),o.getString("customer_id"),o.optString("invoice_no"),o.optString("invoice_date"),o.optDouble("total_amount"),o.optString("notes"))}
}
private fun loadPayments(token:String):List<PaymentRecord>{
    val a=JSONArray(request("/rest/v1/payments?select=id,invoice_id,amount,received_on,method,reference&order=received_on.desc",token))
    return (0 until a.length()).map{i->val o=a.getJSONObject(i);PaymentRecord(o.getString("id"),o.getString("invoice_id"),o.optDouble("amount"),o.optString("received_on"),o.optString("method"),o.optString("reference"))}
}
private fun loadExpenses(token:String):List<ExpenseRecord>{
    val a=JSONArray(request("/rest/v1/expenses?select=id,title,category,amount,spent_on,notes&order=spent_on.desc",token))
    return (0 until a.length()).map{i->val o=a.getJSONObject(i);ExpenseRecord(o.getString("id"),o.optString("title"),o.optString("category"),o.optDouble("amount"),o.optString("spent_on"),o.optString("notes"))}
}
private fun createInvoice(token:String,customerId:String,number:String,date:String,total:Double,notes:String){
    val b=JSONObject().put("customer_id",customerId).put("invoice_no",number).put("total_amount",total).put("notes",notes)
    if(date.isNotBlank())b.put("invoice_date",date)
    request("/rest/v1/invoices",token,"POST",b)
}
private fun createPayment(token:String,invoiceId:String,amount:Double,date:String,method:String,reference:String){
    val b=JSONObject().put("invoice_id",invoiceId).put("amount",amount).put("method",method).put("reference",reference)
    if(date.isNotBlank())b.put("received_on",date)
    request("/rest/v1/payments",token,"POST",b)
}
private fun createExpense(token:String,title:String,category:String,amount:Double,date:String,notes:String){
    val b=JSONObject().put("title",title).put("category",category).put("amount",amount).put("notes",notes)
    if(date.isNotBlank())b.put("spent_on",date)
    request("/rest/v1/expenses",token,"POST",b)
}


private fun htmlEscape(value:String):String = value.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&#39;")
private fun printHtml(context:Context,title:String,body:String){
    val web=WebView(context)
    web.loadDataWithBaseURL(null,"<html><head><meta charset='utf-8'><style>body{font-family:sans-serif;padding:28px;color:#17283b}h1{margin-bottom:4px}table{width:100%;border-collapse:collapse;margin:16px 0}td,th{border:1px solid #ccd5de;padding:8px;text-align:left}th{background:#eef3f7}.muted{color:#607080}</style></head><body>$body</body></html>","text/html","UTF-8",null)
    web.postDelayed({
        val manager=context.getSystemService(Context.PRINT_SERVICE) as PrintManager
        manager.print(title,web.createPrintDocumentAdapter(title),PrintAttributes.Builder().setMediaSize(PrintAttributes.MediaSize.ISO_A4).setMinMargins(PrintAttributes.Margins.NO_MARGINS).build())
    },700)
}
private fun receiptHtml(payment:PaymentRecord,invoice:InvoiceRecord?,customer:Customer?,allPayments:List<PaymentRecord>):String{
    val received=allPayments.filter{it.invoiceId==payment.invoiceId}.sumOf{it.amount}
    val balance=((invoice?.total?:0.0)-received).coerceAtLeast(0.0)
    return "<h1>AQIB MEDIA CENTRE</h1><p class='muted'>PAYMENT RECEIPT</p><hr><p><b>Receipt reference:</b> ${htmlEscape(payment.reference.ifBlank{"PAY-"+payment.id.take(8)})}</p><p><b>Date:</b> ${htmlEscape(payment.date)}</p><p><b>Received from:</b> ${htmlEscape(customer?.name?: "Customer")}</p><p><b>Invoice:</b> ${htmlEscape(invoice?.invoiceNo?: "—")}</p><p><b>Payment method:</b> ${htmlEscape(payment.method)}</p><h2>Amount received: Rs. ${"%,.2f".format(payment.amount)}</h2><p>Invoice total: Rs. ${"%,.2f".format(invoice?.total?:0.0)}</p><p>Total received to date: Rs. ${"%,.2f".format(received)}</p><p>Remaining balance: Rs. ${"%,.2f".format(balance)}</p><p style='margin-top:65px'>Receiver signature: _______________________</p><p class='muted'>Computer-generated receipt.</p>"
}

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
    val context=androidx.compose.ui.platform.LocalContext.current
    var token by remember{mutableStateOf(prefs.getString("access_token",null) ?: "")}
    var email by remember{mutableStateOf(prefs.getString("email","") ?: "")}
    var password by remember{mutableStateOf("")}
    var rows by remember{mutableStateOf(listOf<Customer>())}
    var applications by remember{mutableStateOf(listOf<PermitApplication>())}
    var history by remember{mutableStateOf(listOf<StatusEntry>())}
    var invoices by remember{mutableStateOf(listOf<InvoiceRecord>())}
    var payments by remember{mutableStateOf(listOf<PaymentRecord>())}
    var expenses by remember{mutableStateOf(listOf<ExpenseRecord>())}
    var applicationSearch by remember{mutableStateOf("")}
    var invoiceSearch by remember{mutableStateOf("")}
    var customerLedgerId by remember{mutableStateOf("")}
    var customerLedgerMenu by remember{mutableStateOf(false)}
    var invoiceCustomerId by remember{mutableStateOf("")}
    var invoiceNumber by remember{mutableStateOf("AMC-"+System.currentTimeMillis().toString().takeLast(10))}
    var invoiceAmount by remember{mutableStateOf("")}
    var invoiceNotes by remember{mutableStateOf("")}
    var paymentInvoiceId by remember{mutableStateOf("")}
    var paymentAmount by remember{mutableStateOf("")}
    var paymentMethod by remember{mutableStateOf("Cash")}
    var paymentReference by remember{mutableStateOf("")}
    var expenseTitle by remember{mutableStateOf("")}
    var expenseCategory by remember{mutableStateOf("")}
    var expenseAmount by remember{mutableStateOf("")}
    var expenseNotes by remember{mutableStateOf("")}
    var feeNoc by remember{mutableStateOf("650")}
    var feeRoute by remember{mutableStateOf("2550")}
    var feePenaltyMonths by remember{mutableStateOf("0")}
    var feeStage1 by remember{mutableStateOf("2100")}
    var feeStage2 by remember{mutableStateOf("2100")}
    var feeInsurance by remember{mutableStateOf("600")}
    var feeService by remember{mutableStateOf("2000")}
    var feeDistricts by remember{mutableStateOf("41")}
    var feeIdReset by remember{mutableStateOf("3000")}
    var reportMonth by remember{mutableStateOf(java.time.LocalDate.now().toString().take(7))}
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
                invoices=withContext(Dispatchers.IO){loadInvoices(token)}
                payments=withContext(Dispatchers.IO){loadPayments(token)}
                expenses=withContext(Dispatchers.IO){loadExpenses(token)}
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
                OutlinedTextField(applicationSearch,{applicationSearch=it},label={Text("Search application, customer, phone, route or status")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                val matchingApplications=applications.filter{app->val customer=rows.firstOrNull{it.id==app.customerId};listOf(app.applicationNo,app.routeDetails,app.status,app.submittedOn,customer?.name,customer?.phone,customer?.cnic).any{it?.contains(applicationSearch,true)==true}}
                Text("${matchingApplications.size} of ${applications.size} application(s)")
                if(matchingApplications.isEmpty()) Text("No matching applications found.")
                matchingApplications.forEach{app->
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

                HorizontalDivider()
                Text("Financial Management",style=MaterialTheme.typography.headlineSmall)
                Text("Fee Calculator",style=MaterialTheme.typography.titleLarge)
                Text("Editable default estimates in PKR. Confirm official rates before billing.",style=MaterialTheme.typography.bodySmall)
                OutlinedTextField(feeNoc,{feeNoc=it},label={Text("NOC application (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeRoute,{feeRoute=it},label={Text("Route fee (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feePenaltyMonths,{feePenaltyMonths=it},label={Text("Penalty months (Rs. 300/month)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeStage1,{feeStage1=it},label={Text("Approval I + Stamp I (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeStage2,{feeStage2=it},label={Text("Approval II + Stamp II (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeInsurance,{feeInsurance=it},label={Text("Insurance (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeService,{feeService=it},label={Text("Service charges (Rs.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeDistricts,{feeDistricts=it},label={Text("Permit districts (41-district base Rs. 11,200)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(feeIdReset,{feeIdReset=it},label={Text("ID reset (Rs.)")},modifier=Modifier.fillMaxWidth())
                val districtCount=(feeDistricts.toIntOrNull()?:1).coerceAtLeast(1)
                val estimated=(feeNoc.toDoubleOrNull()?:0.0)+(feeRoute.toDoubleOrNull()?:0.0)+(feePenaltyMonths.toDoubleOrNull()?:0.0)*300+(feeStage1.toDoubleOrNull()?:0.0)+(feeStage2.toDoubleOrNull()?:0.0)+(feeInsurance.toDoubleOrNull()?:0.0)+(feeService.toDoubleOrNull()?:0.0)+(if(districtCount>=41)11200.0 else 3200.0+200.0*(districtCount-1))+(feeIdReset.toDoubleOrNull()?:0.0)
                Text("Estimated total: Rs. "+"%,.2f".format(estimated),style=MaterialTheme.typography.titleMedium)
                OutlinedButton(onClick={invoiceAmount="%.2f".format(estimated);invoiceNotes="Fee estimate calculated using editable fee components."}){Text("Use estimate in invoice")}

                HorizontalDivider()
                Text("Create Invoice",style=MaterialTheme.typography.titleLarge)
                var invoiceCustomerMenu by remember{mutableStateOf(false)}
                Box {
                    OutlinedTextField(rows.firstOrNull{it.id==invoiceCustomerId}?.name ?: "",{},readOnly=true,label={Text("Customer *")},modifier=Modifier.fillMaxWidth(),trailingIcon={TextButton(onClick={invoiceCustomerMenu=true}){Text("Choose")}})
                    DropdownMenu(expanded=invoiceCustomerMenu,onDismissRequest={invoiceCustomerMenu=false}){rows.forEach{customer->DropdownMenuItem(text={Text(customer.name)},onClick={invoiceCustomerId=customer.id;invoiceCustomerMenu=false})}}
                }
                OutlinedTextField(invoiceNumber,{invoiceNumber=it},label={Text("Invoice number")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(invoiceAmount,{invoiceAmount=it},label={Text("Total amount (PKR)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(invoiceNotes,{invoiceNotes=it},label={Text("Fee breakdown / notes")},modifier=Modifier.fillMaxWidth(),minLines=2)
                Button(enabled=!busy&&invoiceCustomerId.isNotBlank()&&(invoiceAmount.toDoubleOrNull()?:0.0)>0&&invoiceNumber.isNotBlank(),onClick={
                    busy=true
                    scope.launch{try{withContext(Dispatchers.IO){createInvoice(token,invoiceCustomerId,invoiceNumber,java.time.LocalDate.now().toString(),invoiceAmount.toDouble(),invoiceNotes)}
                        invoices=withContext(Dispatchers.IO){loadInvoices(token)};payments=withContext(Dispatchers.IO){loadPayments(token)}
                        invoiceCustomerId="";invoiceNumber="AMC-"+System.currentTimeMillis().toString().takeLast(10);invoiceAmount="";invoiceNotes=""
                        message="Invoice created and saved to cloud."
                    }catch(e:Exception){message=e.message ?: "Invoice save failed."}finally{busy=false}}
                }){Text("Save invoice")}

                HorizontalDivider()
                Text("Receive Payment",style=MaterialTheme.typography.titleLarge)
                var paymentMenu by remember{mutableStateOf(false)}
                val balances=invoices.associate{inv->inv.id to (inv.total-payments.filter{it.invoiceId==inv.id}.sumOf{it.amount})}
                Box {
                    val selectedInv=invoices.firstOrNull{it.id==paymentInvoiceId}
                    OutlinedTextField(selectedInv?.invoiceNo ?: "",{},readOnly=true,label={Text("Outstanding invoice *")},modifier=Modifier.fillMaxWidth(),trailingIcon={TextButton(onClick={paymentMenu=true}){Text("Choose")}})
                    DropdownMenu(expanded=paymentMenu,onDismissRequest={paymentMenu=false}){invoices.filter{(balances[it.id]?:0.0)>0.009}.forEach{inv->DropdownMenuItem(text={Text(inv.invoiceNo+" — Rs. "+ "%.2f".format(balances[inv.id]))},onClick={paymentInvoiceId=inv.id;paymentMenu=false})}}
                }
                OutlinedTextField(paymentAmount,{paymentAmount=it},label={Text("Amount received (PKR)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(paymentMethod,{paymentMethod=it},label={Text("Method (Cash / Bank / etc.)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(paymentReference,{paymentReference=it},label={Text("Reference / receipt note")},modifier=Modifier.fillMaxWidth())
                val selectedBalance=balances[paymentInvoiceId]?:0.0
                Button(enabled=!busy&&paymentInvoiceId.isNotBlank()&&(paymentAmount.toDoubleOrNull()?:0.0)>0&&(paymentAmount.toDoubleOrNull()?:0.0)<=selectedBalance+0.001,onClick={
                    busy=true
                    scope.launch{try{withContext(Dispatchers.IO){createPayment(token,paymentInvoiceId,paymentAmount.toDouble(),java.time.LocalDate.now().toString(),paymentMethod,paymentReference)}
                        payments=withContext(Dispatchers.IO){loadPayments(token)};paymentAmount="";paymentReference="";message="Payment recorded successfully."
                    }catch(e:Exception){message=e.message ?: "Payment save failed."}finally{busy=false}}
                }){Text("Record payment")}
                if(paymentInvoiceId.isNotBlank())Text("Outstanding balance: Rs. "+"%,.2f".format(selectedBalance))

                HorizontalDivider()
                Text("Record Expense",style=MaterialTheme.typography.titleLarge)
                OutlinedTextField(expenseTitle,{expenseTitle=it},label={Text("Expense title *")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(expenseCategory,{expenseCategory=it},label={Text("Category")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(expenseAmount,{expenseAmount=it},label={Text("Amount (PKR)")},modifier=Modifier.fillMaxWidth())
                OutlinedTextField(expenseNotes,{expenseNotes=it},label={Text("Notes")},modifier=Modifier.fillMaxWidth())
                Button(enabled=!busy&&expenseTitle.isNotBlank()&&(expenseAmount.toDoubleOrNull()?:0.0)>0,onClick={
                    busy=true
                    scope.launch{try{withContext(Dispatchers.IO){createExpense(token,expenseTitle,expenseCategory,expenseAmount.toDouble(),java.time.LocalDate.now().toString(),expenseNotes)}
                        expenses=withContext(Dispatchers.IO){loadExpenses(token)};expenseTitle="";expenseCategory="";expenseAmount="";expenseNotes="";message="Expense saved."
                    }catch(e:Exception){message=e.message ?: "Expense save failed."}finally{busy=false}}
                }){Text("Save expense")}

                HorizontalDivider()
                Text("Financial Overview",style=MaterialTheme.typography.titleLarge)
                val totalInvoiced=invoices.sumOf{it.total}
                val totalCollected=payments.sumOf{it.amount}
                val totalExpenses=expenses.sumOf{it.amount}
                val totalOutstanding=(invoices.sumOf{it.total-payments.filter{p->p.invoiceId==it.id}.sumOf{p->p.amount}}).coerceAtLeast(0.0)
                Text("Invoiced: Rs. "+"%,.2f".format(totalInvoiced))
                Text("Collected: Rs. "+"%,.2f".format(totalCollected))
                Text("Outstanding: Rs. "+"%,.2f".format(totalOutstanding))
                Text("Expenses: Rs. "+"%,.2f".format(totalExpenses))
                Text("Net cash: Rs. "+"%,.2f".format(totalCollected-totalExpenses))
                HorizontalDivider()
                Text("Overdue Payment Follow-up",style=MaterialTheme.typography.titleLarge)
                Text("Outstanding invoices more than 30 days past their invoice date.",style=MaterialTheme.typography.bodySmall)
                val overdueInvoices=invoices.filter{inv->
                    val paid=payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}
                    val age=runCatching{java.time.LocalDate.parse(inv.date).isBefore(java.time.LocalDate.now().minusDays(30))}.getOrDefault(false)
                    age && inv.total-paid>0.009
                }
                Text(overdueInvoices.size.toString()+" overdue invoice(s)")
                if(overdueInvoices.isEmpty())Text("No overdue invoices.")
                overdueInvoices.forEach{inv->
                    val cust=rows.firstOrNull{it.id==inv.customerId}
                    val paid=payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}
                    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp)){Text(inv.invoiceNo+" — "+(cust?.name?: "Customer"),style=MaterialTheme.typography.titleMedium);Text("Phone: "+(cust?.phone?: "Not provided")+" • Date: "+inv.date);Text("Outstanding: Rs. "+"%,.2f".format((inv.total-paid).coerceAtLeast(0.0))) }}
                }
                HorizontalDivider()
                Text("Customer Financial History",style=MaterialTheme.typography.titleLarge)
                Box {
                    OutlinedTextField(rows.firstOrNull{it.id==customerLedgerId}?.name?: "",{},readOnly=true,label={Text("Select customer")},modifier=Modifier.fillMaxWidth(),trailingIcon={TextButton(onClick={customerLedgerMenu=true}){Text("Choose")}})
                    DropdownMenu(expanded=customerLedgerMenu,onDismissRequest={customerLedgerMenu=false}){rows.forEach{cust->DropdownMenuItem(text={Text(cust.name)},onClick={customerLedgerId=cust.id;customerLedgerMenu=false})}}
                }
                if(customerLedgerId.isBlank())Text("Select a customer to view invoices, payments and outstanding balances.")
                else {
                    val customerInvoices=invoices.filter{it.customerId==customerLedgerId}
                    if(customerInvoices.isEmpty())Text("No invoices found for this customer.")\n                    OutlinedButton(onClick={\n                        val customer=rows.firstOrNull{it.id==customerLedgerId}\n                        val billed=customerInvoices.sumOf{it.total}\n                        val received=customerInvoices.sumOf{inv->payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}}\n                        val outstanding=customerInvoices.sumOf{inv->(inv.total-payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}).coerceAtLeast(0.0)}\n                        val rowsHtml=customerInvoices.joinToString(""){inv->val paid=payments.filter{it.invoiceId==inv.id}.sumOf{it.amount};"<tr><td>${htmlEscape(inv.invoiceNo)}</td><td>${htmlEscape(inv.date)}</td><td>Rs. ${"%,.2f".format(inv.total)}</td><td>Rs. ${"%,.2f".format(paid)}</td><td>Rs. ${"%,.2f".format((inv.total-paid).coerceAtLeast(0.0))}</td></tr>"}\n                        val body="<h1>AQIB MEDIA CENTRE</h1><h2>CUSTOMER ACCOUNT STATEMENT</h2><p><b>Customer:</b> ${htmlEscape(customer?.name?: "Customer")}<br><b>Phone:</b> ${htmlEscape(customer?.phone?: "—")}<br><b>CNIC:</b> ${htmlEscape(customer?.cnic?: "—")}</p><table><tr><th>Invoice</th><th>Date</th><th>Total</th><th>Paid</th><th>Balance</th></tr>$rowsHtml</table><h3>Total invoiced: Rs. ${"%,.2f".format(billed)}</h3><h3>Total received: Rs. ${"%,.2f".format(received)}</h3><h2>Outstanding: Rs. ${"%,.2f".format(outstanding)}</h2>"\n                        printHtml(context,"Customer account statement",body)\n                    }){Text("Print customer statement / PDF")}
                    customerInvoices.forEach{inv->
                        val paid=payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}
                        Card(Modifier.fillMaxWidth()){Column(Modifier.padding(10.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){Text(inv.invoiceNo+" • "+inv.date,style=MaterialTheme.typography.titleMedium);Text("Invoice: Rs. "+"%,.2f".format(inv.total)+" • Paid: Rs. "+"%,.2f".format(paid)+" • Balance: Rs. "+"%,.2f".format((inv.total-paid).coerceAtLeast(0.0)));payments.filter{it.invoiceId==inv.id}.forEach{p->Text("Payment: "+p.date+" • Rs. "+"%,.2f".format(p.amount)+" • "+p.method+(if(p.reference.isNotBlank())" • "+p.reference else ""),style=MaterialTheme.typography.bodySmall)}}}
                    }
                }
                Text("Invoices",style=MaterialTheme.typography.titleMedium)
                OutlinedTextField(invoiceSearch,{invoiceSearch=it},label={Text("Search invoice number or customer")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                val matchingInvoices=invoices.filter{inv->val customer=rows.firstOrNull{it.id==inv.customerId};listOf(inv.invoiceNo,inv.notes,customer?.name,customer?.phone,customer?.cnic).any{it?.contains(invoiceSearch,true)==true}}
                if(matchingInvoices.isEmpty())Text("No matching invoices.")
                matchingInvoices.forEach{inv->
                    val customerName=rows.firstOrNull{it.id==inv.customerId}?.name ?: "Unknown customer"
                    val paid=payments.filter{it.invoiceId==inv.id}.sumOf{it.amount}
                    Card(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){Text(inv.invoiceNo+" — "+customerName,style=MaterialTheme.typography.titleMedium);Text("Date: "+inv.date+" • Total: Rs. "+"%,.2f".format(inv.total)+" • Paid: Rs. "+"%,.2f".format(paid)+" • Balance: Rs. "+"%,.2f".format((inv.total-paid).coerceAtLeast(0.0)));if(inv.notes.isNotBlank())Text(inv.notes,style=MaterialTheme.typography.bodySmall);OutlinedButton(onClick={val customer=rows.firstOrNull{it.id==inv.customerId};val body="<h1>AQIB MEDIA CENTRE</h1><p class='muted'>ROUTE PERMIT & APPLICATION SERVICES</p><h2>APPLICATION INVOICE</h2><hr><p><b>Invoice No:</b> "+htmlEscape(inv.invoiceNo)+" &nbsp;&nbsp; <b>Date:</b> "+htmlEscape(inv.date)+"</p><h3>Bill To</h3><p><b>"+htmlEscape(customer?.name?: "Customer")+"</b><br>Phone: "+htmlEscape(customer?.phone?: "—")+"<br>CNIC: "+htmlEscape(customer?.cnic?: "—")+"<br>Address: "+htmlEscape(customer?.address?: "—")+"</p><table><tr><th>Description</th><th>Amount (PKR)</th></tr><tr><td>"+htmlEscape(inv.notes.ifBlank{"Application / route permit services"})+"</td><td>Rs. "+"%,.2f".format(inv.total)+"</td></tr><tr><th>Total invoice</th><th>Rs. "+"%,.2f".format(inv.total)+"</th></tr><tr><td>Paid to date</td><td>Rs. "+"%,.2f".format(paid)+"</td></tr><tr><th>Balance due</th><th>Rs. "+"%,.2f".format((inv.total-paid).coerceAtLeast(0.0))+"</th></tr></table><p style='margin-top:65px'>Customer signature: _____________________ &nbsp;&nbsp; Authorized signature: _____________________</p>";printHtml(context,"Application invoice "+inv.invoiceNo,body)}){Text("Print application invoice")}}}
                }
                Text("Expenses",style=MaterialTheme.typography.titleMedium)
                expenses.take(20).forEach{exp->Text(exp.title+" • "+exp.date+" • Rs. "+"%,.2f".format(exp.amount));if(exp.notes.isNotBlank())Text(exp.notes,style=MaterialTheme.typography.bodySmall)}
                OutlinedButton(enabled=!busy,onClick={
                    busy=true
                    scope.launch{try{val f=withContext(Dispatchers.IO){Triple(loadInvoices(token),loadPayments(token),loadExpenses(token))};invoices=f.first;payments=f.second;expenses=f.third;message="Financial records refreshed."}catch(e:Exception){message=e.message ?: "Refresh failed."}finally{busy=false}}
                }){Text("Refresh financial records")}

                HorizontalDivider()
                Text("Payment History & Receipts",style=MaterialTheme.typography.titleLarge)
                if(payments.isEmpty())Text("No payments recorded yet.")
                payments.take(50).forEach{payment->
                    val inv=invoices.firstOrNull{it.id==payment.invoiceId}
                    val cust=rows.firstOrNull{it.id==inv?.customerId}
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text((cust?.name?: "Customer")+" — "+(inv?.invoiceNo?: "Invoice"),style=MaterialTheme.typography.titleMedium)
                            Text(payment.date+" • Rs. "+"%,.2f".format(payment.amount)+" • "+payment.method)
                            OutlinedButton(onClick={printHtml(context,"Payment receipt",receiptHtml(payment,inv,cust,payments))}){Text("Print / Save receipt as PDF")}
                        }
                    }
                }

                HorizontalDivider()
                Text("Monthly Statements & Reports",style=MaterialTheme.typography.titleLarge)
                OutlinedTextField(reportMonth,{reportMonth=it},label={Text("Statement month (YYYY-MM)")},modifier=Modifier.fillMaxWidth(),singleLine=true)
                val validMonth=reportMonth.matches(Regex("\\d{4}-(0[1-9]|1[0-2])"))
                val monthlyInvoices=if(validMonth)invoices.filter{it.date.startsWith(reportMonth)}else emptyList()
                val monthlyPayments=if(validMonth)payments.filter{it.date.startsWith(reportMonth)}else emptyList()
                val monthlyExpenses=if(validMonth)expenses.filter{it.date.startsWith(reportMonth)}else emptyList()
                val monthBilled=monthlyInvoices.sumOf{it.total}
                val monthCollected=monthlyPayments.sumOf{it.amount}
                val monthSpent=monthlyExpenses.sumOf{it.amount}
                Text(if(validMonth)"Monthly totals for "+reportMonth else "Enter a valid month as YYYY-MM.")
                Text("Invoiced: Rs. "+"%,.2f".format(monthBilled))
                Text("Collected: Rs. "+"%,.2f".format(monthCollected))
                Text("Expenses: Rs. "+"%,.2f".format(monthSpent))
                Text("Net cash: Rs. "+"%,.2f".format(monthCollected-monthSpent),style=MaterialTheme.typography.titleMedium)
                Text("Monthly collection and expense comparison",style=MaterialTheme.typography.titleMedium)
                val scale=maxOf(1.0,monthCollected,monthSpent)
                Text("Collected  "+"█".repeat((monthCollected/scale*20).toInt())+"  "+ "%.0f%%".format(monthCollected/scale*100))
                Text("Expenses   "+"█".repeat((monthSpent/scale*20).toInt())+"  "+ "%.0f%%".format(monthSpent/scale*100))
                val reportYear=if(validMonth)reportMonth.take(4) else java.time.LocalDate.now().year.toString()
                val previousYear=(reportYear.toInt()-1).toString()
                fun yearCollected(y:String)=payments.filter{it.date.startsWith(y)}.sumOf{it.amount}
                fun yearExpenses(y:String)=expenses.filter{it.date.startsWith(y)}.sumOf{it.amount}
                Text("Year-to-year comparison",style=MaterialTheme.typography.titleMedium)
                Text("$reportYear: collected Rs. "+"%,.2f".format(yearCollected(reportYear))+" • expenses Rs. "+"%,.2f".format(yearExpenses(reportYear))+" • net Rs. "+"%,.2f".format(yearCollected(reportYear)-yearExpenses(reportYear)))
                Text("$previousYear: collected Rs. "+"%,.2f".format(yearCollected(previousYear))+" • expenses Rs. "+"%,.2f".format(yearExpenses(previousYear))+" • net Rs. "+"%,.2f".format(yearCollected(previousYear)-yearExpenses(previousYear)))
                OutlinedButton(enabled=validMonth,onClick={
                    val invRows=monthlyInvoices.joinToString(""){ "<tr><td>${htmlEscape(it.date)}</td><td>${htmlEscape(it.invoiceNo)}</td><td>Rs. ${"%,.2f".format(it.total)}</td></tr>" }
                    val payRows=monthlyPayments.joinToString(""){ "<tr><td>${htmlEscape(it.date)}</td><td>${htmlEscape(it.reference.ifBlank{it.method})}</td><td>Rs. ${"%,.2f".format(it.amount)}</td></tr>" }
                    val expRows=monthlyExpenses.joinToString(""){ "<tr><td>${htmlEscape(it.date)}</td><td>${htmlEscape(it.title)}</td><td>Rs. ${"%,.2f".format(it.amount)}</td></tr>" }
                    val body="<h1>AQIB MEDIA CENTRE</h1><h2>${htmlEscape(reportMonth)} Financial Statement</h2><p>Invoiced: Rs. ${"%,.2f".format(monthBilled)} | Collected: Rs. ${"%,.2f".format(monthCollected)} | Expenses: Rs. ${"%,.2f".format(monthSpent)} | Net cash: Rs. ${"%,.2f".format(monthCollected-monthSpent)}</p><h3>Invoices</h3><table><tr><th>Date</th><th>Invoice</th><th>Amount</th></tr>$invRows</table><h3>Payments</h3><table><tr><th>Date</th><th>Reference</th><th>Amount</th></tr>$payRows</table><h3>Expenses</h3><table><tr><th>Date</th><th>Expense</th><th>Amount</th></tr>$expRows</table>"
                    printHtml(context,"Monthly financial statement",body)
                }){Text("Print / Save monthly statement as PDF")}
                Text(message,style=MaterialTheme.typography.bodySmall)
            }
            LaunchedEffect(token){refresh()}
        }
    }
}
