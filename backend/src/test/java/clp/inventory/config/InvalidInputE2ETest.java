package clp.inventory.config;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.time.Duration;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Entradas malformadas em {@code POST /item/pdf} e {@code POST /auth/login} (as que o scan ativo do
 * ZAP envia) respondem 4xx, nunca 500.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class InvalidInputE2ETest {

  private static final String TEST_SECRET = "test-secret-de-pelo-menos-32-bytes-aqui";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void authProperties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> TEST_SECRET);
  }

  @Autowired TestRestTemplate restTemplate;
  @Autowired TestAccess access;

  private HttpHeaders headers(boolean authenticated) {
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    if (authenticated) {
      long id =
          access.user("admin-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.ADMIN).getId();
      headers.setBearerAuth(
          JWT.create()
              .withIssuer("inventory")
              .withJWTId(java.util.UUID.randomUUID().toString())
              .withClaim("ver", 0)
              .withSubject(String.valueOf(id))
              .withExpiresAt(Instant.now().plus(Duration.ofHours(1)))
              .sign(Algorithm.HMAC256(TEST_SECRET)));
    }
    return headers;
  }

  private int post(String url, boolean authenticated, String body) {
    return restTemplate
        .exchange(
            url, HttpMethod.POST, new HttpEntity<>(body, headers(authenticated)), String.class)
        .getStatusCode()
        .value();
  }

  @Test
  void pdfWithAnEmptyListIsABadRequest() {
    assertThat(post("/item/pdf", true, "[]")).isEqualTo(400);
  }

  @Test
  void pdfWithMalformedBodiesIsABadRequest() {
    for (String body :
        new String[] {"{}", "null", "", "[\"a\"]", "[99999999999999999999]", "[1.5e400]"}) {
      assertThat(post("/item/pdf", true, body)).as("corpo: " + body).isEqualTo(400);
    }
  }

  @Test
  void pdfWithIdsThatDoNotExistIsNotFound() {
    for (String body : new String[] {"[-1]", "[0]", "[999999999]", "[null]", "[1,1]"}) {
      assertThat(post("/item/pdf", true, body)).as("corpo: " + body).isEqualTo(404);
    }
  }

  @Test
  void loginWithControlCharactersInTheUsernameIsUnauthorizedNotAServerError() {
    for (String username : new String[] {"a\\u0000b", "\\u0000", "admin\\u0001", "a\\nb"}) {
      String body = "{\"username\":\"" + username + "\",\"password\":\"qualquer-senha\"}";

      assertThat(post("/auth/login", false, body)).as("usuário: " + username).isEqualTo(401);
    }
  }

  @Test
  void loginWithMalformedBodiesNeverReturnsAServerError() {
    String[] bodies = {
      "{}",
      "null",
      "",
      "[",
      "{\"username\":123,\"password\":\"x\"}",
      "{\"username\":[\"a\"],\"password\":\"x\"}",
      "{\"username\":\"admin\",\"password\":\"x\\u0000y\"}",
      "{\"username\":\"admin\",\"password\":\"" + "x".repeat(500) + "\"}",
      "{\"username\":\"" + "a".repeat(5000) + "\",\"password\":\"x\"}"
    };

    for (String body : bodies) {
      int status = post("/auth/login", false, body);

      assertThat(status)
          .as("corpo: " + body.substring(0, Math.min(40, body.length())))
          .isBetween(400, 499);
    }
  }
}
