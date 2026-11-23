package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

interface BelieferungRepository extends Repository<BelieferungEntity, UUID> {

  List<BelieferungEntity> findByMarktlokationAndStatusNot(UUID marktlokation, String status);

  BelieferungEntity save(BelieferungEntity belieferung);
}
