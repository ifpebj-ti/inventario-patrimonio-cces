package clp.inventory.audit;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.model.Inventory;
import clp.inventory.model.Item;
import clp.inventory.model.Room;
import clp.inventory.model.Sector;
import clp.inventory.model.User;
import clp.inventory.repository.InventoryRepository;
import clp.inventory.repository.RoomRepository;
import clp.inventory.repository.SectorRepository;
import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * FIN-19: quem não é administrador não consegue separar "existe em outro setor" de "não existe"
 * pelo status ou pela mensagem. Para cada rota por id, o id real de outro setor e um id inventado
 * recebem a mesma resposta; o administrador, que enxerga tudo, segue recebendo 404 no inexistente.
 */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.mail.password=test")
@AutoConfigureTestRestTemplate
class ExistenceOracleE2ETest {
  private static final String SECRET = "existence-oracle-test-secret-de-pelo-menos-32-bytes";
  private static final long MISSING = 987_654_321L;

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
  @Autowired RoomRepository rooms;

  private HttpHeaders headers(User user) {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.setBearerAuth(
        JWT.create()
            .withIssuer("inventory")
            .withJWTId(java.util.UUID.randomUUID().toString())
            .withClaim("ver", 0)
            .withSubject(user.getId().toString())
            .withExpiresAt(Instant.now().plusSeconds(3600))
            .sign(Algorithm.HMAC256(SECRET)));
    return headers;
  }

  private ResponseEntity<String> call(User user, HttpMethod method, String url, Object body) {
    return http.exchange(url, method, new HttpEntity<>(body, headers(user)), String.class);
  }

  /** O que o chamador vê: status e o texto de detail (sem a rota, que ecoa o id pedido). */
  private record Seen(int status, String detail) {}

  private Seen seen(User user, HttpMethod method, String url, Object body) {
    var response = call(user, method, url, body);
    String text = response.getBody() == null ? "" : response.getBody();
    String detail = text.replaceAll(".*\"detail\":\"([^\"]*)\".*", "$1");
    // A mensagem de "não encontrado" do item cita o id pedido; é o único lugar em que o id
    // aparece, e a comparação abaixo troca um pelo outro.
    return new Seen(response.getStatusCode().value(), detail);
  }

  private class World {
    final User admin = access.admin("oa-" + System.nanoTime() + "@ifpe.edu.br");
    final Sector mine = sectors.save(new Sector("Meu setor " + System.nanoTime(), null));
    final Sector other = sectors.save(new Sector("Outro setor " + System.nanoTime(), null));
    final Inventory inventory;
    final Item item;
    final Room room;

    World() {
      Inventory created =
          new Inventory("Inv " + System.nanoTime(), "", LocalDate.now().plusDays(30), admin, other);
      created.addItem(new Item("OR-" + System.nanoTime(), "", "Mesa", 1000, null, "Maria"));
      inventory = inventories.save(created);
      item = inventory.items().get(0);
      room =
          rooms.save(new Room(other, "Sala X " + System.nanoTime(), "sala x" + System.nanoTime()));
    }

    User member(String roleName) {
      User user = access.user("om-" + System.nanoTime() + "@ifpe.edu.br", roleName);
      access.allocate(user, mine);
      return user;
    }
  }

  /** Cada rota por id, com o id existente (outro setor) e com um inventado. */
  private List<Map.Entry<String, String>> routes(World w) {
    return List.of(
        Map.entry("GET /inventory/{inv}", "/inventory/%s"),
        Map.entry(
            "GET /inventory/inventory-items",
            "/inventory/inventory-items?page=0&pageSize=10&inventoryId=%s"),
        Map.entry("POST /inventory/{inv}/finalize", "/inventory/%s/finalize"),
        Map.entry("POST /inventory/{inv}/reopen", "/inventory/%s/reopen"),
        Map.entry("DELETE /inventory/{inv}", "/inventory/%s"),
        Map.entry("DELETE /inventory/clear-items", "/inventory/clear-items?inventoryId=%s"),
        Map.entry("GET /sectors/{id}/rooms", "/sectors/%s/rooms"),
        Map.entry("GET /item/{id}", "/item/%s"),
        Map.entry("PATCH /item/{id}/validate", "/item/%s/validate"),
        Map.entry("GET /item-audits?itemId", "/item-audits?itemId=%s"));
  }

  private static HttpMethod methodOf(String route) {
    return HttpMethod.valueOf(route.substring(0, route.indexOf(' ')));
  }

  /** O id existente de cada tipo de recurso, para trocar na rota. */
  private String realId(World w, String route) {
    if (route.contains("/sectors/")) {
      return String.valueOf(w.other.id());
    }
    if (route.contains("/item")) {
      return String.valueOf(w.item.id());
    }
    return String.valueOf(w.inventory.id());
  }

  @Test
  void outsiderCannotTellAnExistingIdFromAMissingOne() {
    World w = new World();
    for (String role : List.of(TestAccess.MANAGER, TestAccess.OPERATOR, TestAccess.CONSULT)) {
      User outsider = w.member(role);
      for (var route : routes(w)) {
        HttpMethod method = methodOf(route.getKey());
        Seen real =
            seen(outsider, method, route.getValue().formatted(realId(w, route.getKey())), null);
        Seen missing = seen(outsider, method, route.getValue().formatted(MISSING), null);

        assertThat(real.status()).as("%s (%s) com id real", route.getKey(), role).isEqualTo(403);
        assertThat(missing)
            .as("%s (%s): id inexistente deve parecer o id de outro setor", route.getKey(), role)
            .isEqualTo(real);
      }
    }
  }

  @Test
  void outsiderGetsTheSameAnswerForRoomsOfAnotherSectorAndMissingRooms() {
    World w = new World();
    User manager = w.member(TestAccess.MANAGER);

    var body = Map.of("name", "Sala nova");
    for (var call :
        List.of(
            Map.entry(HttpMethod.PUT, "/rooms/%s"), Map.entry(HttpMethod.DELETE, "/rooms/%s"))) {
      Seen real = seen(manager, call.getKey(), call.getValue().formatted(w.room.id()), body);
      Seen missing = seen(manager, call.getKey(), call.getValue().formatted(MISSING), body);

      assertThat(real.status()).isEqualTo(403);
      assertThat(missing).isEqualTo(real);
    }
    Seen realCreate = seen(manager, HttpMethod.POST, "/sectors/" + w.other.id() + "/rooms", body);
    Seen missingCreate = seen(manager, HttpMethod.POST, "/sectors/" + MISSING + "/rooms", body);
    assertThat(realCreate.status()).isEqualTo(403);
    assertThat(missingCreate).isEqualTo(realCreate);
  }

  @Test
  void pdfLabelsDoNotSeparateMissingFromForbiddenIds() {
    World w = new World();
    User manager = w.member(TestAccess.MANAGER);

    Seen real = seen(manager, HttpMethod.POST, "/item/pdf", List.of(w.item.id()));
    Seen missing = seen(manager, HttpMethod.POST, "/item/pdf", List.of(MISSING));
    Seen mixed = seen(manager, HttpMethod.POST, "/item/pdf", List.of(w.item.id(), MISSING));

    assertThat(real.status()).isEqualTo(403);
    assertThat(missing.status()).isEqualTo(403);
    assertThat(mixed.status()).isEqualTo(403);
  }

  @Test
  void updateOfAnInventoryOfAnotherSectorLooksLikeAMissingOne() {
    World w = new World();
    User manager = w.member(TestAccess.MANAGER);
    Map<String, Object> body =
        Map.of(
            "name",
            "X",
            "description",
            "Y",
            "plannedEndDate",
            LocalDate.now().plusDays(10).toString(),
            "sectorId",
            w.mine.id());

    Seen real = seen(manager, HttpMethod.PUT, "/inventory/" + w.inventory.id(), body);
    Seen missing = seen(manager, HttpMethod.PUT, "/inventory/" + MISSING, body);

    assertThat(real.status()).isEqualTo(403);
    assertThat(missing).isEqualTo(real);
  }

  @Test
  void administratorStillGetsNotFoundForMissingIds() {
    World w = new World();

    assertThat(seen(w.admin, HttpMethod.GET, "/inventory/" + MISSING, null).status())
        .isEqualTo(HttpStatus.NOT_FOUND.value());
    assertThat(seen(w.admin, HttpMethod.GET, "/item/" + MISSING, null).status())
        .isEqualTo(HttpStatus.NOT_FOUND.value());
    assertThat(seen(w.admin, HttpMethod.GET, "/sectors/" + MISSING + "/rooms", null).status())
        .isEqualTo(HttpStatus.NOT_FOUND.value());
    assertThat(seen(w.admin, HttpMethod.PUT, "/rooms/" + MISSING, Map.of("name", "x")).status())
        .isEqualTo(HttpStatus.NOT_FOUND.value());
    // E o que existe, ele lê.
    assertThat(seen(w.admin, HttpMethod.GET, "/item/" + w.item.id(), null).status()).isEqualTo(200);
  }

  @Test
  void whoCanViewStillGetsTheFinerMessages() {
    World w = new World();
    User consult = access.user("oc-" + System.nanoTime() + "@ifpe.edu.br", TestAccess.CONSULT);
    access.allocate(consult, w.other);

    // Vê o inventário (a Consulta do setor dele), mas não pode alterá-lo: a mensagem é a de gestão,
    // que não revela nada novo, porque ele já sabe que o inventário existe.
    Seen finalize =
        seen(consult, HttpMethod.POST, "/inventory/" + w.inventory.id() + "/finalize", null);
    assertThat(finalize.status()).isEqualTo(403);
    assertThat(finalize.detail()).contains("Somente o admin ou o responsável");
    assertThat(seen(consult, HttpMethod.GET, "/inventory/" + w.inventory.id(), null).status())
        .isEqualTo(200);
  }
}
