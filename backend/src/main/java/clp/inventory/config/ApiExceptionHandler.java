package clp.inventory.config;

import jakarta.servlet.http.HttpServletRequest;
import java.sql.SQLException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Único ponto que decide o que o cliente vê quando algo dá errado (RFC 7807,
 * application/problem+json). A regra: texto de exceção de framework nunca sai na resposta.
 *
 * <ul>
 *   <li>{@link InvalidInputException} e {@code ResponseStatusException}: o texto é nosso, vai em
 *       {@code detail}.
 *   <li>Violação de chave estrangeira: 409 com texto fixo (apagar algo de que outra tabela depende,
 *       como um item com histórico de validação, é conflito, não erro interno).
 *   <li>Erros do MVC (JSON malformado, parâmetro inválido, 404, 405...): tratados pela classe base.
 *   <li>Qualquer outra coisa: 500 genérico com um código de ocorrência. O detalhe fica só no log,
 *       achado por esse código.
 * </ul>
 *
 * O tratador de {@link Exception} fica nesta mesma classe, e não num advice à parte, para a classe
 * base continuar atendendo o que é dela antes do genérico.
 */
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

  private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

  /** SQLSTATE 23503 = foreign_key_violation. */
  public static final String FOREIGN_KEY_VIOLATION = "23503";

  /** SQLSTATE 23505 = unique_violation. */
  public static final String UNIQUE_VIOLATION = "23505";

  static final String GENERIC_BAD_REQUEST = "Requisição inválida.";
  static final String GENERIC_INTERNAL_ERROR =
      "Erro interno. Informe o código de ocorrência ao suporte.";

  @ExceptionHandler(InvalidInputException.class)
  public ProblemDetail handleInvalidInput(InvalidInputException e) {
    return badRequest(e.getMessage());
  }

  /**
   * Um IllegalArgumentException que não é nosso (Spring Data, Hibernate, JDK) tem texto interno: o
   * cliente só fica sabendo que a requisição foi recusada.
   */
  @ExceptionHandler(IllegalArgumentException.class)
  public ProblemDetail handleIllegalArgument() {
    return badRequest(GENERIC_BAD_REQUEST);
  }

  @ExceptionHandler(DataIntegrityViolationException.class)
  public ProblemDetail handleDataIntegrity(
      DataIntegrityViolationException e, HttpServletRequest request) {
    if (!hasSqlState(e, FOREIGN_KEY_VIOLATION)) {
      return internalError(e, request);
    }

    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT,
            "O registro possui dependências (por exemplo, histórico de validação) e não pode ser"
                + " excluído.");
    problem.setTitle("Conflito com dados relacionados");
    return problem;
  }

  /**
   * Duas requisições disputaram o mesmo dado (versão desatualizada, linha já apagada por outra,
   * deadlock): é conflito com o estado atual, a pessoa tenta de novo, e não erro interno.
   */
  @ExceptionHandler(ConcurrencyFailureException.class)
  public ProblemDetail handleConcurrencyFailure(ConcurrencyFailureException e) {
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT,
            "Outra operação alterou estes dados ao mesmo tempo. Recarregue e tente de novo.");
    problem.setTitle("Conflito com outra operação");
    return problem;
  }

  @ExceptionHandler(Exception.class)
  public ProblemDetail handleUnexpected(Exception e, HttpServletRequest request) {
    return internalError(e, request);
  }

  private static ProblemDetail badRequest(String detail) {
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
    problem.setTitle("Requisição inválida");
    return problem;
  }

  /**
   * Responde 500 sem texto de exceção e registra o resumo: ocorrência, rota, classe da exceção,
   * classe da causa raiz e SQLSTATE. Mensagem e SQL ficam de fora (podem trazer nome de tabela,
   * constraint ou dado do usuário); a pilha completa só aparece em DEBUG.
   */
  private static ProblemDetail internalError(Exception e, HttpServletRequest request) {
    String occurrenceId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    Throwable root = rootCause(e);
    log.error(
        "Erro interno [ocorrencia={}] {} {}: {} (causa raiz: {}, sqlState={})",
        occurrenceId,
        request.getMethod(),
        request.getRequestURI(),
        e.getClass().getName(),
        root.getClass().getName(),
        sqlState(e));
    if (log.isDebugEnabled()) {
      log.debug("Pilha da ocorrência {}", occurrenceId, e);
    }

    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, GENERIC_INTERNAL_ERROR);
    problem.setTitle("Erro interno");
    problem.setProperty("occurrenceId", occurrenceId);
    return problem;
  }

  public static boolean hasSqlState(Throwable error, String sqlState) {
    return sqlState.equals(sqlState(error));
  }

  /** SQLSTATE da primeira {@link SQLException} na cadeia de causas, ou {@code null}. */
  private static String sqlState(Throwable error) {
    for (Throwable cause = error; cause != null; cause = nextCause(cause)) {
      if (cause instanceof SQLException sql) {
        return sql.getSQLState();
      }
    }
    return null;
  }

  private static Throwable rootCause(Throwable error) {
    Throwable root = error;
    for (Throwable next = nextCause(root); next != null; next = nextCause(root)) {
      root = next;
    }
    return root;
  }

  private static Throwable nextCause(Throwable error) {
    Throwable cause = error.getCause();
    return cause == error ? null : cause;
  }
}
