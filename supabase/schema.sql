-- PhotoQR: Supabase SQL Editor vich poori file ik vaar run karo.

create table if not exists public.events (
  id uuid primary key default gen_random_uuid(),
  owner uuid not null default auth.uid() references auth.users(id) on delete cascade,
  name text not null check (char_length(name) between 1 and 120),
  code text not null unique default replace(gen_random_uuid()::text, '-', ''),
  created_at timestamptz not null default now()
);

create table if not exists public.photos (
  id uuid primary key default gen_random_uuid(),
  event_id uuid not null references public.events(id) on delete cascade,
  path text not null unique,
  created_at timestamptz not null default now()
);
create index if not exists photos_event_idx on public.photos (event_id, created_at desc);

alter table public.events enable row level security;
alter table public.photos enable row level security;

drop policy if exists events_owner on public.events;
create policy events_owner on public.events for all to authenticated
  using (owner = auth.uid()) with check (owner = auth.uid());

drop policy if exists photos_owner on public.photos;
create policy photos_owner on public.photos for all to authenticated
  using (exists (select 1 from public.events e where e.id = event_id and e.owner = auth.uid()))
  with check (
    exists (select 1 from public.events e
            where e.id = event_id and e.owner = auth.uid()
              and path like auth.uid()::text || '/' || e.code || '/%')
  );

-- Client (bina login) sirf QR wale code naal apna event dekh sakda hai.
create or replace function public.get_gallery(p_code text)
returns json language sql stable security definer set search_path = public as $$
  select json_build_object(
    'name', e.name,
    'photos', coalesce((select json_agg(p.path order by p.created_at desc)
                        from photos p where p.event_id = e.id), '[]'::json))
  from events e where e.code = p_code;
$$;
revoke all on function public.get_gallery(text) from public;
grant execute on function public.get_gallery(text) to anon, authenticated;

grant select, insert, update, delete on public.events, public.photos to authenticated;

-- Storage: photo da link public hai, par link vich lamba random code hunda hai.
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('photos', 'photos', true, 31457280, array['image/jpeg'])
on conflict (id) do nothing;

drop policy if exists photoqr_insert on storage.objects;
create policy photoqr_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'photos' and (storage.foldername(name))[1] = auth.uid()::text);

drop policy if exists photoqr_select on storage.objects;
create policy photoqr_select on storage.objects for select to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = auth.uid()::text);

drop policy if exists photoqr_delete on storage.objects;
create policy photoqr_delete on storage.objects for delete to authenticated
  using (bucket_id = 'photos' and (storage.foldername(name))[1] = auth.uid()::text);
