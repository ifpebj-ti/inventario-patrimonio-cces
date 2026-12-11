package clp.inventory.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

class ApiExceptionHandlerTest {

  private final ApiExceptionHandler handler = new ApiExceptionHandler();
  private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/x/y");

  @Test
  void foreignKeyViolationBecomesAReadableConflictProblem() {
    var error =
        new DataIntegrityViolationException(
            "could not execute statement", new SQLException("violates foreign key", "23503"));

    var problem = handler.handleDataIntegrity(error, request);

    assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    assertThat(problem.getTitle()).isEqualTo("Conflito com dados relacionados");
    assertThat(problem.getDetail()).contains("histórico de validação");
  }

  @Test
  void foreignKeyViolationIsFoundDeepInTheCauseChain() {
    var root = new SQLException("violates foreign key", "23503");
    var error = new DataIntegrityViolationException("outer", new RuntimeException("middle", root));

    assertThat(handler.handleDataIntegrity(error, request).getStatus()).isEqualTo(409);
  }

  @Test
  void otherIntegrityViolationsBecomeAnOpaqueInternalError() {
    var notNull =
        new DataIntegrityViolationException(
            "insert into im_item values (secret)",
            new SQLException("null value in column \"code\" violates not-null", "23502"));
    var noCause = new DataIntegrityViolationException("sem causa");

    for (var error : new DataIntegrityViolationException[] {notNull, noCause}) {
      var problem = handler.handleDataIntegrity(error, request);

      assertThat(problem.getStatus()).isEqualTo(500);
      assertThat(problem.getDetail()).isEqualTo(ApiExceptionHandler.GENERIC_INTERNAL_ERROR);
      assertThat(problem.getProperties()).containsKey("occurrenceId");
    }
  }

  @Test
  void invalidInputKeepsItsAuthoredMessage() {
    var problem = handler.handleInvalidInput(new InvalidInputException("Informe o nome."));

    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.getDetail()).isEqualTo("Informe o nome.");
  }

  @Test
  void plainIllegalArgumentNeverLeaksItsMessage() {
    var problem = handler.handleIllegalArgument();

    assertThat(problem.getStatus()).isEqualTo(400);
    assertThat(problem.getDetail()).isEqualTo(ApiExceptionHandler.GENERIC_BAD_REQUEST);
  }

  @Test
  void unexpectedErrorGetsAnOccurrenceIdAndNoExceptionText() {
    var error = new RuntimeException("select * from im_user where password = 'x'");

    var first = handler.handleUnexpected(error, request);
    var second = handler.handleUnexpected(error, request);

    assertThat(first.getStatus()).isEqualTo(500);
    assertThat(first.getDetail()).doesNotContain("select").doesNotContain("im_user");
    assertThat(first.getProperties()).containsKey("occurrenceId");
    assertThat(first.getProperties().get("occurrenceId"))
        .isNotEqualTo(second.getProperties().get("occurrenceId"));
  }

  @Test
  void concurrencyFailuresBecomeAConflictNeverAnInternalError() {
    var failures =
        new ConcurrencyFailureException[] {
          new org.springframework.orm.ObjectOptimisticLockingFailureException(
              "Row was updated or deleted by another transaction", new RuntimeException("stale")),
          new org.springframework.dao.CannotAcquireLockException("deadlock detected"),
          new org.springframework.dao.PessimisticLockingFailureException("lock timeout")
        };

    for (var failure : failures) {
      assertThat(failure).isInstanceOf(ConcurrencyFailureException.class);
      var problem = handler.handleConcurrencyFailure();

      assertThat(problem.getStatus()).isEqualTo(409);
      assertThat(problem.getDetail()).doesNotContain("Row was updated").doesNotContain("deadlock");
    }
  }

  @Test
  void aCauseChainThatPointsBackToItselfDoesNotLoopForever() {
    var cyclic =
        new RuntimeException("ciclo") {
          @Override
          public synchronized Throwable getCause() {
            return this;
          }
        };

    assertThat(handler.handleUnexpected(cyclic, request).getStatus()).isEqualTo(500);
    assertThat(
            handler
                .handleDataIntegrity(new DataIntegrityViolationException("x", cyclic), request)
                .getStatus())
        .isEqualTo(500);
  }
}
