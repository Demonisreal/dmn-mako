package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface MarktlokationRepository extends Repository<MarktlokationEntity, UUID> {

  Optional<MarktlokationEntity> findById(UUID id);

  Optional<MarktlokationEntity> findByMalo(String malo);

  MarktlokationEntity save(MarktlokationEntity marktlokation);
}
