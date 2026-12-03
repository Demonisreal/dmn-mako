package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface VorgangsschrittRepository extends Repository<VorgangsschrittEntity, UUID> {

  List<VorgangsschrittEntity> findByVorgangOrderByNummer(UUID vorgang);

  VorgangsschrittEntity save(VorgangsschrittEntity schritt);
}
