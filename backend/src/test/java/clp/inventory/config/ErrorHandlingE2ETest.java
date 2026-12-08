package clp.inventory.config;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import jakarta.persistence.EntityManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Nenhum erro devolve texto de exceção de framework, e o erro inesperado vira 500 genérico com um
 * código de ocorrência que também está no log, sem SQL nem nome de constraint.
 */
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
@Import(ErrorHandlingE2ETest.ThrowingController.class)
class ErrorHandlingE2ETest {

  private static final String SECRET = "error-handling-test-secret-32-bytes-long";
  private static final String PROBLEM_JSON = "application/problem+json";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> SECRET);
  }

  /** Controller só de teste: cada rota lança uma exceção típica. */
  @TestConfiguration
  @RestController
  @RequestMapping("/test-errors")
  static class ThrowingController {

    @Autowired EntityManager entityManager;

    @GetMapping("/runtime")
    String runtime() {
      throw new RuntimeException("select * from im_user where password = 'segredo'");
    }

    @GetMapping("/hibernate")
    String hibernate() {
      throw new IllegalStateException(
          "org.hibernate.TransientPropertyValueException: object references an unsaved transient"
              + " instance - clp.inventory.model.Item.room");
    }

    @GetMapping("/illegal-argument")
    String illegalArgument() {
      throw new IllegalArgumentException("Page index must not be less than zero");
    }

    @GetMapping("/invalid-input")
    String invalidInput() {
      throw new InvalidInputException("Informe o nome do cargo.");
    }

    @GetMapping("/status")
    String status() {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Item não encontrado.");
    }

    @GetMapping("/foreign-key")
    String foreignKey() {
      throw new DataIntegrityViolationException(
          "could not execute statement",
          new SQLException(
              "update or delete on table \"im_item\" violates foreign key constraint"
                  + " \"fk_3972161329937\"",
              "23503"));
    }

    @GetMapping("/typed-param")
    String typedParam(@RequestParam("n") int n) {
      return "ok " + n;
    }

    @PostMapping("/body")
    String body(@RequestBody Map<String, Object> body) {
      return "ok " + body.size();
    }

    /** Erro real do banco passando pelo Hibernate (que costuma logar o SQL e a mensagem). */
    @GetMapping("/sql")
    @Transactional
    String sql() {
      entityManager.createNativeQuery("select * from tabela_que_nao_existe_xyz").getResultList();
      return "unreachable";
    }
  }

  @Autowired TestRestTemplate http;
  @Autowired TestAccess access;

  private HttpHeaders headers() {
    long adminId =
        access.user("admin-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.ADMIN).getId();
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(
        JWT.create()
            .withIssuer("inventory")
            .withJWTId(UUID.randomUUID().toString())
            .withClaim("ver", 0)
            .withSubject(String.valueOf(adminId))
            .withExpiresAt(Instant.now().plus(Duration.ofHours(1)))
            .sign(Algorithm.HMAC256(SECRET)));
    return headers;
  }

  private ResponseEntity<String> get(String path) {
    return http.exchange(
        "/test-errors" + path, HttpMethod.GET, new HttpEntity<>(headers()), String.class);
  }

  private static void assertProblem(ResponseEntity<String> response, HttpStatus status) {
    assertThat(response.getStatusCode()).isEqualTo(status);
    assertThat(response.getHeaders().getContentType().toString()).contains(PROBLEM_JSON);
  }

  private static String occurrenceIdOf(String body) {
    Matcher matcher = Pattern.compile("\"occurrenceId\"\\s*:\\s*\"([0-9a-f]+)\"").matcher(body);
    assertThat(matcher.find()).as("occurrenceId em %s", body).isTrue();
    return matcher.group(1);
  }

  @Test
  void erroInesperadoVira500GenericoComOcorrenciaESemTextoDaExcecao(CapturedOutput output) {
    var response = get("/runtime");

    assertProblem(response, HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody())
        .contains(ApiExceptionHandler.GENERIC_INTERNAL_ERROR)
        .doesNotContain("select")
        .doesNotContain("im_user")
        .doesNotContain("segredo");

    String occurrence = occurrenceIdOf(response.getBody());
    assertThat(output.getAll())
        .contains("ocorrencia=" + occurrence)
        .contains("GET /test-errors/runtime")
        .contains("java.lang.RuntimeException")
        .doesNotContain("segredo")
        .doesNotContain("select * from im_user");
  }

  @Test
  void excecaoDeFrameworkComNomeDeEntidadeNaoSaiNoCorpo() {
    var response = get("/hibernate");

    assertProblem(response, HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody())
        .doesNotContain("clp.inventory.model")
        .doesNotContain("org.hibernate")
        .doesNotContain("Transient");
  }

  @Test
  void illegalArgumentComumDevolve400GenericoEInvalidInputDevolveASuaMensagem() {
    var generic = get("/illegal-argument");
    assertProblem(generic, HttpStatus.BAD_REQUEST);
    assertThat(generic.getBody())
        .contains(ApiExceptionHandler.GENERIC_BAD_REQUEST)
        .doesNotContain("Page index");

    var authored = get("/invalid-input");
    assertProblem(authored, HttpStatus.BAD_REQUEST);
    assertThat(authored.getBody()).contains("Informe o nome do cargo.");
  }

  @Test
  void responseStatusExceptionContinuaComOStatusEOMotivoDele() {
    var response = get("/status");

    assertProblem(response, HttpStatus.NOT_FOUND);
    assertThat(response.getBody()).contains("Item não encontrado.");
  }

  @Test
  void violacaoDeChaveEstrangeiraContinuaSendoConflitoSemOMotivoDoBanco() {
    var response = get("/foreign-key");

    assertProblem(response, HttpStatus.CONFLICT);
    assertThat(response.getBody()).doesNotContain("fk_3972161329937").doesNotContain("im_item");
  }

  @Test
  void errosDoMvcSaemEmProblemJsonSemNomesDeClasse() {
    var badParam = get("/typed-param?n=abc");
    assertProblem(badParam, HttpStatus.BAD_REQUEST);
    assertThat(badParam.getBody()).doesNotContain("java.lang").doesNotContain("NumberFormat");

    var malformed =
        http.exchange(
            "/test-errors/body",
            HttpMethod.POST,
            new HttpEntity<>("{ isto nao e json", headers()),
            String.class);
    assertProblem(malformed, HttpStatus.BAD_REQUEST);
    assertThat(malformed.getBody()).doesNotContain("Jackson").doesNotContain("com.fasterxml");

    var notAllowed =
        http.exchange(
            "/test-errors/runtime", HttpMethod.DELETE, new HttpEntity<>(headers()), String.class);
    assertProblem(notAllowed, HttpStatus.METHOD_NOT_ALLOWED);
  }

  @Test
  void erroDeBancoNoHibernateNaoVazaSqlNemMensagemDoBancoNoCorpoNemNoLog(CapturedOutput output) {
    var response = get("/sql");

    assertProblem(response, HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody())
        .doesNotContain("tabela_que_nao_existe_xyz")
        .doesNotContain("select")
        .doesNotContain("relation");

    String occurrence = occurrenceIdOf(response.getBody());
    assertThat(output.getAll())
        .contains("ocorrencia=" + occurrence)
        .contains("sqlState=42P01")
        .doesNotContain("tabela_que_nao_existe_xyz")
        .doesNotContain("HHH000247")
        .doesNotContain("SqlExceptionHelper");
  }
}
