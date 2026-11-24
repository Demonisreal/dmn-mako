package de.dmnsoftware.mako.wechsel;

import de.dmnsoftware.mako.MakoIT;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@MakoIT
@Import(Lieferantenwechselumgebung.class)
@TestPropertySource(
    properties = {
      "mako.mandanten[0].id=9900000000011",
      "mako.mandanten[0].marktpartner-ids[0]=9900000000011",
      "mako.transport.kanaele[0].name=netz",
      "mako.transport.kanaele[0].mandant=9900000000011",
      "mako.transport.kanaele[0].absender[0]=9900000000029",
      "mako.transport.takt=1h",
      "mako.fristen.takt=PT1H"
    })
public @interface MitMarktsimulator {}
