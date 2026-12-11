package clp.inventory.utils;

import clp.inventory.config.InvalidInputException;

/**
 * Regras do código (tombamento) de um item, as mesmas no cadastro avulso e na edição: sem espaços
 * nas pontas (como a importação de CSV já faz), obrigatório, até {@value #MAX_LENGTH} caracteres e
 * sem começar como fórmula de planilha. A importação aplica as mesmas regras linha a linha, para
 * devolver todos os erros de uma vez.
 */
public final class ItemCodes {

  public static final int MAX_LENGTH = 30;

  private ItemCodes() {}

  /** Código pronto para gravar e comparar; lança {@link InvalidInputException} se for inválido. */
  public static String normalize(String raw) {
    if (raw == null || raw.isBlank()) {
      throw new InvalidInputException("Informe o código do item.");
    }
    String code = raw.trim();
    if (code.length() > MAX_LENGTH) {
      throw new InvalidInputException(
          "O código do item não pode ter mais de " + MAX_LENGTH + " caracteres.");
    }
    // O bruto também conta: tab e retorno de carro no início somem com o trim.
    if (SpreadsheetCells.startsWithFormulaTrigger(raw)
        || SpreadsheetCells.startsWithFormulaTrigger(code)) {
      throw new InvalidInputException(
          "O código não pode começar com =, +, - ou @ (seria lido como fórmula na planilha).");
    }
    return code;
  }

  public static String duplicateMessage(String code) {
    return "Já existe um item com o código '" + code + "' neste inventário.";
  }
}
