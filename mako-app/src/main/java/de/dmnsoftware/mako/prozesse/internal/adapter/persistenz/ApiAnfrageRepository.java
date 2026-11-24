package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.time.Instant;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

interface ApiAnfrageRepository extends Repository<ApiAnfrageEntity, String> {

  Optional<ApiAnfrageEntity> findById(String schluessel);

  ApiAnfrageEntity save(ApiAnfrageEntity anfrage);

  @Modifying
  @Query(nativeQuery = true, value = "delete from prozesse.api_anfrage where angelegt_um < :grenze")
  int aufraeumen(Instant grenze);
}
