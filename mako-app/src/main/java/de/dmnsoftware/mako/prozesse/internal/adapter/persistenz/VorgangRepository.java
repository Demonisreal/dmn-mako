package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface VorgangRepository extends Repository<VorgangEntity, UUID> {

  Optional<VorgangEntity> findById(UUID id);

  Optional<VorgangEntity> findByArtAndMarktlokationAndZuordnungsbeginnAndAbgeschlossenFalse(
      String art, UUID marktlokation, LocalDate zuordnungsbeginn);

  Optional<VorgangEntity> findFirstByArtAndMarktlokationAndAbgeschlossenFalseOrderByAngelegtUmDesc(
      String art, UUID marktlokation);

  VorgangEntity save(VorgangEntity vorgang);

  VorgangEntity saveAndFlush(VorgangEntity vorgang);
}
