package clp.inventory.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Monta o texto "antes e depois" que a trilha de auditoria guarda em {@code details}: só os campos
 * que mudaram, no formato {@code campo: "antes" -> "depois"}, separados por ponto e vírgula. Cada
 * valor é cortado e o texto todo respeita o tamanho da coluna.
 */
public final class AuditChanges {

  private static final int VALUE_LIMIT = 100;
  private static final int DETAILS_LIMIT = 1000;

  private final List<String> changes = new ArrayList<>();

  /** Campo de texto: aparece entre aspas, ou {@code null} quando vazio. */
  public AuditChanges text(String field, String before, String after) {
    if (!Objects.equals(before, after)) {
      changes.add(field + ": " + quote(before) + " -> " + quote(after));
    }
    return this;
  }

  /** Valor já formatado pelo chamador (dinheiro, lista, booleano), sem aspas. */
  public AuditChanges plain(String field, String before, String after) {
    if (!Objects.equals(before, after)) {
      changes.add(field + ": " + before + " -> " + after);
    }
    return this;
  }

  public boolean isEmpty() {
    return changes.isEmpty();
  }

  /** O texto para a coluna; nulo quando nada mudou. */
  public String build() {
    if (changes.isEmpty()) {
      return null;
    }
    String details = String.join("; ", changes);
    return details.length() <= DETAILS_LIMIT
        ? details
        : details.substring(0, DETAILS_LIMIT - 3) + "...";
  }

  /** Corta um texto livre ao tamanho da coluna de detalhes. */
  public static String limit(String details) {
    if (details == null || details.length() <= DETAILS_LIMIT) {
      return details;
    }
    return details.substring(0, DETAILS_LIMIT - 3) + "...";
  }

  private static String quote(String value) {
    if (value == null) {
      return "null";
    }
    String shown =
        value.length() <= VALUE_LIMIT ? value : value.substring(0, VALUE_LIMIT - 3) + "...";
    return "\"" + shown + "\"";
  }
}
