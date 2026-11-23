create table aufgegeben (
  id             uuid primary key,
  listener       text not null,
  ereignistyp    text not null,
  ereignis       text not null,
  versuche       int not null,
  aufgegeben_um  timestamptz not null
);
