create table pruefergebnis (
  id              uuid primary key,
  mandant_id      text not null,
  interchange_id  uuid not null,
  nachricht_id    uuid,
  nachrichtentyp  text not null,
  formatversion   date,
  regelstand      text,
  ergebnis        text not null check (ergebnis in ('VERARBEITBAR', 'AHB_FEHLER', 'SYNTAXFEHLER', 'KLAERUNG')),
  verstoesse      jsonb not null,
  nicht_geprueft  jsonb not null,
  empfangen_um    timestamptz not null,
  geprueft_um     timestamptz not null,
  constraint pruefergebnis_einmal unique nulls not distinct (interchange_id, nachricht_id),
  constraint regelstand_ausser_bei_syntaxfehler
    check (regelstand is not null or ergebnis in ('SYNTAXFEHLER', 'KLAERUNG'))
);

create index pruefergebnis_mandant on pruefergebnis (mandant_id, interchange_id);

create table antwort (
  id               uuid primary key,
  mandant_id       text not null,
  pruefergebnis_id uuid not null references pruefergebnis (id),
  auftrag_id       uuid not null,
  art              text not null check (art in ('CONTRL', 'APERAK_312', 'APERAK_313')),
  vorgangsnummer   text,
  fehlercodes      text[] not null,
  faellig_bis      timestamptz not null,
  erzeugt_um       timestamptz not null
);

create index antwort_faellig on antwort (mandant_id, faellig_bis);
