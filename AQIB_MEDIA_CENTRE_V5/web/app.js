(() => {
  const config = window.AMC_CONFIG || {};
  const connection = document.getElementById("connection");
  const status = document.getElementById("status");
  const button = document.getElementById("test-cloud");
  const ready = Boolean(config.supabaseUrl && config.supabasePublishableKey);

  if (!ready) {
    connection.textContent = "Not configured";
    status.textContent = "Supabase settings are missing. Check web/config.js.";
    button.disabled = true;
    return;
  }

  connection.textContent = "Configured";
  status.textContent = "Supabase settings loaded. Test the cloud endpoint before enabling business records.";

  button.addEventListener("click", async () => {
    button.disabled = true;
    status.textContent = "Testing Supabase connection…";
    try {
      const response = await fetch(config.supabaseUrl.replace(/\/$/, "") + "/auth/v1/health", {
        method: "GET",
        headers: { apikey: config.supabasePublishableKey }
      });
      if (!response.ok) throw new Error("HTTP " + response.status);
      status.textContent = "Supabase is reachable. Authentication and database permissions still need an end-to-end test.";
      connection.textContent = "Cloud reachable";
    } catch (error) {
      status.textContent = "Connection test failed: " + error.message;
      connection.textContent = "Connection error";
    } finally {
      button.disabled = false;
    }
  });
})();
