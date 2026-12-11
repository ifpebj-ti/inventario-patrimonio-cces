package clp.inventory.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Reconhecimento das colunas do cabeçalho da planilha (sinônimos, ordem, colunas desconhecidas,
 * linhas curtas) e dos formatos de arquivo recusados, pelo endpoint de validação.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class CsvHeaderMappingE2ETest {

  private static final String TEST_SECRET = "test-secret-de-pelo-menos-32-bytes-aqui";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void authProperties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> TEST_SECRET);
  }

  @Autowired TestRestTemplate restTemplate;
  @Autowired TestAccess access;

  private long adminId() {
    return access.user("admin-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.ADMIN).getId();
  }

  private HttpHeaders multipartHeaders(long userId) {
    var headers = new HttpHeaders();
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    headers.setBearerAuth(
        JWT.create()
            .withIssuer("inventory")
            .withJWTId(java.util.UUID.randomUUID().toString())
            .withClaim("ver", 0)
            .withSubject(String.valueOf(userId))
            .withExpiresAt(Instant.now().plus(Duration.ofHours(1)))
            .sign(Algorithm.HMAC256(TEST_SECRET)));
    return headers;
  }

  private ResponseEntity<Map> validate(String filename, String content) {
    var file =
        new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
          @Override
          public String getFilename() {
            return filename;
          }
        };
    MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
    body.add("file", file);
    return restTemplate.exchange(
        "/inventory/validate-sheet",
        HttpMethod.POST,
        new HttpEntity<>(body, multipartHeaders(adminId())),
        Map.class);
  }

  private ResponseEntity<Map> validate(String content) {
    return validate("itens.csv", content);
  }

  @Test
  void cabecalhosComSinonimosSaoReconhecidos() {
    assertThat(
            validate("Cod;Especificação;Carga;Preço;Ambiente;Nota\nA-1;Mesa;Ana;10,00;Sala 1;x\n")
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            validate("Tombamento;Item;Detentor;Custo;Setor;Obs\nA-2;Mesa;Ana;10,00;Sala 1;x\n")
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            validate("Etiqueta;Nome;Responsável;Price;Local\nA-3;Mesa;Ana;10,00;Sala 1\n")
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            validate("Patrimônio;Descrição;Resp;Valor;Sala\nA-4;Mesa;Ana;10,00;Sala 1\n")
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(validate("Código do bem;Descrição;Valor\nA-5;Mesa;1\n").getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void colunaDesconhecidaERepetidaSaoIgnoradas() {
    // "Foo" não casa com nada; a segunda coluna de código e a segunda de descrição são ignoradas.
    String csv =
        "Código;Código antigo;Foo;Descrição;Descrição longa;Valor;Valor 2\nB-1;X;Y;Mesa;M;1;2\n";

    assertThat(validate(csv).getStatusCode()).isEqualTo(HttpStatus.OK);
  }

  @Test
  void cabecalhoDeUmaColunaSoELinhasCurtas() {
    // Sem coluna de valor o preço fica ausente e a linha é recusada (não vira 0).
    var semValor = validate("Código\nC-1\nC-2\n");
    assertThat(semValor.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(semValor.getBody().get("errors").toString()).contains("C-1").contains("C-2");
    // A linha tem menos colunas que o cabeçalho: o que falta (a sala) vira vazio.
    assertThat(validate("Código;Descrição;Valor;Sala\nC-3;Mesa;5\n").getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void arquivoSemCabecalhoOuSemColunaDeCodigoERecusado() {
    var primeiraLinhaEmBranco = validate("   \nA-1;Mesa\n");
    var semCodigo = validate("Descrição;Valor\nMesa;10\n");
    var semItens = validate("Código;Descrição\n\n   \n");

    assertThat(primeiraLinhaEmBranco.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(primeiraLinhaEmBranco.getBody().get("message").toString()).contains("vazio");
    assertThat(semCodigo.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(semCodigo.getBody().get("message").toString()).contains("Código");
    assertThat(semItens.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void arquivoVazioEExtensaoInvalidaSaoRecusados() {
    assertThat(validate("itens.csv", "").getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(validate("itens.CSV.exe", "Código\nA-1\n").getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(validate("ITENS.CSV", "Código;Valor\nA-9;3\n").getStatusCode())
        .isEqualTo(HttpStatus.OK);
  }

  @Test
  void codigoLongoSalaLongaEFormulaSaoRecusadosComTodosOsMotivos() {
    String csv =
        "Código;Descrição;Valor;Sala\n"
            + "="
            + "A".repeat(40)
            + ";Mesa;abc;+"
            + "S".repeat(200)
            + "\n"
            + ";Sem código;1;Sala\n"
            + "ok-1;Mesa;1;Sala\n"
            + "ok-1;Mesa de novo;1;Sala\n";

    var response = validate(csv);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    String errors = response.getBody().get("errors").toString();
    assertThat(errors)
        .contains("mais de 30 caracteres")
        .contains("fórmula")
        .contains("não pode ser nulo ou vazio")
        .contains("repetido");
  }
}
