package clp.inventory.config;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.model.User;
import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * FIN-18: os erros que nascem antes do Spring MVC (filtro de token, Spring Security, /error) saem
 * em RFC 7807 com texto fixo e em UTF-8, sem a página "Whitelabel" nem o JSON do framework ({@code
 * timestamp}, {@code path}).
 */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.mail.password=test")
@AutoConfigureTestRestTemplate
class FrameworkErrorPagesE2ETest {
  private static final String SECRET = "framework-errors-test-secret-de-pelo-menos-32-bytes";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> SECRET);
  }

  @Autowired TestRestTemplate http;
  @Autowired TestAccess access;

  private ResponseEntity<byte[]> get(String path, String accept, String authorization) {
    HttpHeaders headers = new HttpHeaders();
    if (accept != null) {
      headers.set(HttpHeaders.ACCEPT, accept);
    }
    if (authorization != null) {
      headers.set(HttpHeaders.AUTHORIZATION, authorization);
    }
    return http.exchange(path, HttpMethod.GET, new HttpEntity<>(null, headers), byte[].class);
  }

  private static String text(ResponseEntity<byte[]> response) {
    return new String(response.getBody(), StandardCharsets.UTF_8);
  }

  private static void assertProblem(ResponseEntity<byte[]> response, int status) {
    assertThat(response.getStatusCode().value()).isEqualTo(status);
    assertThat(response.getHeaders().getContentType().toString())
        .startsWith("application/problem+json");
    String body = text(response);
    assertThat(body).contains("\"status\":" + status).contains("\"title\"").contains("\"detail\"");
    // Nada do formato do framework nem da página padrão.
    assertThat(body)
        .doesNotContain("timestamp")
        .doesNotContain("\"path\"")
        .doesNotContain("Whitelabel")
        .doesNotContain("<html");
  }

  private String bearer(User user) {
    return "Bearer "
        + JWT.create()
            .withIssuer("inventory")
            .withJWTId(java.util.UUID.randomUUID().toString())
            .withClaim("ver", 0)
            .withSubject(user.getId().toString())
            .withExpiresAt(Instant.now().plusSeconds(3600))
            .sign(Algorithm.HMAC256(SECRET));
  }

  @Test
  void missingTokenIs403ProblemJsonForJsonAndForBrowsers() {
    var asJson = get("/sectors", MediaType.APPLICATION_JSON_VALUE, null);
    var asHtml = get("/sectors", MediaType.TEXT_HTML_VALUE, null);

    assertProblem(asJson, 403);
    // Quem pede HTML (um navegador) não recebe a página "Whitelabel".
    assertProblem(asHtml, 403);
    assertThat(text(asJson)).doesNotContain("/sectors");
  }

  @Test
  void invalidTokenIs401ProblemJsonInUtf8() {
    var response = get("/sectors", MediaType.APPLICATION_JSON_VALUE, "Bearer lixo");

    assertProblem(response, 401);
    assertThat(response.getHeaders().getContentType().toString()).doesNotContain("ISO-8859-1");
    // Os acentos chegam corretos quando lidos como UTF-8.
    assertThat(text(response)).contains("Token inválido");
    assertThat(response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE))
        .contains("invalid_token");
  }

  @Test
  void staleSessionAnswersInProblemJson() {
    User user = access.user("fin18-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.CONSULT);
    String token = bearer(user);

    assertThat(get("/auth/me", MediaType.APPLICATION_JSON_VALUE, token).getStatusCode().value())
        .isEqualTo(200);

    var wrongVersion =
        get(
            "/auth/me",
            MediaType.APPLICATION_JSON_VALUE,
            "Bearer "
                + JWT.create()
                    .withIssuer("inventory")
                    .withJWTId(java.util.UUID.randomUUID().toString())
                    .withClaim("ver", 99)
                    .withSubject(user.getId().toString())
                    .withExpiresAt(Instant.now().plusSeconds(3600))
                    .sign(Algorithm.HMAC256(SECRET)));
    assertProblem(wrongVersion, 401);
    assertThat(text(wrongVersion)).contains("Sessão encerrada");
  }

  @Test
  void unknownRouteAndWrongMethodStayInProblemJson() {
    User user = access.user("fin18b-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.CONSULT);

    assertProblem(get("/nao/existe", MediaType.APPLICATION_JSON_VALUE, bearer(user)), 404);
    assertProblem(get("/auth/login", MediaType.APPLICATION_JSON_VALUE, null), 405);
  }

  @Test
  void errorEndpointItselfNeverShowsTheWhitelabelPage() {
    var asHtml = get("/error", MediaType.TEXT_HTML_VALUE, null);
    var asJson = get("/error", MediaType.APPLICATION_JSON_VALUE, null);

    assertProblem(asHtml, 500);
    assertProblem(asJson, 500);
    assertThat(text(asHtml)).doesNotContain("Exception").doesNotContain("at clp.");
  }

  @Test
  void errorEndpointAnswersEveryMethodInProblemJson() {
    for (HttpMethod method :
        new HttpMethod[] {HttpMethod.POST, HttpMethod.PUT, HttpMethod.PATCH, HttpMethod.DELETE}) {
      var response =
          http.exchange("/error", method, new HttpEntity<>(null, new HttpHeaders()), byte[].class);

      assertProblem(response, 500);
    }
  }
}
