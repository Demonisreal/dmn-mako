create extension if not exists btree_gist with schema prozesse;

create function malo_id_gueltig(id text) returns boolean
  language sql immutable strict
  as $$
select case
  when id ~ '^[1-9][0-9]{10}$' then
    (10 - (select sum(case when stelle % 2 = 0 then ziffer else 2 * ziffer end)
             from (select stelle, substr(id, stelle + 1, 1)::int as ziffer
                     from generate_series(0, 9) as stelle) as ziffern) % 10) % 10
      = substr(id, 11, 1)::int
  else false
end
$$;

create function nur_anfuegen() returns trigger
  language plpgsql
  as $$
begin
  raise exception 'Tabelle % nimmt nur neue Zeilen an', tg_table_name;
end
$$;

create table marktlokation (
  id                   uuid primary key,
  mandant_id           text not null check (mandant_id ~ '^[0-9]{13}$'),
  malo_id              text not null check (malo_id_gueltig(malo_id)),
  netzbetreiber        text not null,
  messstellenbetreiber text,
  melo_ids             text[] not null default '{}',
  messtechnik          text not null check (messtechnik in ('IMS', 'KME_MME', 'UNBEKANNT')),
  version              bigint not null,
  constraint eine_marktlokation_je_malo unique (mandant_id, malo_id)
);

create table belieferung (
  id                  uuid primary key,
  mandant_id          text not null check (mandant_id ~ '^[0-9]{13}$'),
  marktlokation_id    uuid not null references marktlokation (id),
  kundennummer        text not null,
  beginn              date not null,
  ende                date,
  vertragsbindung_bis date,
  status              text not null check (status in ('GEPLANT', 'BEENDET', 'STORNIERT')),
  liefertage          daterange generated always as (daterange(beginn, ende, '[)')) stored,
  version             bigint not null,
  constraint keine_ueberlappung exclude using gist
    (mandant_id with =, marktlokation_id with =, liefertage with &&) where (status <> 'STORNIERT')
);

create table vorgang (
  id                         uuid primary key,
  mandant_id                 text not null check (mandant_id ~ '^[0-9]{13}$'),
  art                        text not null check (art in ('LIEFERBEGINN', 'LIEFERENDE')),
  status                     text not null,
  marktlokation_id           uuid not null references marktlokation (id),
  gegenpartei                text not null,
  zuordnungsbeginn           date not null,
  zuordnungsende             date,
  vorgangsnummer             text not null,
  schrittnummer              int not null,
  abgeschlossen              boolean not null,
  kundennummer               text,
  vertragsbindung_bis        date,
  uebertragungstag_anmeldung date,
  anfrage_eingegangen_um     timestamptz,
  messtechnik                text check (messtechnik in ('IMS', 'KME_MME', 'UNBEKANNT')),
  entscheidung               text check (entscheidung in ('ZUSTIMMUNG', 'WIDERSPRUCH')),
  entscheidung_code          text,
  antwort_quittiert          boolean not null,
  angelegt_um                timestamptz not null,
  geaendert_um               timestamptz not null,
  version                    bigint not null,
  unique (mandant_id, vorgangsnummer),
  constraint lieferbeginn_mit_kunde check (art <> 'LIEFERBEGINN' or kundennummer is not null),
  constraint lieferende_mit_anfrage check (
    art <> 'LIEFERENDE'
    or (uebertragungstag_anmeldung is not null and anfrage_eingegangen_um is not null
        and messtechnik is not null and entscheidung is not null and entscheidung_code is not null))
);
create unique index ein_offener_lieferbeginn on vorgang (mandant_id, marktlokation_id, zuordnungsbeginn)
  where art = 'LIEFERBEGINN' and not abgeschlossen;

create table vorgang_schritt (
  id            uuid primary key,
  mandant_id    text not null check (mandant_id ~ '^[0-9]{13}$'),
  vorgang_id    uuid not null references vorgang (id),
  nummer        int not null,
  ereignis      text not null,
  von_status    text not null,
  nach_status   text not null,
  ergebnis      text not null check (ergebnis in ('WEITER', 'SELBST', 'VERWORFEN')),
  nachricht_id  uuid,
  details       jsonb not null,
  zeitpunkt     timestamptz not null,
  unique (vorgang_id, nummer)
);
create trigger vorgang_schritt_nur_anfuegen before update or delete on vorgang_schritt
  for each row execute function nur_anfuegen();
revoke update, delete, truncate on vorgang_schritt from mako_app;

create table vorgang_referenz (
  mandant_id  text not null check (mandant_id ~ '^[0-9]{13}$'),
  vorgang_id  uuid not null references vorgang (id),
  art         text not null check (art in ('VORGANGSNUMMER_EIGEN', 'VORGANGSNUMMER_PARTNER',
                                           'DOKUMENTNUMMER', 'DATENAUSTAUSCHREFERENZ', 'VERSANDAUFTRAG')),
  partner     text not null,
  wert        text not null,
  primary key (mandant_id, art, partner, wert)
);
create index vorgang_referenz_vorgang on vorgang_referenz (vorgang_id);

create table eingang_verarbeitet (
  mandant_id       text not null check (mandant_id ~ '^[0-9]{13}$'),
  nachricht_id     uuid not null,
  vorgangsnummer   text not null,
  verarbeitet_um   timestamptz not null,
  primary key (mandant_id, nachricht_id, vorgangsnummer)
);

create table frist (
  id             uuid primary key,
  mandant_id     text not null check (mandant_id ~ '^[0-9]{13}$'),
  vorgang_id     uuid not null references vorgang (id),
  schrittnummer  int not null,
  art            text not null check (art in ('VERSAND', 'APERAK', 'ANTWORT_NB', 'ANTWORT_LFA',
                                              'BEENDIGUNG', 'SCHLUSSWERT')),
  faellig_um     timestamptz,
  erinnern_um    timestamptz,
  status         text not null check (status in ('OFFEN', 'ERINNERT', 'ERLEDIGT', 'ABGELAUFEN',
                                                 'AUFGEHOBEN', 'NICHT_BERECHENBAR')),
  fehlendes_jahr int,
  fehlversuche   int not null default 0,
  naechster_versuch_um timestamptz,
  version        bigint not null,
  unique (vorgang_id, art),
  constraint frist_ohne_termin_nennt_das_jahr check ((faellig_um is null) = (fehlendes_jahr is not null)),
  constraint nicht_berechenbar_ohne_termin check (status <> 'NICHT_BERECHENBAR' or faellig_um is null),
  constraint offen_nur_mit_termin check (
    faellig_um is not null or status in ('NICHT_BERECHENBAR', 'ERLEDIGT', 'AUFGEHOBEN'))
);
create index frist_faellig on frist (faellig_um) where status in ('OFFEN', 'ERINNERT');
create index frist_erinnern on frist (erinnern_um) where status = 'OFFEN';

create table api_anfrage (
  mandant_id       text not null check (mandant_id ~ '^[0-9]{13}$'),
  schluessel       text not null,
  inhalt_sha256    text not null,
  vorgang_id       uuid not null references vorgang (id),
  angelegt_um      timestamptz not null,
  constraint ein_vorgang_je_schluessel primary key (mandant_id, schluessel)
);
