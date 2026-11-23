package de.dmnsoftware.mako;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.modulith.Modulithic;

@SpringBootApplication
@Modulithic(sharedModules = "plattform")
public class MakoApplication {

  public static void main(String[] args) {
    SpringApplication.run(MakoApplication.class, args);
  }
}
