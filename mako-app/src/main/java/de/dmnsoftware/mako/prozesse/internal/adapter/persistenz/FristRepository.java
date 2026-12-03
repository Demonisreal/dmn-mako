package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;

interface FristRepository extends Repository<FristEntity, UUID> {

  List<FristEntity> findByVorgang(UUID vorgang);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
  @Query("select f from FristEntity f where f.id = :id and f.status in ('OFFEN', 'ERINNERT')")
  Optional<FristEntity> sperren(UUID id);

  FristEntity save(FristEntity frist);
}
