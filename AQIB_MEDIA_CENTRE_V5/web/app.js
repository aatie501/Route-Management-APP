(() => {
 const c = window.AMC_CONFIG || {};
 const ready = Boolean(c.supabaseUrl && c.supabaseAnonKey);
 document.getElementById("connection").textContent = ready ? "Cloud settings supplied" : "Not configured";
 document.getElementById("status").textContent = ready
   ? "Credentials are present. Add the authenticated data layer and test RLS before entering real records."
   : "This starter interface is not yet connected to live business data.";
})();
