create table zeitreihe (
  id           bigint generated always as identity primary key,
  mandant_id   text not null check (mandant_id ~ '^[0-9]{13}$'),
  art          text not null check (art in ('LASTGANG', 'ZAEHLERSTAND', 'ENERGIEMENGE')),
  meldepunkt   text not null check (length(meldepunkt) in (11, 33)),
  obis         text not null,
  geraet       text not null default '',
  einheit      text not null,
  angelegt_um  timestamptz not null,
  unique (mandant_id, art, meldepunkt, obis, geraet)
);

create table lieferung (
  id                  bigint generated always as identity primary key,
  mandant_id          text not null check (mandant_id ~ '^[0-9]{13}$'),
  nachricht_id        uuid not null,
  interchange_id      uuid not null,
  pruefidentifikator  text not null,
  absender            text not null,
  dokumentennummer    text not null,
  meldepunkt          text,
  version             timestamptz not null,
  art                 text not null check (art in ('LASTGANG', 'ZAEHLERSTAND', 'ENERGIEMENGE', 'STORNO')),
  status              text not null check (status in ('IMPORTIERT', 'ABGEWIESEN', 'STORNIERT')),
  grund               text,
  storniert_durch     bigint references lieferung (id),
  inhalt_sha256       text not null check (inhalt_sha256 ~ '^[0-9a-f]{64}$'),
  importiert_um       timestamptz not null,
  check ((status = 'ABGEWIESEN') = (grund is not null)),
  check ((status = 'STORNIERT') = (storniert_durch is not null))
);
create unique index lieferung_nachricht on lieferung (nachricht_id)
  where status in ('IMPORTIERT', 'STORNIERT');
create unique index lieferung_dokument on lieferung (mandant_id, absender, dokumentennummer)
  where status in ('IMPORTIERT', 'STORNIERT');

create table importposten (
  id                  bigint generated always as identity primary key,
  mandant_id          text not null check (mandant_id ~ '^[0-9]{13}$'),
  nachricht_id        uuid not null unique,
  interchange_id      uuid not null,
  pruefidentifikator  text not null,
  status              text not null
    check (status in ('OFFEN', 'ERLEDIGT', 'DUBLETTE', 'ABGEWIESEN', 'FEHLGESCHLAGEN')),
  grund               text,
  lieferung_id        bigint references lieferung (id),
  versuche            int not null default 0,
  faellig_um          timestamptz not null,
  angelegt_um         timestamptz not null,
  check ((status in ('ABGEWIESEN', 'FEHLGESCHLAGEN')) <= (grund is not null)),
  check ((status in ('ERLEDIGT', 'DUBLETTE')) <= (lieferung_id is not null))
);
create index importposten_faellig on importposten (faellig_um, id) where status = 'OFFEN';

create table lieferung_zeitreihe (
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  lieferung_id  bigint not null references lieferung (id),
  zeitreihe_id  bigint not null references zeitreihe (id),
  beginn        timestamptz not null,
  ende          timestamptz not null check (ende >= beginn),
  anzahl        int not null check (anzahl > 0),
  primary key (lieferung_id, zeitreihe_id)
);
create index lieferung_zeitreihe_ende on lieferung_zeitreihe (zeitreihe_id, ende);

create table messwert (
  zeitreihe_id  bigint not null,
  beginn        timestamptz not null,
  version       timestamptz not null,
  lieferung_id  bigint not null,
  status        smallint not null check (status between 1 and 4),
  wert          numeric not null,
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  primary key (zeitreihe_id, beginn, version),
  check (extract(epoch from beginn)::bigint % 900 = 0)
) partition by range (beginn);

create table zaehlerstand (
  mandant_id           text not null check (mandant_id ~ '^[0-9]{13}$'),
  zeitreihe_id         bigint not null references zeitreihe (id),
  zeitpunkt            timestamptz not null,
  lieferung_id         bigint not null references lieferung (id),
  status               smallint not null check (status between 1 and 4),
  wert                 numeric not null,
  ablesedatum          date,
  ablesezeitpunkt      timestamptz,
  aenderungszeitpunkt  timestamptz,
  storniert            boolean not null default false,
  primary key (lieferung_id, zeitreihe_id),
  check (ablesedatum is null or ablesezeitpunkt is null)
);
create unique index zaehlerstand_gueltig on zaehlerstand (zeitreihe_id, zeitpunkt) where not storniert;

create table energiemenge (
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  zeitreihe_id  bigint not null references zeitreihe (id),
  beginn        timestamptz not null,
  ende          timestamptz not null check (ende > beginn),
  lieferung_id  bigint not null references lieferung (id),
  status        smallint not null check (status between 1 and 4),
  wert          numeric not null,
  storniert     boolean not null default false,
  primary key (lieferung_id, zeitreihe_id, beginn)
);
create unique index energiemenge_gueltig on energiemenge (zeitreihe_id, beginn, ende) where not storniert;

create table zusatzangabe (
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  lieferung_id  bigint not null references lieferung (id),
  zeitreihe_id  bigint not null references zeitreihe (id),
  beginn        timestamptz not null,
  kategorie     text not null check (kategorie in ('Z32', 'Z33', 'Z34', 'Z40', '10')),
  code          text not null,
  primary key (lieferung_id, zeitreihe_id, beginn, kategorie, code)
);

create table befund (
  id              bigint generated always as identity primary key,
  mandant_id      text not null check (mandant_id ~ '^[0-9]{13}$'),
  zeitreihe_id    bigint not null references zeitreihe (id),
  lieferung_id    bigint references lieferung (id),
  regel           text not null,
  beginn          timestamptz not null,
  ende            timestamptz not null,
  anzahl          int not null,
  details         jsonb not null,
  status          text not null check (status in ('OFFEN', 'GESCHLOSSEN')),
  erkannt_um      timestamptz not null,
  geschlossen_um  timestamptz
);
create unique index befund_offen on befund (zeitreihe_id, regel, beginn) where status = 'OFFEN';

create table ersatzwert (
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  zeitreihe_id  bigint not null references zeitreihe (id),
  beginn        timestamptz not null,
  wert          numeric not null,
  verfahren     text not null check (verfahren in ('INTERPOLATION', 'VERGLEICHSTAG')),
  befund_id     bigint not null references befund (id),
  gebildet_um   timestamptz not null,
  primary key (zeitreihe_id, beginn),
  check (extract(epoch from beginn)::bigint % 900 = 0)
);

create function partitionen_anlegen(von date, bis date) returns int
  language plpgsql
  security definer
  set search_path = messwerte, pg_temp
  set lock_timeout = '5s'
as $$
declare
  monat date := make_date(extract(year from von)::int, extract(month from von)::int, 1);
  letzter date := make_date(extract(year from bis)::int, extract(month from bis)::int, 1);
  naechster date;
  tabelle text;
  angelegt int := 0;
begin
  if letzter < monat or letzter >= monat + interval '60 months' then
    raise exception 'Partitionsfenster % bis % ist ungültig', von, bis using errcode = '22023';
  end if;
  perform pg_advisory_xact_lock(hashtext('messwerte.partitionen'));
  while monat <= letzter loop
    naechster := (monat + interval '1 month')::date;
    tabelle := 'messwert_' || to_char(monat::timestamp, 'YYYY_MM');
    if not exists (
        select 1
        from pg_inherits
        where inhparent = 'messwerte.messwert'::regclass
          and inhrelid = to_regclass('messwerte.' || tabelle)) then
      execute format(
          'create table messwerte.%I (like messwerte.messwert including defaults including constraints)',
          tabelle);
      execute format(
          'grant select, insert, update, delete, truncate on messwerte.%I to mako_app',
          tabelle);
      execute format(
          'alter table messwerte.messwert attach partition messwerte.%I for values from (%L) to (%L)',
          tabelle,
          make_timestamptz(
              extract(year from monat)::int, extract(month from monat)::int, 1, 0, 0, 0,
              'Europe/Berlin'),
          make_timestamptz(
              extract(year from naechster)::int, extract(month from naechster)::int, 1, 0, 0, 0,
              'Europe/Berlin'));
      angelegt := angelegt + 1;
    end if;
    monat := naechster;
  end loop;
  return angelegt;
end
$$;

revoke all on function partitionen_anlegen(date, date) from public;
grant execute on function partitionen_anlegen(date, date) to mako_app;
