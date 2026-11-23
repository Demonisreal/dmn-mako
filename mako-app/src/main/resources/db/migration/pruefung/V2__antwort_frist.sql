alter table antwort add column toleranz boolean not null default false;
alter table antwort alter column toleranz drop default;
alter table antwort add column klaerungsgrund text;
alter table antwort alter column auftrag_id drop not null;
alter table antwort drop constraint antwort_art_check;
alter table antwort add constraint antwort_art_check
  check (art in ('CONTRL', 'APERAK_312', 'APERAK_313', 'KLAERUNG'));
alter table antwort add constraint antwort_klaerung
  check ((art = 'KLAERUNG') = (klaerungsgrund is not null)
     and (art = 'KLAERUNG') = (auftrag_id is null));
