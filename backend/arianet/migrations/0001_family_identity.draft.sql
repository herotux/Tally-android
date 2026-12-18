-- DRAFT ONLY: review in a disposable Arianet project before production.
-- Family identity, two-person membership and single-use invitations.
-- No financial tables are created here. Existing Tally localStorage data is untouched.

create table if not exists public.family_module_entitlements (
  user_id uuid primary key references auth.users(id) on delete cascade,
  status text not null check (status in ('trial', 'active', 'past_due', 'cancelled', 'expired')),
  expires_at timestamptz not null,
  updated_at timestamptz not null default now()
);

create table if not exists public.families (
  id uuid primary key default gen_random_uuid(),
  name text not null check (char_length(btrim(name)) between 1 and 60),
  created_by uuid not null references auth.users(id) on delete restrict,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.family_memberships (
  id uuid primary key default gen_random_uuid(),
  family_id uuid not null references public.families(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  role text not null check (role in ('owner', 'member')),
  status text not null default 'active' check (status in ('active', 'left')),
  joined_at timestamptz not null default now(),
  left_at timestamptz,
  unique (family_id, user_id),
  check ((status = 'active' and left_at is null) or (status = 'left' and left_at is not null))
);

create unique index if not exists family_one_active_household_per_user
  on public.family_memberships(user_id) where status = 'active';
create unique index if not exists family_one_active_owner
  on public.family_memberships(family_id) where status = 'active' and role = 'owner';

create table if not exists public.family_invitations (
  id uuid primary key default gen_random_uuid(),
  family_id uuid not null references public.families(id) on delete cascade,
  created_by uuid not null references auth.users(id) on delete restrict,
  invite_token uuid not null unique default gen_random_uuid(),
  created_at timestamptz not null default now(),
  expires_at timestamptz not null,
  accepted_by uuid references auth.users(id) on delete set null,
  accepted_at timestamptz,
  revoked_at timestamptz,
  check (expires_at > created_at),
  check ((accepted_by is null) = (accepted_at is null))
);

create unique index if not exists family_one_pending_invitation
  on public.family_invitations(family_id)
  where accepted_at is null and revoked_at is null;

-- SECURITY DEFINER helpers avoid recursive membership policies.
create or replace function public.family_is_member(p_family_id uuid)
returns boolean
language sql stable security definer
set search_path = pg_catalog, public, pg_temp
as $$
  select exists (
    select 1 from public.family_memberships m
    where m.family_id = p_family_id
      and m.user_id = auth.uid()
      and m.status = 'active'
  );
$$;

create or replace function public.family_is_owner(p_family_id uuid)
returns boolean
language sql stable security definer
set search_path = pg_catalog, public, pg_temp
as $$
  select exists (
    select 1 from public.family_memberships m
    where m.family_id = p_family_id
      and m.user_id = auth.uid()
      and m.role = 'owner'
      and m.status = 'active'
  );
$$;

create or replace function public.family_has_active_entitlement(p_user_id uuid)
returns boolean
language sql stable security definer
set search_path = pg_catalog, public, pg_temp
as $$
  select exists (
    select 1 from public.family_module_entitlements e
    where e.user_id = p_user_id
      and e.status in ('trial', 'active')
      and e.expires_at > now()
  );
$$;

-- Backstop for the two-member limit. The row lock serializes simultaneous joins.
create or replace function public.family_enforce_two_members()
returns trigger
language plpgsql security definer
set search_path = pg_catalog, public, pg_temp
as $$
declare
  v_creator uuid;
  v_count integer;
begin
  if new.status <> 'active' then
    return new;
  end if;

  select f.created_by into v_creator
  from public.families f
  where f.id = new.family_id
  for update;

  if v_creator is null then
    raise exception 'family_not_found';
  end if;

  if new.role = 'owner' and new.user_id <> v_creator then
    raise exception 'invalid_family_owner';
  end if;

  select count(*) into v_count
  from public.family_memberships m
  where m.family_id = new.family_id and m.status = 'active';

  if v_count >= 2 then
    raise exception 'family_member_limit_reached';
  end if;

  return new;
end;
$$;

drop trigger if exists family_members_two_person_limit on public.family_memberships;
create trigger family_members_two_person_limit
before insert or update of status, family_id on public.family_memberships
for each row execute function public.family_enforce_two_members();

-- Called by the signed-in owner. Entitlement is provisioned separately by a trusted operator/server.
create or replace function public.family_create(p_name text)
returns uuid
language plpgsql security definer
set search_path = pg_catalog, public, pg_temp
as $$
declare
  v_user uuid := auth.uid();
  v_family uuid;
begin
  if v_user is null then raise exception 'authentication_required'; end if;
  if not public.family_has_active_entitlement(v_user) then
    raise exception 'family_subscription_required';
  end if;
  if exists (
    select 1 from public.family_memberships
    where user_id = v_user and status = 'active'
  ) then
    raise exception 'already_in_a_family';
  end if;
  if p_name is null or char_length(btrim(p_name)) not between 1 and 60 then
    raise exception 'invalid_family_name';
  end if;

  insert into public.families(name, created_by)
  values (btrim(p_name), v_user)
  returning id into v_family;

  insert into public.family_memberships(family_id, user_id, role)
  values (v_family, v_user, 'owner');

  return v_family;
end;
$$;

-- Only the owner can issue an invite; the raw UUID is returned once for QR/deep-link creation.
create or replace function public.family_create_invitation(p_family_id uuid, p_ttl_hours integer default 48)
returns uuid
language plpgsql security definer
set search_path = pg_catalog, public, pg_temp
as $$
declare
  v_user uuid := auth.uid();
  v_token uuid;
  v_owner uuid;
  v_count integer;
begin
  if v_user is null then raise exception 'authentication_required'; end if;
  if not public.family_is_owner(p_family_id) then raise exception 'family_owner_required'; end if;

  select created_by into v_owner from public.families where id = p_family_id for update;
  if not public.family_has_active_entitlement(v_owner) then
    raise exception 'family_subscription_required';
  end if;

  select count(*) into v_count from public.family_memberships
  where family_id = p_family_id and status = 'active';
  if v_count >= 2 then raise exception 'family_member_limit_reached'; end if;

  update public.family_invitations
  set revoked_at = now()
  where family_id = p_family_id
    and accepted_at is null and revoked_at is null;

  insert into public.family_invitations(family_id, created_by, expires_at)
  values (p_family_id, v_user, now() + make_interval(hours => greatest(1, least(coalesce(p_ttl_hours, 48), 72))))
  returning invite_token into v_token;

  return v_token;
end;
$$;

-- The invite token is single-use. Locking both invitation and family prevents two concurrent acceptances
-- from exceeding the member limit. Repeating acceptance by the same user is idempotent.
create or replace function public.family_accept_invitation(p_invite_token uuid)
returns uuid
language plpgsql security definer
set search_path = pg_catalog, public, pg_temp
as $$
declare
  v_user uuid := auth.uid();
  v_inv public.family_invitations%rowtype;
  v_owner uuid;
  v_count integer;
begin
  if v_user is null then raise exception 'authentication_required'; end if;

  select * into v_inv
  from public.family_invitations
  where invite_token = p_invite_token
  for update;

  if not found then raise exception 'invalid_invitation'; end if;

  if v_inv.accepted_at is not null then
    if v_inv.accepted_by = v_user and public.family_is_member(v_inv.family_id) then
      return v_inv.family_id;
    end if;
    raise exception 'invitation_already_used';
  end if;

  if v_inv.revoked_at is not null or v_inv.expires_at <= now() then
    raise exception 'invitation_expired_or_revoked';
  end if;

  select created_by into v_owner
  from public.families where id = v_inv.family_id for update;

  if not public.family_has_active_entitlement(v_owner) then
    raise exception 'family_subscription_required';
  end if;

  if exists (
    select 1 from public.family_memberships
    where user_id = v_user and status = 'active'
  ) then
    raise exception 'already_in_a_family';
  end if;

  select count(*) into v_count from public.family_memberships
  where family_id = v_inv.family_id and status = 'active';
  if v_count >= 2 then raise exception 'family_member_limit_reached'; end if;

  insert into public.family_memberships(family_id, user_id, role)
  values (v_inv.family_id, v_user, 'member');

  update public.family_invitations
  set accepted_by = v_user, accepted_at = now()
  where id = v_inv.id;

  return v_inv.family_id;
end;
$$;

create or replace function public.family_revoke_invitation(p_family_id uuid)
returns boolean
language plpgsql security definer
set search_path = pg_catalog, public, pg_temp
as $$
begin
  if auth.uid() is null then raise exception 'authentication_required'; end if;
  if not public.family_is_owner(p_family_id) then raise exception 'family_owner_required'; end if;

  update public.family_invitations
  set revoked_at = now()
  where family_id = p_family_id
    and accepted_at is null and revoked_at is null;

  return found;
end;
$$;

alter table public.family_module_entitlements enable row level security;
alter table public.families enable row level security;
alter table public.family_memberships enable row level security;
alter table public.family_invitations enable row level security;

-- Members can read their own entitlement and the family/membership directory.
create policy family_entitlement_read_own on public.family_module_entitlements
  for select to authenticated using (user_id = auth.uid());

create policy family_read_for_members on public.families
  for select to authenticated using (public.family_is_member(id));

create policy family_members_read_for_members on public.family_memberships
  for select to authenticated using (public.family_is_member(family_id));

-- Invite tokens are secrets: only the owner may read the invitation row.
create policy family_invites_read_for_owner on public.family_invitations
  for select to authenticated using (public.family_is_owner(family_id));

-- The REST role needs SELECT grants in addition to passing RLS policies.
grant select on public.family_module_entitlements to authenticated;
grant select on public.families to authenticated;
grant select on public.family_memberships to authenticated;
grant select on public.family_invitations to authenticated;

-- All mutations go through the checked SECURITY DEFINER RPCs. No client table-write policies.
revoke insert, update, delete on public.family_module_entitlements from anon, authenticated;
revoke insert, update, delete on public.families from anon, authenticated;
revoke insert, update, delete on public.family_memberships from anon, authenticated;
revoke insert, update, delete on public.family_invitations from anon, authenticated;

revoke all on function public.family_is_member(uuid) from public;
revoke all on function public.family_is_owner(uuid) from public;
revoke all on function public.family_has_active_entitlement(uuid) from public;
revoke all on function public.family_enforce_two_members() from public;
revoke all on function public.family_create(text) from public;
revoke all on function public.family_create_invitation(uuid, integer) from public;
revoke all on function public.family_accept_invitation(uuid) from public;
revoke all on function public.family_revoke_invitation(uuid) from public;

grant execute on function public.family_is_member(uuid) to authenticated;
grant execute on function public.family_is_owner(uuid) to authenticated;
grant execute on function public.family_create(text) to authenticated;
grant execute on function public.family_create_invitation(uuid, integer) to authenticated;
grant execute on function public.family_accept_invitation(uuid) to authenticated;
grant execute on function public.family_revoke_invitation(uuid) to authenticated;

-- Provision family_module_entitlements only from the SQL console or a trusted server/Edge Function.
-- Never grant the client a write policy for this table. Expiry preserves read access to existing family data.
