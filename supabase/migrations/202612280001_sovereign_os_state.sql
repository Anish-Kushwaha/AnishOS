create table if not exists public.sovereign_state (
  user_id uuid primary key references auth.users(id) on delete cascade,
  state_json jsonb not null default '{}'::jsonb,
  updated_at timestamptz not null default now(),
  constraint sovereign_state_size_check check (octet_length(state_json::text) <= 262144)
);

alter table public.sovereign_state enable row level security;
revoke all on public.sovereign_state from anon;
grant select, insert, update, delete on public.sovereign_state to authenticated;

drop policy if exists "sovereign_state_select_own" on public.sovereign_state;
create policy "sovereign_state_select_own"
  on public.sovereign_state for select
  to authenticated
  using ((select auth.uid()) = user_id);

drop policy if exists "sovereign_state_insert_own" on public.sovereign_state;
create policy "sovereign_state_insert_own"
  on public.sovereign_state for insert
  to authenticated
  with check ((select auth.uid()) = user_id);

drop policy if exists "sovereign_state_update_own" on public.sovereign_state;
create policy "sovereign_state_update_own"
  on public.sovereign_state for update
  to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

drop policy if exists "sovereign_state_delete_own" on public.sovereign_state;
create policy "sovereign_state_delete_own"
  on public.sovereign_state for delete
  to authenticated
  using ((select auth.uid()) = user_id);
