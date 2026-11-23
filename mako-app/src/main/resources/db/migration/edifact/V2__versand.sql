alter table interchange add column versendet_um timestamptz;
alter table interchange add constraint versendet_nur_ausgang
  check (versendet_um is null or richtung = 'AUSGANG');
