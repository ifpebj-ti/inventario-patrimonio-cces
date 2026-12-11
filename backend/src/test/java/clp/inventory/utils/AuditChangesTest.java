package clp.inventory.utils;

import static org.assertj.core.api.Assertions.assertThat;

import clp.inventory.model.User;
import org.junit.jupiter.api.Test;

class AuditChangesTest {

  @Test
  void nothingChangedGivesNull() {
    AuditChanges changes = new AuditChanges().text("name", "a", "a").plain("n", "1", "1");

    assertThat(changes.isEmpty()).isTrue();
    assertThat(changes.build()).isNull();
  }

  @Test
  void onlyChangedFieldsAppearAndTextIsQuoted() {
    String details =
        new AuditChanges()
            .text("name", "antes", "depois")
            .text("code", "x", "x")
            .text("room", null, "Sala 1")
            .plain("price", "10.00", "12.00")
            .build();

    assertThat(details)
        .isEqualTo(
            "name: \"antes\" -> \"depois\"; room: null -> \"Sala 1\"; price: 10.00 -> 12.00");
  }

  @Test
  void longValueAndLongTextAreCut() {
    String longValue = "x".repeat(500);
    AuditChanges changes = new AuditChanges().text("name", longValue, "y");

    assertThat(changes.build()).contains("...").hasSizeLessThan(200);

    AuditChanges many = new AuditChanges();
    for (int i = 0; i < 40; i++) {
      many.text("field" + i, "a".repeat(60), "b".repeat(60));
    }
    assertThat(many.build()).hasSize(1000).endsWith("...");
    assertThat(AuditChanges.limit("y".repeat(1500))).hasSize(1000).endsWith("...");
    assertThat(AuditChanges.limit(null)).isNull();
    assertThat(AuditChanges.limit("curto")).isEqualTo("curto");
  }

  @Test
  void actorRoleSeparatesTheAdministratorFromTheOthers() {
    User admin = new User();
    admin.setAdministrator(true);

    assertThat(ActorRole.of(admin)).isEqualTo(ActorRole.ADMIN);
    assertThat(ActorRole.of(new User())).isEqualTo(ActorRole.MEMBER);
    assertThat(ActorRole.of(null)).isEqualTo(ActorRole.MEMBER);
  }
}
