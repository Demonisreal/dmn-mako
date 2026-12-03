alter table eingang alter column inhalt drop not null;
alter table eingang alter column sha256 drop not null;
alter table eingang drop constraint eingang_status_check;
alter table eingang add constraint eingang_status check (status in ('EMPFANGEN', 'ZU_GROSS'));
alter table eingang add constraint eingang_inhalt
  check ((status = 'EMPFANGEN') = (inhalt is not null and sha256 is not null));

alter table ausgang drop constraint ausgang_status_check;
alter table ausgang add column versendet_um timestamptz;
alter table ausgang add constraint ausgang_status check (status in ('BEREIT', 'VERSENDET'));
alter table ausgang add constraint ausgang_versendet
  check ((status = 'VERSENDET') = (versendet_um is not null));
