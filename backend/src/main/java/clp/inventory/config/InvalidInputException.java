package clp.inventory.config;

/**
 * Entrada recusada com uma mensagem escrita por nós, própria para o cliente ler (campo ausente,
 * nome repetido, formato inválido). Estende {@link IllegalArgumentException} para continuar valendo
 * onde ela já é capturada.
 *
 * <p>É a única que tem o texto devolvido na resposta: um {@link IllegalArgumentException} comum
 * costuma vir de framework (Spring Data, Hibernate) e o texto dele é interno, então o {@link
 * ApiExceptionHandler} responde um 400 genérico para ele.
 */
public class InvalidInputException extends IllegalArgumentException {

  public InvalidInputException(String message) {
    super(message);
  }
}
