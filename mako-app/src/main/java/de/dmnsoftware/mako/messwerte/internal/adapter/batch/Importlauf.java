package de.dmnsoftware.mako.messwerte.internal.adapter.batch;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.batch.core.BatchStatus;
import org.springframework.batch.core.job.Job;
import org.springframework.batch.core.job.JobExecutionException;
import org.springframework.batch.core.job.parameters.JobParametersBuilder;
import org.springframework.batch.core.launch.JobOperator;
import org.springframework.stereotype.Component;

@Component
public class Importlauf {

  private final JobOperator jobs;
  private final Job messwertimport;
  private final AtomicBoolean laeuft = new AtomicBoolean();

  Importlauf(JobOperator jobs, Job messwertimport) {
    this.jobs = jobs;
    this.messwertimport = messwertimport;
  }

  public boolean laeuft() {
    return laeuft.get();
  }

  public BatchStatus starten() {
    if (!laeuft.compareAndSet(false, true)) {
      return BatchStatus.ABANDONED;
    }
    try {
      var parameter =
          new JobParametersBuilder()
              .addString("lauf", UUID.randomUUID().toString())
              .toJobParameters();
      return jobs.start(messwertimport, parameter).getStatus();
    } catch (JobExecutionException e) {
      throw new IllegalStateException("Messwertimport nicht gestartet", e);
    } finally {
      laeuft.set(false);
    }
  }
}
