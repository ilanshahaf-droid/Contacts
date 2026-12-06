-- אנשי הקשר שלי — טבלאות לגרסת הווב (פרויקט Supabase "my budget", אותו פרויקט של סדר יום)
-- להריץ פעם אחת: Supabase ← SQL Editor ← New query ← להדביק ← Run

create table if not exists public.ct_contacts (
  user_id    uuid    not null default auth.uid() references auth.users on delete cascade,
  lookup     text    not null,
  name       text    not null default '',
  nickname   text    not null default '',
  phones     jsonb   not null default '[]',
  emails     jsonb   not null default '[]',
  starred    boolean not null default false,
  fav_index  int     not null default 9999,
  birthday   text    not null default '',
  tags       text[]  not null default '{}',
  note       text    not null default '',
  updated_at bigint  not null default 0,
  primary key (user_id, lookup)
);

create table if not exists public.ct_calls (
  user_id  uuid    not null default auth.uid() references auth.users on delete cascade,
  key      text    not null,
  number   text    not null default '',
  name     text    not null default '',
  lookup   text    not null default '',
  label    text    not null default '',
  type     int     not null default 0,
  at       bigint  not null default 0,
  duration int     not null default 0,
  note     text    not null default '',
  rec      boolean not null default false,
  primary key (user_id, key)
);
create index if not exists ct_calls_at on public.ct_calls (user_id, at desc);

create table if not exists public.ct_meta (
  user_id    uuid   not null default auth.uid() references auth.users on delete cascade,
  key        text   not null,
  value      jsonb  not null default 'null',
  updated_at bigint not null default 0,
  primary key (user_id, key)
);

-- changes made on the web, picked up by the phone
create table if not exists public.ct_actions (
  id         bigint generated always as identity primary key,
  user_id    uuid   not null default auth.uid() references auth.users on delete cascade,
  kind       text   not null,
  payload    jsonb  not null default '{}',
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint
);

alter table public.ct_contacts enable row level security;
alter table public.ct_calls    enable row level security;
alter table public.ct_meta     enable row level security;
alter table public.ct_actions  enable row level security;

drop policy if exists own on public.ct_contacts;
drop policy if exists own on public.ct_calls;
drop policy if exists own on public.ct_meta;
drop policy if exists own on public.ct_actions;
create policy own on public.ct_contacts for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on public.ct_calls    for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on public.ct_meta     for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
create policy own on public.ct_actions  for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- new tables need explicit Data API grants (Supabase change from Oct 30 2026)
grant select on public.ct_contacts, public.ct_calls, public.ct_meta, public.ct_actions to anon;
grant select, insert, update, delete on public.ct_contacts, public.ct_calls, public.ct_meta, public.ct_actions to authenticated, service_role;
