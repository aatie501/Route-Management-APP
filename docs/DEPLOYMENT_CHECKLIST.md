# Deployment checklist

- [ ] Create Supabase project and choose a secure database password.
- [ ] Run the initial SQL migration.
- [ ] Create one Auth user and assign `app_metadata.role=admin` using a trusted server-side method.
- [ ] Confirm anonymous users cannot read or write business tables.
- [ ] Add Supabase URL and anon key to Android local.properties (never commit it).
- [ ] Add public URL/key to web/config.js for the static frontend.
- [ ] Implement and test authenticated CRUD and payment calculations.
- [ ] Enable MFA for the administrator and configure database backups.
- [ ] Test Android/Windows sync, restore, and offline recovery before production use.
- [ ] Verify current government fee amounts before issuing invoices.
