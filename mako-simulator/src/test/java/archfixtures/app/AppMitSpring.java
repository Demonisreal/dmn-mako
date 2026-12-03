package archfixtures.app;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppMitSpring {

  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }
}
