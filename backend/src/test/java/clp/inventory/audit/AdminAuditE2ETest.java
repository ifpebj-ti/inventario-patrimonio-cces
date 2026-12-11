package clp.inventory.audit;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.dto.PermissionDto;
import clp.inventory.model.AdminAudit;
import clp.inventory.model.InventoryAudit;
import clp.inventory.model.Sector;
import clp.inventory.model.User;
import clp.inventory.repository.AdminAuditRepository;
import clp.inventory.repository.InventoryAuditRepository;
import clp.inventory.repository.SectorRepository;
import clp.inventory.testsupport.TestAccess;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Trilha dos atos administrativos (FIN-14): setor, cargo, sala, alocação, papel de administrador,
 * ativação de usuário e os atos sobre inventário e itens. Cada ato vira uma linha com autor, papel
 * do autor, alvo e antes/depois; o que não muda nada e o que é recusado não gera linha.
 */
@Testcontainers
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "spring.mail.password=test")
@AutoConfigureTestRestTemplate
class AdminAuditE2ETest {
  private static final String SECRET = "admin-audit-test-secret-de-pelo-menos-32-bytes";

  @Container @ServiceConnection
  static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15");

  @DynamicPropertySource
  static void properties(DynamicPropertyRegistry registry) {
    registry.add("security.token.secret", () -> SECRET);
  }

  @Autowired TestRestTemplate http;
  @Autowired TestAccess access;
  @Autowired SectorRepository sectors;
  @Autowired AdminAuditRepository adminAudits;
  @Autowired InventoryAuditRepository inventoryAudits;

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

  private ResponseEntity<Map> call(User user, HttpMethod method, String url, Object body) {
    return http.exchange(url, method, new HttpEntity<>(body, headers(user)), Map.class);
  }

  private HttpStatusCode status(User user, HttpMethod method, String url, Object body) {
    return http.exchange(url, method, new HttpEntity<>(body, headers(user)), String.class)
        .getStatusCode();
  }

  private User admin() {
    return access.admin("admin-" + System.nanoTime() + "@ifpe.edu.br");
  }

  private User user(String roleName) {
    return access.user("u-" + System.nanoTime() + "@ifpe.edu.br", roleName);
  }

  private Sector sector() {
    return sectors.save(new Sector("Setor auditoria " + System.nanoTime(), null));
  }

  private List<AdminAudit> trail(String targetType, long targetId) {
    return adminAudits.findByTargetTypeAndTargetIdOrderByIdAsc(targetType, targetId);
  }

  private static long id(ResponseEntity<Map> response) {
    return ((Number) response.getBody().get("id")).longValue();
  }

  private static long expectedId(Object id) {
    return ((Number) id).longValue();
  }

  private long roleIdOf(String name) {
    return access.role(name).id();
  }

  // ------------------------------------------------------------------ setor

  @Test
  void sectorLifecycleLeavesATrailWithActorRoleAndBeforeAfter() {
    User admin = admin();

    var created =
        call(admin, HttpMethod.POST, "/sectors", Map.of("name", "Setor FIN14", "code", "F1"));
    assertThat(created.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    long sectorId = id(created);

    assertThat(
            call(
                    admin,
                    HttpMethod.PUT,
                    "/sectors/" + sectorId,
                    Map.of("name", "Setor FIN14 v2", "code", "F1"))
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.PATCH, "/sectors/" + sectorId + "/deactivate", null))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.PATCH, "/sectors/" + sectorId + "/activate", null))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.DELETE, "/sectors/" + sectorId, null))
        .isEqualTo(HttpStatus.NO_CONTENT);

    List<AdminAudit> rows = trail("SECTOR", sectorId);
    assertThat(rows)
        .extracting(AdminAudit::actionType)
        .containsExactly(
            "CREATE_SECTOR",
            "UPDATE_SECTOR",
            "DEACTIVATE_SECTOR",
            "ACTIVATE_SECTOR",
            "DELETE_SECTOR");
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.actorUser().getId()).isEqualTo(admin.getId());
              // O administrador não tem setor; o papel é o que registra quem foi.
              assertThat(row.actorRole()).isEqualTo("ADMIN");
              assertThat(row.occurredAt()).isNotNull();
            });
    assertThat(rows.get(0).details()).contains("name: null -> \"Setor FIN14\"");
    assertThat(rows.get(1).details()).isEqualTo("name: \"Setor FIN14\" -> \"Setor FIN14 v2\"");
    assertThat(rows.get(4).details()).contains("\"Setor FIN14 v2\" -> null");
  }

  @Test
  void actThatChangesNothingAndActRefusedLeaveNoTrail() {
    User admin = admin();
    Sector sector = sector();
    User manager = user(TestAccess.MANAGER);
    access.allocate(manager, sector);

    // Ativar um setor que já está ativo, e salvar o mesmo nome, não mudam nada.
    assertThat(status(admin, HttpMethod.PATCH, "/sectors/" + sector.id() + "/activate", null))
        .isEqualTo(HttpStatus.OK);
    assertThat(
            status(
                admin,
                HttpMethod.PUT,
                "/sectors/" + sector.id(),
                Map.of("name", sector.name(), "code", "")))
        .isEqualTo(HttpStatus.OK);
    // O gestor não pode desativar o setor: 403, sem registro.
    assertThat(status(manager, HttpMethod.PATCH, "/sectors/" + sector.id() + "/deactivate", null))
        .isEqualTo(HttpStatus.FORBIDDEN);
    // Nome repetido: 400, sem registro.
    Sector other = sector();
    assertThat(
            status(admin, HttpMethod.PUT, "/sectors/" + other.id(), Map.of("name", sector.name())))
        .isEqualTo(HttpStatus.BAD_REQUEST);

    assertThat(trail("SECTOR", sector.id()))
        .extracting(AdminAudit::actionType)
        .doesNotContain("ACTIVATE_SECTOR", "DEACTIVATE_SECTOR");
    assertThat(trail("SECTOR", other.id())).isEmpty();
  }

  // ------------------------------------------------------------------ cargo

  @Test
  void roleChangesRecordThePermissionsBeforeAndAfter() {
    User admin = admin();
    long viewId = permissionId(admin, "VIEW_SECTOR");
    long manageItemId = permissionId(admin, "MANAGE_ITEM");

    long roleId =
        id(call(admin, HttpMethod.POST, "/roles", roleBody("Cargo FIN14", Set.of(viewId))));
    assertThat(
            call(
                    admin,
                    HttpMethod.PUT,
                    "/roles/" + roleId,
                    roleBody("Cargo FIN14", Set.of(viewId, manageItemId)))
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    // Sem nenhuma mudança: não gera registro.
    assertThat(
            call(
                    admin,
                    HttpMethod.PUT,
                    "/roles/" + roleId,
                    roleBody("Cargo FIN14", Set.of(viewId, manageItemId)))
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(
            call(admin, HttpMethod.PUT, "/roles/" + roleId, roleBody("Cargo FIN14", Set.of()))
                .getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.DELETE, "/roles/" + roleId, null))
        .isEqualTo(HttpStatus.NO_CONTENT);

    List<AdminAudit> rows = trail("ROLE", roleId);
    assertThat(rows)
        .extracting(AdminAudit::actionType)
        .containsExactly("CREATE_ROLE", "UPDATE_ROLE", "UPDATE_ROLE", "DELETE_ROLE");
    assertThat(rows.get(0).details()).contains("permissions: [] -> [VIEW_SECTOR]");
    assertThat(rows.get(1).details())
        .isEqualTo("permissions: [VIEW_SECTOR] -> [MANAGE_ITEM, VIEW_SECTOR]");
    assertThat(rows.get(2).details()).isEqualTo("permissions: [MANAGE_ITEM, VIEW_SECTOR] -> []");
    assertThat(rows).allSatisfy(row -> assertThat(row.actorRole()).isEqualTo("ADMIN"));
  }

  private long permissionId(User admin, String name) {
    return List.of(
            http.exchange(
                    "/permissions",
                    HttpMethod.GET,
                    new HttpEntity<>(null, headers(admin)),
                    PermissionDto[].class)
                .getBody())
        .stream()
        .filter(p -> p.name().equals(name))
        .findFirst()
        .orElseThrow()
        .id();
  }

  private Map<String, Object> roleBody(String name, Set<Long> permissionIds) {
    Map<String, Object> body = new HashMap<>();
    body.put("name", name);
    body.put("description", "Teste");
    body.put("permissionIds", permissionIds);
    return body;
  }

  // ------------------------------------------------------------------ alocação

  @Test
  void allocationRoleChangeAndDeallocationAreRecordedWithTheManagerAsActor() {
    Sector sector = sector();
    User manager = user(TestAccess.MANAGER);
    access.allocate(manager, sector);
    User target = user(TestAccess.CONSULT);
    long consult = roleIdOf(TestAccess.CONSULT);
    long operator = roleIdOf(TestAccess.OPERATOR);
    String url = "/users/" + target.getId() + "/sectors/" + sector.id();

    assertThat(status(manager, HttpMethod.PUT, url, Map.of("roleId", consult)))
        .isEqualTo(HttpStatus.OK);
    // O mesmo cargo de novo não muda nada.
    assertThat(status(manager, HttpMethod.PUT, url, Map.of("roleId", consult)))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(manager, HttpMethod.PUT, url, Map.of("roleId", operator)))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(manager, HttpMethod.DELETE, url, null)).isEqualTo(HttpStatus.OK);
    // Desalocar quem não está alocado também não muda nada.
    status(manager, HttpMethod.DELETE, url, null);

    List<AdminAudit> rows = trail("USER", target.getId());
    assertThat(rows)
        .extracting(AdminAudit::actionType)
        .containsExactly("ALLOCATE_USER", "CHANGE_USER_ROLE", "DEALLOCATE_USER");
    assertThat(rows.get(0).details()).isEqualTo("role: null -> \"Consulta\"");
    assertThat(rows.get(1).details()).isEqualTo("role: \"Consulta\" -> \"Operador de Campo\"");
    assertThat(rows.get(2).details()).isEqualTo("role: \"Operador de Campo\" -> null");
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.actorUser().getId()).isEqualTo(manager.getId());
              assertThat(row.actorRole()).isEqualTo("MEMBER");
              assertThat(row.sectorId()).isEqualTo(sector.id());
            });
  }

  @Test
  void batchAllocationByTheAdminRecordsOneRowPerUser() {
    User admin = admin();
    Sector sector = sector();
    User first = user(TestAccess.CONSULT);
    User second = user(TestAccess.CONSULT);

    var response =
        status(
            admin,
            HttpMethod.PUT,
            "/sectors/" + sector.id() + "/members",
            Map.of(
                "userIds",
                List.of(first.getId(), second.getId()),
                "roleId",
                roleIdOf(TestAccess.CONSULT)));

    assertThat(response).isEqualTo(HttpStatus.OK);
    for (User target : List.of(first, second)) {
      List<AdminAudit> rows = trail("USER", target.getId());
      assertThat(rows).hasSize(1);
      assertThat(rows.get(0).actionType()).isEqualTo("ALLOCATE_USER");
      assertThat(rows.get(0).actorRole()).isEqualTo("ADMIN");
      assertThat(rows.get(0).sectorId()).isEqualTo(sector.id());
    }
  }

  // ------------------------------------------------------------------ usuário

  @Test
  void administratorGrantAndAccountActivationAreRecorded() {
    User admin = admin();
    User target = user(TestAccess.CONSULT);
    String base = "/users/" + target.getId();

    assertThat(
            status(admin, HttpMethod.PATCH, base + "/administrator", Map.of("administrator", true)))
        .isEqualTo(HttpStatus.OK);
    // Conceder de novo não muda nada.
    status(admin, HttpMethod.PATCH, base + "/administrator", Map.of("administrator", true));
    assertThat(
            status(
                admin, HttpMethod.PATCH, base + "/administrator", Map.of("administrator", false)))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.PATCH, base + "/deactivate", null))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.PATCH, base + "/activate", null)).isEqualTo(HttpStatus.OK);

    List<AdminAudit> rows = trail("USER", target.getId());
    assertThat(rows)
        .extracting(AdminAudit::actionType)
        .containsExactly("GRANT_ADMIN", "REVOKE_ADMIN", "DEACTIVATE_USER", "ACTIVATE_USER");
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.actorUser().getId()).isEqualTo(admin.getId());
              assertThat(row.actorRole()).isEqualTo("ADMIN");
            });
  }

  @Test
  void selfServiceRefusalsLeaveNoTrail() {
    User admin = admin();

    assertThat(
            status(
                admin,
                HttpMethod.PATCH,
                "/users/" + admin.getId() + "/administrator",
                Map.of("administrator", false)))
        .isEqualTo(HttpStatus.CONFLICT);
    assertThat(status(admin, HttpMethod.PATCH, "/users/" + admin.getId() + "/deactivate", null))
        .isEqualTo(HttpStatus.CONFLICT);

    assertThat(trail("USER", admin.getId())).isEmpty();
  }

  // ------------------------------------------------------------------ sala

  @Test
  void roomCreateRenameAndDeleteAreRecordedWithTheSector() {
    Sector sector = sector();
    User manager = user(TestAccess.MANAGER);
    access.allocate(manager, sector);

    long roomId =
        id(
            call(
                manager,
                HttpMethod.POST,
                "/sectors/" + sector.id() + "/rooms",
                Map.of("name", "Sala 1")));
    assertThat(
            status(manager, HttpMethod.PUT, "/rooms/" + roomId, Map.of("name", "Sala 1 reformada")))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(manager, HttpMethod.DELETE, "/rooms/" + roomId, null))
        .isEqualTo(HttpStatus.NO_CONTENT);

    List<AdminAudit> rows = trail("ROOM", roomId);
    assertThat(rows)
        .extracting(AdminAudit::actionType)
        .containsExactly("CREATE_ROOM", "RENAME_ROOM", "DELETE_ROOM");
    assertThat(rows.get(1).details()).isEqualTo("name: \"Sala 1\" -> \"Sala 1 reformada\"");
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.sectorId()).isEqualTo(sector.id());
              assertThat(row.actorRole()).isEqualTo("MEMBER");
            });
  }

  // ------------------------------------------------------------------ inventário e itens

  private List<InventoryAudit> acts(long inventoryId) {
    return inventoryAudits.findByInventoryIdOrderByIdAsc(inventoryId);
  }

  private ResponseEntity<Map> postCsv(User user, long inventoryId, String csv) {
    HttpHeaders headers = headers(user);
    headers.setContentType(MediaType.MULTIPART_FORM_DATA);
    MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
    body.add("inventoryId", String.valueOf(inventoryId));
    body.add(
        "file",
        new ByteArrayResource(csv.getBytes(StandardCharsets.UTF_8)) {
          @Override
          public String getFilename() {
            return "patrimonio.csv";
          }
        });
    return http.exchange(
        "/inventory/add-items", HttpMethod.POST, new HttpEntity<>(body, headers), Map.class);
  }

  @Test
  void inventoryAndItemActsAreRecordedByTheAdminWithoutASectorButWithTheRole() {
    User admin = admin();
    Sector sector = sector();
    Map<String, Object> inventoryBody = new HashMap<>();
    inventoryBody.put("name", "Inventário FIN14 " + System.nanoTime());
    inventoryBody.put("description", "auditoria");
    inventoryBody.put("plannedEndDate", LocalDate.now().plusDays(30).toString());
    inventoryBody.put("sectorId", sector.id());

    long inventoryId = id(call(admin, HttpMethod.POST, "/inventory/new-inventory", inventoryBody));

    inventoryBody.put("name", inventoryBody.get("name") + " v2");
    assertThat(status(admin, HttpMethod.PUT, "/inventory/" + inventoryId, inventoryBody))
        .isEqualTo(HttpStatus.OK);
    // Salvar sem mudar nada não gera registro.
    assertThat(status(admin, HttpMethod.PUT, "/inventory/" + inventoryId, inventoryBody))
        .isEqualTo(HttpStatus.OK);

    var added =
        call(
            admin,
            HttpMethod.POST,
            "/inventory/add-single-item?inventoryId=" + inventoryId,
            Map.of(
                "code", "FIN14-A",
                "name", "Mesa",
                "description", "Mesa de escritório",
                "price", "100",
                "locale", "Sala 1",
                "responsible", "Fulano"));
    assertThat(added.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    long itemId = id(added);
    assertThat(
            status(
                admin,
                HttpMethod.DELETE,
                "/inventory/delete-item?inventoryId=" + inventoryId + "&itemId=" + itemId,
                null))
        .isEqualTo(HttpStatus.NO_CONTENT);

    var imported =
        postCsv(
            admin,
            inventoryId,
            "código;descrição;responsável;valor;sala\nFIN14-B;Cadeira;Beltrano;50;Sala 2\n");
    assertThat(imported.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    assertThat(
            status(
                admin,
                HttpMethod.DELETE,
                "/inventory/clear-items?inventoryId=" + inventoryId,
                null))
        .isEqualTo(HttpStatus.OK);

    // Finalizar exige itens conferidos: inclui um e marca como não localizado.
    long lastItem =
        id(
            call(
                admin,
                HttpMethod.POST,
                "/inventory/add-single-item?inventoryId=" + inventoryId,
                Map.of("code", "FIN14-C", "price", "10")));
    assertThat(
            status(
                admin,
                HttpMethod.PATCH,
                "/item/" + lastItem + "/not-found",
                Map.of("reason", "Não encontrado no local")))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.POST, "/inventory/" + inventoryId + "/finalize", null))
        .isEqualTo(HttpStatus.OK);
    assertThat(status(admin, HttpMethod.POST, "/inventory/" + inventoryId + "/reopen", null))
        .isEqualTo(HttpStatus.OK);
    // O ato é gravado antes da exclusão; o inventário tem item com histórico, então a exclusão é
    // recusada e não gera registro. Por isso o teste de exclusão usa um inventário à parte
    // (abaixo).
    assertThat(status(admin, HttpMethod.DELETE, "/inventory/" + inventoryId, null))
        .isEqualTo(HttpStatus.CONFLICT);

    List<InventoryAudit> rows = acts(inventoryId);
    assertThat(rows)
        .extracting(InventoryAudit::actionType)
        .containsExactly(
            "CREATE_INVENTORY",
            "UPDATE_INVENTORY",
            "ADD_ITEM",
            "REMOVE_ITEM",
            "IMPORT_ITEMS",
            "CLEAR_ITEMS",
            "ADD_ITEM",
            "FINALIZE_INVENTORY",
            "REOPEN_INVENTORY");
    assertThat(rows)
        .allSatisfy(
            row -> {
              assertThat(row.actorUser().getId()).isEqualTo(admin.getId());
              assertThat(row.actorRole()).isEqualTo("ADMIN");
              assertThat(row.actorSectorId()).isNull();
              assertThat(row.status()).isEqualTo("SUCCESS");
            });
    assertThat(rows.get(1).details()).contains(" -> \"Inventário FIN14").contains(" v2\"");
    assertThat(rows.get(2).itemId()).isEqualTo(itemId);
    assertThat(rows.get(2).details()).isEqualTo("code: null -> \"FIN14-A\"");
    assertThat(rows.get(3).itemId()).isEqualTo(itemId);
    assertThat(rows.get(3).details()).isEqualTo("code: \"FIN14-A\" -> null");
    assertThat(rows.get(4).details()).isEqualTo("itens importados: 1; salas criadas: 1");
    assertThat(rows.get(5).details()).isEqualTo("removidos: 1; mantidos: 0");
  }

  @Test
  void deletingAnInventoryIsRecordedAndSurvivesTheDeletion() {
    User admin = admin();
    Sector sector = sector();
    Map<String, Object> inventoryBody = new HashMap<>();
    inventoryBody.put("name", "Inventário a excluir " + System.nanoTime());
    inventoryBody.put("plannedEndDate", LocalDate.now().plusDays(30).toString());
    inventoryBody.put("sectorId", sector.id());
    long inventoryId = id(call(admin, HttpMethod.POST, "/inventory/new-inventory", inventoryBody));

    assertThat(status(admin, HttpMethod.DELETE, "/inventory/" + inventoryId, null))
        .isEqualTo(HttpStatus.NO_CONTENT);

    // A linha não tem chave estrangeira para o inventário: continua depois da exclusão.
    assertThat(acts(inventoryId))
        .extracting(InventoryAudit::actionType)
        .containsExactly("CREATE_INVENTORY", "DELETE_INVENTORY");
  }

  @Test
  void managerActsOnInventoryAreRecordedWithTheSectorAndTheMemberRole() {
    User admin = admin();
    Sector sector = sector();
    User manager = user(TestAccess.MANAGER);
    access.allocate(manager, sector);
    Map<String, Object> inventoryBody = new HashMap<>();
    inventoryBody.put("name", "Inventário do gestor " + System.nanoTime());
    inventoryBody.put("plannedEndDate", LocalDate.now().plusDays(30).toString());
    inventoryBody.put("sectorId", sector.id());

    long inventoryId =
        id(call(manager, HttpMethod.POST, "/inventory/new-inventory", inventoryBody));

    InventoryAudit row = acts(inventoryId).get(0);
    assertThat(row.actionType()).isEqualTo("CREATE_INVENTORY");
    assertThat(row.actorRole()).isEqualTo("MEMBER");
    assertThat(row.actorSectorId()).isEqualTo(sector.id());
    assertThat(admin.getId()).isNotEqualTo(row.actorUser().getId());
  }

  @Test
  void refusedInventoryActLeavesNoTrail() {
    User admin = admin();
    Sector sector = sector();
    User outsider = user(TestAccess.MANAGER);
    Map<String, Object> inventoryBody = new HashMap<>();
    inventoryBody.put("name", "Inventário recusado " + System.nanoTime());
    inventoryBody.put("plannedEndDate", LocalDate.now().plusDays(30).toString());
    inventoryBody.put("sectorId", sector.id());
    long inventoryId = id(call(admin, HttpMethod.POST, "/inventory/new-inventory", inventoryBody));

    // Quem não é gestor do setor não finaliza, não importa nem exclui: 403 e nada novo na trilha.
    assertThat(status(outsider, HttpMethod.POST, "/inventory/" + inventoryId + "/finalize", null))
        .isEqualTo(HttpStatus.FORBIDDEN);
    assertThat(status(outsider, HttpMethod.DELETE, "/inventory/" + inventoryId, null))
        .isEqualTo(HttpStatus.FORBIDDEN);

    assertThat(acts(inventoryId))
        .extracting(InventoryAudit::actionType)
        .containsExactly("CREATE_INVENTORY");
  }
}
