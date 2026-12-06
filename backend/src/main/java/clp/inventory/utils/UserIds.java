package clp.inventory.utils;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Leitura unica do id do usuario autenticado (subject do JWT ou atributo da requisicao). */
public final class UserIds {

  private UserIds() {}

  /** Um id ausente ou nao numerico significa credencial invalida: 401, e nao 500. */
  public static long parse(Object raw) {
    try {
      return Long.parseLong(String.valueOf(raw));
    } catch (NumberFormatException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Credencial inválida", e);
    }
  }
}
