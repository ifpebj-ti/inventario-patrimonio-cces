package clp.inventory.utils;

/**
 * Defesa contra injeção de fórmula em planilha. Um texto que começa com {@code =}, {@code +},
 * {@code -}, {@code @}, tab ou retorno de carro vira fórmula quando a planilha é editada ou salva
 * como CSV e aberta de novo (por exemplo {@code =HYPERLINK(...)} ou {@code =cmd|...}).
 *
 * <p>Na entrada, só os campos que identificam o bem (código e sala) recusam esse início, porque
 * nele não faz sentido. Na saída, todo texto vindo do usuário é neutralizado com {@link
 * #neutralize}, o que também cobre dados já guardados.
 */
public final class SpreadsheetCells {

  private SpreadsheetCells() {}

  /** O texto começa com um caractere que uma planilha pode interpretar como fórmula. */
  public static boolean startsWithFormulaTrigger(String text) {
    if (text == null || text.isEmpty()) {
      return false;
    }
    return switch (text.charAt(0)) {
      case '=', '+', '-', '@', '\t', '\r' -> true;
      default -> false;
    };
  }

  /**
   * Devolve o texto pronto para uma célula: com {@code '} na frente se começar como fórmula, igual
   * ao original nos demais casos. Nulo continua nulo.
   */
  public static String neutralize(String text) {
    return startsWithFormulaTrigger(text) ? "'" + text : text;
  }
}
