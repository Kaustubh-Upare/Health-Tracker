-- Run once in Supabase: SQL Editor > New query > paste > Run.
create table public.backups (
    user_id uuid not null default auth.uid() references auth.users on delete cascade,
    day date not null,
    data jsonb not null,
    primary key (user_id, day)
);

-- Row Level Security: each signed-in user can reach only their own rows.
alter table public.backups enable row level security;
create policy "own backups" on public.backups for all to authenticated
    using (auth.uid() = user_id) with check (auth.uid() = user_id);
grant select, insert, update, delete on public.backups to authenticated;

-- Keep the newest 30 daily copies.
create function public.trim_backups() returns trigger language plpgsql set search_path = '' as $$
begin
    delete from public.backups where user_id = new.user_id and day not in (
        select day from public.backups where user_id = new.user_id order by day desc limit 30
    );
    return null;
end $$;
create trigger trim_backups after insert on public.backups
    for each row execute function public.trim_backups();
