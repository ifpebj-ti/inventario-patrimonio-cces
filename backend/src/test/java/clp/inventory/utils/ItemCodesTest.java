package clp.inventory.utils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import clp.inventory.config.InvalidInputException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ItemCodesTest {

  @Test
  void trimsTheEnds() {
    assertThat(ItemCodes.normalize("  DUP-CODE ")).isEqualTo("DUP-CODE");
    assertThat(ItemCodes.normalize("A B")).isEqualTo("A B");
  }

  @Test
  void keepsTheCaseAndAllowsTheMaxLength() {
    assertThat(ItemCodes.normalize("dup-code")).isEqualTo("dup-code");
    assertThat(ItemCodes.normalize("X".repeat(30))).hasSize(30);
  }

  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(strings = {" ", "\t"})
  void requiresACode(String raw) {
    assertThatThrownBy(() -> ItemCodes.normalize(raw))
        .isInstanceOf(InvalidInputException.class)
        .hasMessageContaining("Informe o código");
  }

  @Test
  void rejectsMoreThanThirtyCharactersAfterTheTrim() {
    assertThat(ItemCodes.normalize(" " + "X".repeat(30) + " ")).hasSize(30);
    assertThatThrownBy(() -> ItemCodes.normalize("X".repeat(31)))
        .isInstanceOf(InvalidInputException.class)
        .hasMessageContaining("30");
  }

  @ParameterizedTest
  @ValueSource(strings = {"=1+1", "+1", "-1", "@A1", "\t=1", " =1", "\r=1"})
  void rejectsFormulaStarts(String raw) {
    assertThatThrownBy(() -> ItemCodes.normalize(raw))
        .isInstanceOf(InvalidInputException.class)
        .hasMessageContaining("começar com");
  }

  @Test
  void duplicateMessageNamesTheCode() {
    assertThat(ItemCodes.duplicateMessage("A-1")).contains("'A-1'");
  }
}
