-- Initial V5 schema. Run in Supabase SQL editor.
create extension if not exists pgcrypto;

create table if not exists public.customers (
  id uuid primary key default gen_random_uuid(),
  full_name text not null,
  phone text,
  cnic text,
  address text,
  notes text,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.applications (
  id uuid primary key default gen_random_uuid(),
  customer_id uuid not null references public.customers(id) on delete restrict,
  application_no text unique,
  route_details text,
  status text not null default 'Submitted'
    check (status in ('Submitted','Under Process','Objection / Correction Required','Approved','Delivered','Rejected')),
  submitted_on date not null default current_date,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.application_status_history (
  id uuid primary key default gen_random_uuid(),
  application_id uuid not null references public.applications(id) on delete cascade,
  old_status text,
  new_status text not null,
  note text,
  changed_at timestamptz not null default now(),
  changed_by uuid references auth.users(id)
);

create table if not exists public.invoices (
  id uuid primary key default gen_random_uuid(),
  customer_id uuid not null references public.customers(id),
  application_id uuid references public.applications(id),
  invoice_no text unique not null,
  invoice_date date not null default current_date,
  total_amount numeric(12,2) not null default 0 check (total_amount >= 0),
  notes text,
  created_at timestamptz not null default now()
);

create table if not exists public.payments (
  id uuid primary key default gen_random_uuid(),
  invoice_id uuid not null references public.invoices(id),
  amount numeric(12,2) not null check (amount > 0),
  received_on date not null default current_date,
  method text default 'Cash',
  reference text,
  created_at timestamptz not null default now()
);

create table if not exists public.expenses (
  id uuid primary key default gen_random_uuid(),
  title text not null,
  category text,
  amount numeric(12,2) not null check (amount > 0),
  spent_on date not null default current_date,
  notes text,
  created_at timestamptz not null default now()
);

-- Single-admin policy: create the administrator in Supabase Auth, then set
-- app_metadata.role = 'admin' using a trusted server-side admin operation.
create or replace function public.is_admin()
returns boolean language sql stable security definer
set search_path = '' as $$
  select coalesce((auth.jwt() -> 'app_metadata' ->> 'role') = 'admin', false);
$$;

alter table public.customers enable row level security;
alter table public.applications enable row level security;
alter table public.application_status_history enable row level security;
alter table public.invoices enable row level security;
alter table public.payments enable row level security;
alter table public.expenses enable row level security;

do $$
declare t text;
begin
  foreach t in array array['customers','applications','application_status_history','invoices','payments','expenses']
  loop
    execute format('drop policy if exists admin_all on public.%I', t);
    execute format('create policy admin_all on public.%I for all to authenticated using (public.is_admin()) with check (public.is_admin())', t);
  end loop;
end $$;

grant usage on schema public to authenticated;
grant select, insert, update, delete on public.customers, public.applications,
 public.application_status_history, public.invoices, public.payments, public.expenses to authenticated;
