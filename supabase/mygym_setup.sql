-- MyGym: copias de seguridad en la nube.
-- Ejecutar una vez en Supabase > SQL Editor. Nunca desactives RLS.
-- Es independiente de la tabla tracker_state de myAgenda: se pueden usar en el mismo proyecto
-- y con la misma cuenta (email/contraseña).

-- Una fila por usuario y día (la app conserva las 7 últimas).
create table if not exists public.mygym_backups (
  user_id    uuid        not null references auth.users(id) on delete cascade,
  day        date        not null,
  data       jsonb       not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, day)
);

alter table public.mygym_backups enable row level security;

-- Sin sesión (anon) no se puede tocar nada; con sesión, solo las filas propias.
revoke all on public.mygym_backups from anon;
grant select, insert, update, delete on public.mygym_backups to authenticated;

drop policy if exists "mygym read own"   on public.mygym_backups;
drop policy if exists "mygym insert own" on public.mygym_backups;
drop policy if exists "mygym update own" on public.mygym_backups;
drop policy if exists "mygym delete own" on public.mygym_backups;

create policy "mygym read own" on public.mygym_backups
  for select to authenticated
  using ((select auth.uid()) = user_id);

create policy "mygym insert own" on public.mygym_backups
  for insert to authenticated
  with check ((select auth.uid()) = user_id);

create policy "mygym update own" on public.mygym_backups
  for update to authenticated
  using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

create policy "mygym delete own" on public.mygym_backups
  for delete to authenticated
  using ((select auth.uid()) = user_id);

create or replace function public.touch_mygym_backups_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at = now();
  return new;
end $$;

drop trigger if exists mygym_backups_touch on public.mygym_backups;
create trigger mygym_backups_touch
  before update on public.mygym_backups
  for each row execute function public.touch_mygym_backups_updated_at();
