-- Only opaque wake signals go through Realtime. Fetch identity and call state with the session.
create function bhshai.ring_change() returns trigger language plpgsql set search_path='' as $$
declare
  who text;
  topic text;
begin
  if tg_op='DELETE' then who:=old.callee; else who:=new.callee; end if;
  for topic in select 'ring-'||encode(sha256(convert_to('call-v1|'||s.hash,'UTF8')),'hex')
    from bhshai.sessions s where s.owner=who and s.expires>extract(epoch from now())*1000
  loop
    perform realtime.send('{}'::jsonb,'refresh',topic,false);
  end loop;
  return null;
exception when others then
  -- A Realtime outage must not prevent answering or ending a call.
  raise warning 'Incoming call wake signal unavailable (%)',sqlstate;
  return null;
end;
$$;
revoke all on function bhshai.ring_change() from public;
create trigger ring_changes after insert or delete or update of answering on bhshai.voice_calls
for each row execute function bhshai.ring_change();

create table bhshai.push_devices (
  session_hash text primary key references bhshai.sessions(hash) on delete cascade,
  endpoint text unique not null
);
create table bhshai.push_config (
  id int primary key check(id=1),
  public_key text not null,
  private_key text not null
);
alter table bhshai.push_devices enable row level security;
alter table bhshai.push_config enable row level security;
revoke all on bhshai.push_config,bhshai.push_devices from public;
