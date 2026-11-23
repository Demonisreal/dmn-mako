package de.dmnsoftware.mako.simulator;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.actuate.endpoint.web.PathMappedEndpoints;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.assertj.MockMvcTester;

@SpringBootTest
@AutoConfigureMockMvc
class SimulatorApplicationTest {

  private final MockMvcTester mvc;
  private final PathMappedEndpoints endpoints;

  @Autowired
  SimulatorApplicationTest(MockMvcTester mvc, PathMappedEndpoints endpoints) {
    this.mvc = mvc;
    this.endpoints = endpoints;
  }

  @Test
  void healthIstUp() {
    assertThat(mvc.get().uri("/actuator/health"))
        .hasStatusOk()
        .bodyJson()
        .extractingPath("$.status")
        .isEqualTo("UP");
  }

  @Test
  void nurHealthUndInfoSindGemappt() {
    assertThat(endpoints.getAllPaths())
        .containsExactlyInAnyOrder("/actuator/health", "/actuator/info");
  }
}
