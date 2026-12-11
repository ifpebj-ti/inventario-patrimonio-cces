package clp.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import clp.inventory.config.InvalidInputException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.jupiter.api.Test;

/** Formatos aceitos do cabeçalho If-Match da versão das observações. */
class ItemControllerIfMatchTest {

  private static Object parse(String ifMatch) throws Exception {
    Method method = ItemController.class.getDeclaredMethod("parseNotesVersion", String.class);
    method.setAccessible(true);
    try {
      return method.invoke(null, ifMatch);
    } catch (InvocationTargetException e) {
      throw (Exception) e.getCause();
    }
  }

  @Test
  void acceptsQuotedBareAndWeakValuesAndTreatsAbsentAsNull() throws Exception {
    assertThat(parse("\"3\"")).isEqualTo(3L);
    assertThat(parse("3")).isEqualTo(3L);
    assertThat(parse("W/\"4\"")).isEqualTo(4L);
    assertThat(parse(" 0 ")).isEqualTo(0L);
    assertThat(parse(null)).isNull();
    assertThat(parse("  ")).isNull();
  }

  @Test
  void rejectsNegativeNonNumericAndLoneQuote() {
    for (String value : new String[] {"-1", "abc", "\"", "\"x\""}) {
      assertThatThrownBy(() -> parse(value)).isInstanceOf(InvalidInputException.class);
    }
  }
}
