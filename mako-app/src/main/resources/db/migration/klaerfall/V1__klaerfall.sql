create table klaerfall (
  id               uuid primary key,
  mandant_id       text not null,
  ursache          text not null,
  prioritaet       text not null check (prioritaet in ('NORMAL', 'HOCH')),
  bezug_art        text not null check (bezug_art in ('VORGANG', 'EINGANG', 'INTERCHANGE', 'NACHRICHT')),
  bezug_id         uuid not null,
  code             text,
  frist_um         timestamptz not null,
  quelle_ereignis  uuid not null unique,
  angelegt_um      timestamptz not null
);

create index klaerfall_bezug on klaerfall (mandant_id, bezug_art, bezug_id);

create table klaerfall_eintrag (
  mandant_id       text not null,
  klaerfall_id     uuid not null references klaerfall (id),
  nummer           int not null check (nummer > 0),
  art              text not null check (art in ('ANGELEGT', 'HINWEIS', 'STATUS')),
  status_neu       text check (status_neu in ('OFFEN', 'IN_BEARBEITUNG', 'ERLEDIGT')),
  begruendung      text,
  von              text not null,
  zeitpunkt        timestamptz not null,
  quelle_ereignis  uuid,
  primary key (klaerfall_id, nummer),
  unique (klaerfall_id, quelle_ereignis),
  check ((art = 'HINWEIS') = (status_neu is null))
);

create view klaerfall_stand as
select distinct on (k.id)
  k.id, k.mandant_id, k.ursache, k.prioritaet, k.bezug_art, k.bezug_id, k.code, k.frist_um,
  k.quelle_ereignis, k.angelegt_um, e.status_neu as status, e.zeitpunkt as stand_um
from klaerfall k
join klaerfall_eintrag e on e.klaerfall_id = k.id and e.status_neu is not null
order by k.id, e.nummer desc;

create table audit_log (
  id          bigint generated always as identity primary key,
  mandant_id  text not null,
  tabelle     text not null,
  schluessel  text not null,
  aktion      text not null,
  wer         text not null,
  zeitpunkt   timestamptz not null default now(),
  inhalt      jsonb not null
);

create function audit_eintragen() returns trigger
  language plpgsql set search_path = klaerfall, pg_temp as $$
declare
  zeile jsonb := to_jsonb(new);
begin
  insert into klaerfall.audit_log (mandant_id, tabelle, schluessel, aktion, wer, inhalt)
  values (
    new.mandant_id,
    tg_table_name,
    coalesce(zeile ->> 'id', (zeile ->> 'klaerfall_id') || '/' || (zeile ->> 'nummer')),
    tg_op,
    coalesce(nullif(current_setting('mako.benutzer', true), ''), 'system'),
    zeile);
  return new;
end
$$;

create trigger klaerfall_audit after insert on klaerfall
  for each row execute function audit_eintragen();

create trigger klaerfall_eintrag_audit after insert on klaerfall_eintrag
  for each row execute function audit_eintragen();
