# AQIB MEDIA CENTRE — V5

Cross-device route-permit and business management system.

## Architecture
- Android: native Kotlin + Jetpack Compose.
- Windows: responsive installable PWA.
- Cloud: Supabase Postgres/Auth with Row Level Security.
- CI: GitHub Actions Android build.

**Important:** This repository contains source code only. Customer and financial data belong in the hosted database, not Git. Never commit Supabase `service_role` keys.

## Current scaffold
This is the V5 foundation, not a deployed production service. Supabase project URL/anon key, administrator account, database deployment, and end-to-end testing are still required.

## Setup
1. Create a Supabase project.
2. Run `supabase/migrations/0001_initial_schema.sql` in the Supabase SQL editor.
3. Create one administrator account in Supabase Auth.
4. Set the Android `SUPABASE_URL` and `SUPABASE_ANON_KEY` in `android/local.properties` (see `local.properties.example`).
5. Configure the same public URL/key in `web/config.js`.
6. Publish the `web/` directory to a static host over HTTPS (GitHub Pages is suitable).
7. Push this project to GitHub. The workflow builds a debug APK on pushes and manual runs.

## Fee rules included as initial business defaults
- NOC application: Rs. 650
- Route fee: Rs. 2,550
- Penalty: Rs. 300 per month
- Approval I: Rs. 1,500; Stamp 1: Rs. 600
- Approval II: Rs. 1,500; Stamp 2: Rs. 600
- Insurance: Rs. 600 (default on)
- Service charges: Rs. 2,000 (default on)
- Punjab 41-district permit: Rs. 11,200, or Rs. 3,200 + Rs. 200 per additional district
- ID reset: Rs. 3,000 (default on)

Confirm these amounts against current official rates before relying on invoices.

## Planned modules
Customers and history; applications and status timeline; fee calculator; invoices and receipts; partial collections; expenses; monthly cash/invoice reports; PDF statements; backup/restore; Android offline queue and sync.
