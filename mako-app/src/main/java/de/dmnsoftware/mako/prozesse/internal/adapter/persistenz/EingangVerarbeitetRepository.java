package de.dmnsoftware.mako.prozesse.internal.adapter.persistenz;

import org.springframework.data.repository.Repository;

interface EingangVerarbeitetRepository
    extends Repository<EingangVerarbeitetEntity, EingangVerarbeitetEntity.Schluessel> {

  boolean existsById(EingangVerarbeitetEntity.Schluessel schluessel);

  EingangVerarbeitetEntity save(EingangVerarbeitetEntity eingang);
}
