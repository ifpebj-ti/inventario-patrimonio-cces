package clp.inventory.config;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.boot.webmvc.error.ErrorController;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

/**
 * Destino do encaminhamento para {@code /error} (erro que o container ou o Spring Security
 * sinalizam sem passar pelo {@link ApiExceptionHandler}). Substitui o {@code BasicErrorController}
 * do Spring Boot, que devolve a página "Whitelabel Error Page" para quem pede HTML e um JSON no
 * formato do framework ({@code timestamp}, {@code path}) para os demais: aqui o corpo é sempre RFC
 * 7807 com texto fixo, qualquer que seja o {@code Accept}, e nada da requisição é ecoado.
 */
@RestController
public class AppErrorController implements ErrorController {

  // Todos os métodos, de propósito: o encaminhamento de erro mantém o método da requisição original
  // (um POST recusado chega aqui como POST). O controlador só devolve texto fixo, sem alterar nada.
  @RequestMapping(
      value = "/error",
      method = {
        RequestMethod.GET,
        RequestMethod.HEAD,
        RequestMethod.POST,
        RequestMethod.PUT,
        RequestMethod.PATCH,
        RequestMethod.DELETE,
        RequestMethod.OPTIONS
      })
  public ResponseEntity<ProblemDetail> error(HttpServletRequest request) {
    HttpStatus status = statusOf(request);
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detailFor(status));
    problem.setTitle(status.getReasonPhrase());
    return ResponseEntity.status(status)
        .contentType(MediaType.APPLICATION_PROBLEM_JSON)
        .body(problem);
  }

  private static HttpStatus statusOf(HttpServletRequest request) {
    Object code = request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
    if (code instanceof Integer value) {
      HttpStatus status = HttpStatus.resolve(value);
      if (status != null && status.isError()) {
        return status;
      }
    }
    return HttpStatus.INTERNAL_SERVER_ERROR;
  }

  private static String detailFor(HttpStatus status) {
    return switch (status) {
      case UNAUTHORIZED -> "Autenticação necessária.";
      case FORBIDDEN -> "Acesso negado.";
      case NOT_FOUND -> "Recurso não encontrado.";
      case METHOD_NOT_ALLOWED -> "Método não permitido para este recurso.";
      default ->
          status.is5xxServerError() ? "Erro interno." : ApiExceptionHandler.GENERIC_BAD_REQUEST;
    };
  }
}
