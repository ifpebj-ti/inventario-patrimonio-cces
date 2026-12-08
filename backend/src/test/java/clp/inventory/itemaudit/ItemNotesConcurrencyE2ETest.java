package clp.inventory.itemaudit;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.model.Inventory;
import clp.inventory.model.Item;
import clp.inventory.model.Sector;
import clp.inventory.model.User;
import clp.inventory.repository.InventoryRepository;
import clp.inventory.repository.ItemRepository;
import clp.inventory.repository.SectorRepository;
import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Substituir as observações de um item (FIN-13): o PATCH exige o If-Match com a versão que o
 * cliente viu, quem chega com versão antiga leva 409 e nada é gravado, a corrida entre dois atores
 * nunca dá 500 nem perda silenciosa, e a lista malformada é 400.
 */
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureTestRestTemplate
class ItemNotesConcurrencyE2ETest {

  private static final String SECRET = "notes-concurrency-secret-32-bytes-long!";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> SECRET);
  }

  @Autowired TestRestTemplate http;
  @Autowired TestAccess access;
  @Autowired SectorRepository sectors;
  @Autowired InventoryRepository inventories;
  @Autowired ItemRepository items;

  private final class Scenario {
    final Sector sector = sectors.save(new Sector("Setor " + System.nanoTime(), null));
    final User admin = access.user("admin-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.ADMIN);
    final User operator = member(TestAccess.OPERATOR);
    final Item item;

    Scenario() {
      Inventory created =
          new Inventory(
              "Inventario " + System.nanoTime(), "", LocalDate.now().plusDays(30), admin, sector);
      created.addItem(new Item("COD-" + System.nanoTime(), "", "Mesa", 1000, "Sala 1", "Maria"));
      item = inventories.save(created).items().get(0);
    }

    private User member(String role) {
      User user = access.user("u-" + System.nanoTime() + "@ifpe.edu.br", role);
      access.allocate(user, sector);
      return user;
    }

    String url() {
      return "/item/" + item.id();
    }

    long version() {
      return items.findById(item.id()).orElseThrow().notesVersion();
    }

    List<String> contents() {
      var response =
          http.exchange(
              url(), HttpMethod.GET, new HttpEntity<>(null, headers(admin, null)), Map.class);
      return ((List<?>) response.getBody().get("observations"))
          .stream().map(o -> String.valueOf(((Map<?, ?>) o).get("content"))).toList();
    }
  }

  private HttpHeaders headers(User user, String ifMatch) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(
        JWT.create()
            .withIssuer("inventory")
            .withJWTId(java.util.UUID.randomUUID().toString())
            .withClaim("ver", 0)
            .withSubject(String.valueOf(user.getId()))
            .withExpiresAt(Instant.now().plus(Duration.ofHours(1)))
            .sign(Algorithm.HMAC256(SECRET)));
    if (ifMatch != null) {
      headers.set(HttpHeaders.IF_MATCH, ifMatch);
    }
    return headers;
  }

  private ResponseEntity<String> patch(User user, Scenario s, String ifMatch, Object notes) {
    return http.exchange(
        s.url() + "/notes",
        HttpMethod.PATCH,
        new HttpEntity<>(notes, headers(user, ifMatch)),
        String.class);
  }

  private static List<Map<String, String>> notes(String... contents) {
    List<Map<String, String>> list = new ArrayList<>();
    for (String content : contents) {
      list.add(Map.of("content", content));
    }
    return list;
  }

  @Test
  void semIfMatchDa428ComIfMatchMalformadoDa400() {
    Scenario s = new Scenario();

    var missing = patch(s.operator, s, null, notes("a"));
    assertThat(missing.getStatusCode().value()).isEqualTo(428);
    assertThat(missing.getBody()).contains("If-Match");

    for (String bad : new String[] {"abc", "\"x\"", "-1", "1.5", "\"\""}) {
      assertThat(patch(s.operator, s, bad, notes("a")).getStatusCode().value())
          .as("If-Match %s", bad)
          .isEqualTo(400);
    }
    assertThat(s.contents()).isEmpty();
    assertThat(s.version()).isZero();
  }

  @Test
  void comAVersaoAtualGravaESobeAVersaoEVersaoAntigaDa409SemGravar() {
    Scenario s = new Scenario();

    var first = patch(s.operator, s, "\"0\"", notes("primeira"));
    assertThat(first.getStatusCode().value()).isEqualTo(200);
    assertThat(first.getHeaders().getETag()).isEqualTo("\"1\"");
    assertThat(first.getBody()).contains("\"notesVersion\":1");
    assertThat(s.contents()).containsExactly("primeira");

    // O outro ator ainda tem a versão 0: leva 409 e a lista da primeira continua.
    var stale = patch(s.operator, s, "\"0\"", notes("do outro ator"));
    assertThat(stale.getStatusCode().value()).isEqualTo(409);
    assertThat(stale.getBody()).contains("outra pessoa");
    assertThat(s.contents()).containsExactly("primeira");
    assertThat(s.version()).isEqualTo(1);

    // Com a versão nova, passa; as formas sem aspas e fraca também valem.
    assertThat(patch(s.operator, s, "1", notes("segunda")).getStatusCode().value()).isEqualTo(200);
    assertThat(patch(s.operator, s, "W/\"2\"", notes("terceira")).getStatusCode().value())
        .isEqualTo(200);
    assertThat(s.contents()).containsExactly("terceira");
    assertThat(s.version()).isEqualTo(3);
  }

  @Test
  void permissaoVemAntesDoIfMatch() {
    Scenario s = new Scenario();
    User outsider = access.user("out-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.CONSULT);

    assertThat(patch(outsider, s, null, notes("a")).getStatusCode().value()).isEqualTo(403);
  }

  @Test
  void corridaEntreAtoresUmGanhaOsOutrosDao409NuncaDa500() throws Exception {
    Scenario s = new Scenario();
    int actors = 8;
    var pool = Executors.newFixedThreadPool(actors);
    try {
      var start = new CountDownLatch(1);
      List<Callable<Integer>> calls = new ArrayList<>();
      for (int i = 0; i < actors; i++) {
        String mine = "do ator " + i;
        calls.add(
            () -> {
              start.await();
              return patch(s.operator, s, "\"0\"", notes(mine, mine + " (b)"))
                  .getStatusCode()
                  .value();
            });
      }
      List<Future<Integer>> futures = new ArrayList<>();
      for (Callable<Integer> call : calls) {
        futures.add(pool.submit(call));
      }
      start.countDown();
      Map<Integer, Integer> statuses = new HashMap<>();
      for (Future<Integer> future : futures) {
        statuses.merge(future.get(), 1, Integer::sum);
      }

      assertThat(statuses).containsOnlyKeys(200, 409);
      assertThat(statuses.get(200)).isEqualTo(1);
      assertThat(s.version()).isEqualTo(1);
      // O estado final é a lista inteira de um único ator, sem linhas misturadas.
      List<String> contents = s.contents();
      assertThat(contents).hasSize(2);
      assertThat(contents.get(1)).isEqualTo(contents.get(0) + " (b)");
    } finally {
      pool.shutdown();
    }
  }

  @Test
  void listaMalformadaDa400ENadaMuda() {
    Scenario s = new Scenario();
    patch(s.operator, s, "\"0\"", notes("original"));

    List<Object> withNull = new ArrayList<>();
    withNull.add(null);
    List<Object> tooMany = new ArrayList<>();
    for (int i = 0; i < 51; i++) {
      tooMany.add(Map.of("content", "n" + i));
    }
    Map<String, Object> noContent = new HashMap<>();
    noContent.put("id", 1);
    List<Object> nullContent = new ArrayList<>();
    nullContent.add(new HashMap<>(Map.of("id", 1)));

    Object[][] bad = {
      {"elemento sem content", List.of(Map.of())},
      {"elemento nulo", withNull},
      {"content nulo", nullContent},
      {"mais de 1000 caracteres", notes("x".repeat(1001))},
      {"mais de 50 observações", tooMany},
    };
    for (Object[] c : bad) {
      var response = patch(s.operator, s, "\"1\"", c[1]);
      assertThat(response.getStatusCode().value()).as(String.valueOf(c[0])).isEqualTo(400);
      assertThat(response.getBody()).as(String.valueOf(c[0])).doesNotContain("Exception");
    }
    assertThat(s.contents()).containsExactly("original");
    assertThat(s.version()).isEqualTo(1);
  }

  @Test
  void conteudoEmBrancoEhIgnoradoEOLimiteDe1000EDe50Passa() {
    Scenario s = new Scenario();

    assertThat(patch(s.operator, s, "\"0\"", notes("  ", "  útil  ", "")).getStatusCode().value())
        .isEqualTo(200);
    assertThat(s.contents()).containsExactly("útil");

    assertThat(patch(s.operator, s, "\"1\"", notes("x".repeat(1000))).getStatusCode().value())
        .isEqualTo(200);
    String[] fifty = new String[50];
    for (int i = 0; i < 50; i++) {
      fifty[i] = "n" + i;
    }
    assertThat(patch(s.operator, s, "\"2\"", notes(fifty)).getStatusCode().value()).isEqualTo(200);
    assertThat(s.contents()).hasSize(50);
  }

  @Test
  void marcarComoNaoLocalizadoTambemSobeAVersaoEUmaEdicaoAntigaDa409() {
    Scenario s = new Scenario();
    assertThat(s.version()).isZero();

    var marked =
        http.exchange(
            s.url() + "/not-found",
            HttpMethod.PATCH,
            new HttpEntity<>(Map.of("reason", "Sumiu"), headers(s.admin, null)),
            String.class);
    assertThat(marked.getStatusCode().value()).isEqualTo(200);
    assertThat(s.version()).isEqualTo(1);
    assertThat(s.contents()).containsExactly("Não localizado: Sumiu");

    assertThat(patch(s.operator, s, "\"0\"", notes("antiga")).getStatusCode().value())
        .isEqualTo(409);
    assertThat(s.contents()).containsExactly("Não localizado: Sumiu");
  }

  @Test
  void aVersaoVemNoItemENaoSobeAoEditarOsDadosDoItem() {
    Scenario s = new Scenario();
    patch(s.operator, s, "\"0\"", notes("a"));

    var item =
        http.exchange(
            s.url(), HttpMethod.GET, new HttpEntity<>(null, headers(s.operator, null)), Map.class);
    assertThat(item.getBody().get("notesVersion")).isEqualTo(1);

    Map<String, Object> body = new HashMap<>();
    body.put("id", s.item.id());
    body.put("code", items.findById(s.item.id()).orElseThrow().code());
    body.put("description", "Mesa nova");
    body.put("responsible", "Maria");
    body.put("price", "R$ 10,00");
    body.put("locale", "Sala 1");
    body.put("isValid", false);
    var edit =
        http.exchange(
            s.url(), HttpMethod.PUT, new HttpEntity<>(body, headers(s.admin, null)), String.class);
    assertThat(edit.getStatusCode().value()).isEqualTo(200);
    assertThat(s.version()).isEqualTo(1);
    assertThat(patch(s.operator, s, "\"1\"", notes("b")).getStatusCode().value()).isEqualTo(200);
  }
}
