create sequence datenaustauschreferenz maxvalue 99999999999999 no cycle;

create table interchange (
  id          uuid primary key,
  mandant_id  text not null,
  eingang_id  uuid unique,
  auftrag_id  uuid unique,
  absender    text,
  empfaenger  text,
  referenz    text,
  richtung    text not null check (richtung in ('EINGANG', 'AUSGANG')),
  status      text not null
    check (status in ('GELESEN', 'UNLESBAR', 'DUBLETTE', 'ABGEBROCHEN', 'VERSANDT')),
  kopfdaten   bytea,
  erfasst_um  timestamptz not null,
  check ((eingang_id is null) <> (auftrag_id is null)),
  check ((status = 'VERSANDT') = (richtung = 'AUSGANG')),
  check ((kopfdaten is not null) = (status in ('GELESEN', 'DUBLETTE')))
);

create unique index interchange_referenz on interchange (mandant_id, absender, referenz, richtung)
  where status <> 'DUBLETTE';

create table nachricht (
  id                uuid primary key,
  mandant_id        text not null,
  interchange_id    uuid not null references interchange (id),
  position          int not null check (position > 0),
  typ               text not null,
  kennung           text not null,
  referenz          text not null,
  dokumentennummer  text,
  status            text not null check (status in ('GELESEN')),
  rohdaten          bytea not null,
  unique (interchange_id, position)
);

create table geschaeftsvorfall (
  id                 uuid primary key,
  mandant_id         text not null,
  nachricht_id       uuid not null references nachricht (id),
  position           int not null check (position > 0),
  vorgangsnummer     text,
  pruefidentifikator text,
  unique (nachricht_id, position)
);
