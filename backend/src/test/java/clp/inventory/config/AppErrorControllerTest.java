package clp.inventory.config;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;

/** Texto fixo por status e queda segura para 500 quando o status do container é inútil. */
class AppErrorControllerTest {

  private final AppErrorController controller = new AppErrorController();

  private static MockHttpServletRequest requestWithStatus(Object status) {
    var request = new MockHttpServletRequest("GET", "/error");
    if (status != null) {
      request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
    }
    return request;
  }

  @Test
  void eachKnownStatusGetsItsFixedDetail() {
    assertThat(controller.error(requestWithStatus(401)).getBody().getDetail())
        .isEqualTo("Autenticação necessária.");
    assertThat(controller.error(requestWithStatus(403)).getBody().getDetail())
        .isEqualTo("Acesso negado.");
    assertThat(controller.error(requestWithStatus(404)).getBody().getDetail())
        .isEqualTo("Recurso não encontrado.");
    assertThat(controller.error(requestWithStatus(405)).getBody().getDetail())
        .isEqualTo("Método não permitido para este recurso.");
  }

  @Test
  void otherClientErrorsGetTheGenericBadRequestText() {
    var response = controller.error(requestWithStatus(409));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
    assertThat(response.getBody().getDetail()).isEqualTo(ApiExceptionHandler.GENERIC_BAD_REQUEST);
  }

  @Test
  void serverErrorsGetTheOpaqueInternalText() {
    var response = controller.error(requestWithStatus(503));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
    assertThat(response.getBody().getDetail()).isEqualTo("Erro interno.");
    assertThat(response.getHeaders().getContentType())
        .isEqualTo(MediaType.APPLICATION_PROBLEM_JSON);
  }

  @Test
  void missingNonErrorUnknownOrNonIntegerStatusFallsBackToInternalServerError() {
    // Sem atributo, status de sucesso, código que o Spring não conhece e tipo errado.
    for (Object status : new Object[] {null, 200, 999, "404"}) {
      var response = controller.error(requestWithStatus(status));

      assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
      assertThat(response.getBody().getDetail()).isEqualTo("Erro interno.");
    }
  }
}
