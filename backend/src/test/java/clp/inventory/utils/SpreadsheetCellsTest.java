package clp.inventory.utils;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SpreadsheetCellsTest {

  @ParameterizedTest
  @ValueSource(
      strings = {
        "=HYPERLINK(\"http://evil\";\"x\")",
        "=cmd|' /C calc'!A0",
        "+SOMA(1;2)",
        "-1+1",
        "@SUM(1)",
        "\t=1+1",
        "\r=1+1"
      })
  void textThatStartsLikeAFormulaIsDetectedAndPrefixed(String text) {
    assertThat(SpreadsheetCells.startsWithFormulaTrigger(text)).isTrue();
    assertThat(SpreadsheetCells.neutralize(text)).isEqualTo("'" + text);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {"Mesa", "Sala 101", "a=b", "10-20", "x+y", "nome@dominio", " =1+1", "'=1"})
  void ordinaryTextIsLeftAlone(String text) {
    assertThat(SpreadsheetCells.startsWithFormulaTrigger(text)).isFalse();
    assertThat(SpreadsheetCells.neutralize(text)).isSameAs(text);
  }

  @Test
  void nullAndEmptyStayAsTheyAre() {
    assertThat(SpreadsheetCells.startsWithFormulaTrigger(null)).isFalse();
    assertThat(SpreadsheetCells.startsWithFormulaTrigger("")).isFalse();
    assertThat(SpreadsheetCells.neutralize(null)).isNull();
    assertThat(SpreadsheetCells.neutralize("")).isEmpty();
  }
}
