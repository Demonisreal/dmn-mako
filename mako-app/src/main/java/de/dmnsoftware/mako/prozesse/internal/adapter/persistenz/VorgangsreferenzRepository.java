package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import java.util.Optional;
import org.springframework.data.repository.Repository;

interface VorgangsreferenzRepository
    extends Repository<VorgangsreferenzEntity, VorgangsreferenzEntity.Schluessel> {

  Optional<VorgangsreferenzEntity> findById(VorgangsreferenzEntity.Schluessel schluessel);

  VorgangsreferenzEntity save(VorgangsreferenzEntity referenz);
}
