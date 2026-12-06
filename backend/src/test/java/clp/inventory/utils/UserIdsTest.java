package clp.inventory.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

class UserIdsTest {

  @Test
  void readsNumericIds() {
    assertThat(UserIds.parse("42")).isEqualTo(42L);
    assertThat(UserIds.parse(7L)).isEqualTo(7L);
  }

  @Test
  void rejectsMissingOrNonNumericIdsAsUnauthorized() {
    for (Object raw : new Object[] {null, "", "abc", "1.5"}) {
      assertThatThrownBy(() -> UserIds.parse(raw))
          .isInstanceOfSatisfying(
              ResponseStatusException.class,
              e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));
    }
  }
}
