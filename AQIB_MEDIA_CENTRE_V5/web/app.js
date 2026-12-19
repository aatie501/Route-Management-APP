(() => {
  const cfg = window.AMC_CONFIG || {};
  const $ = (id) => document.getElementById(id);
  const status = $("status");
  const loginForm = $("login-form");
  const emailInput = $("email");
  const passwordInput = $("password");
  const loginButton = $("login-button");
  const sessionPanel = $("session-panel");
  const logoutButton = $("logout-button");
  const sessionEmail = $("session-email");
  const key = "amc_supabase_session_v1";

  const getSession = () => {
    try { return JSON.parse(sessionStorage.getItem(key) || "null"); } catch { return null; }
  };
  const setStatus = (message) => { status.textContent = message; };
  const showSession = () => {
    const session = getSession();
    loginForm.hidden = Boolean(session?.access_token);
    sessionPanel.hidden = !session?.access_token;
    if (session?.access_token) sessionEmail.textContent = session.user?.email || "Administrator";
  };
  const api = (path) => cfg.supabaseUrl.replace(/\/$/, "") + path;

  loginForm.addEventListener("submit", async (event) => {
    event.preventDefault();
    loginButton.disabled = true;
    setStatus("Signing in securely…");
    try {
      const response = await fetch(api("/auth/v1/token?grant_type=password"), {
        method: "POST",
        headers: { "Content-Type": "application/json", apikey: cfg.supabasePublishableKey },
        body: JSON.stringify({ email: emailInput.value.trim(), password: passwordInput.value })
      });
      const data = await response.json();
      if (!response.ok) throw new Error(data.msg || data.message || "Sign-in failed (HTTP " + response.status + ")");
      sessionStorage.setItem(key, JSON.stringify(data));
      passwordInput.value = "";
      setStatus("Signed in. Checking administrator database access…");
      const check = await fetch(api("/rest/v1/customers?select=id&limit=1"), {
        headers: { apikey: cfg.supabasePublishableKey, Authorization: "Bearer " + data.access_token }
      });
      if (!check.ok) throw new Error("Signed in, but database access failed (HTTP " + check.status + "). Check admin role and RLS policies.");
      setStatus("Administrator login and customer-table access verified.");
      showSession();
    } catch (error) {
      setStatus(error.message);
    } finally { loginButton.disabled = false; }
  });

  logoutButton.addEventListener("click", async () => {
    const session = getSession();
    try {
      if (session?.access_token) await fetch(api("/auth/v1/logout"), {
        method: "POST",
        headers: { apikey: cfg.supabasePublishableKey, Authorization: "Bearer " + session.access_token }
      });
    } catch (_) { /* Clear the local session even if offline. */ }
    sessionStorage.removeItem(key);
    setStatus("Signed out.");
    showSession();
  });

  if (!cfg.supabaseUrl || !cfg.supabasePublishableKey) {
    setStatus("Supabase configuration is missing.");
    loginButton.disabled = true;
  } else {
    showSession();
    setStatus("Sign in with your Supabase administrator account.");
  }
})();
