package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import de.dmnsoftware.mako.messwerte.internal.adapter.Messwerteinstellungen;
import de.dmnsoftware.mako.messwerte.internal.application.Posten;
import de.dmnsoftware.mako.messwerte.internal.application.Postenlesung;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.Step;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration(proxyBeanMethods = false)
class MesswertimportConfig {

  @Bean
  Step messwertimportSchritt(
      JobRepository jobs,
      PlatformTransactionManager transaktionen,
      PostenLeser leser,
      LieferungsLeser verarbeitung,
      LieferungsSchreiber schreiber,
      Messwerteinstellungen einstellungen) {
    return new StepBuilder("messwertimport", jobs)
        .<Posten, Postenlesung>chunk(einstellungen.importlauf().chunk())
        .reader(leser)
        .processor(verarbeitung)
        .writer(schreiber)
        .transactionManager(transaktionen)
        .build();
  }

  @Bean
  Job messwertimport(JobRepository jobs, Step messwertimportSchritt) {
    return new JobBuilder("messwertimport", jobs).start(messwertimportSchritt).build();
  }
}
