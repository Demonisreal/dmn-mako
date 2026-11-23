create table eingang (
  id           uuid primary key,
  mandant_id   text not null,
  quelle       text not null,
  empfangen_um timestamptz not null,
  groesse      bigint not null,
  sha256       text not null check (sha256 ~ '^[0-9a-f]{64}$'),
  status       text not null check (status in ('EMPFANGEN')),
  inhalt       bytea not null,
  constraint eingang_einmal unique (mandant_id, sha256)
);

create table ausgang (
  id          uuid primary key,
  mandant_id  text not null,
  auftrag_id  uuid not null unique,
  dateiname   text not null,
  inhalt      bytea not null,
  status      text not null check (status in ('BEREIT')),
  erzeugt_um  timestamptz not null
);
