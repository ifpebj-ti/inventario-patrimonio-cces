package clp.inventory.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import clp.inventory.dto.GoogleAuthDto;
import clp.inventory.dto.LoginDto;
import clp.inventory.providers.JWTProvider;
import clp.inventory.providers.SessionToken;
import clp.inventory.service.AuthenticatedUserService;
import clp.inventory.service.UserService;
import clp.inventory.service.auth.AuthenticationService;
import clp.inventory.service.auth.LoginAttemptLimiter;
import clp.inventory.service.auth.SessionService;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import javax.security.sasl.AuthenticationException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;

/**
 * Ramos de entrada do AuthController que a camada HTTP não alcança: corpo sem os campos, bloqueio
 * por tentativas, cabeçalho malformado e sessão já encerrada.
 */
class AuthControllerTest {

  private final AuthenticationService authenticationService = mock(AuthenticationService.class);
  private final UserService userService = mock(UserService.class);
  private final AuthenticatedUserService authenticatedUserService =
      mock(AuthenticatedUserService.class);
  private final LoginAttemptLimiter limiter = mock(LoginAttemptLimiter.class);
  private final SessionService sessionService = mock(SessionService.class);
  private final JWTProvider jwtProvider = mock(JWTProvider.class);

  private final AuthController controller =
      new AuthController(
          authenticationService,
          userService,
          authenticatedUserService,
          limiter,
          sessionService,
          jwtProvider);

  @Test
  void googleLoginWithoutCredentialIsABadRequestAndNeverCallsTheService() throws Exception {
    for (GoogleAuthDto dto :
        new GoogleAuthDto[] {null, new GoogleAuthDto(null), new GoogleAuthDto("  ")}) {
      var response = controller.loginWithGoogle(dto);

      assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(response.getBody()).isEqualTo("Missing Google credential");
    }
    verify(authenticationService, never()).authenticateWithGoogle(any());
  }

  @Test
  void googleLoginRejectedByTheServiceIsUnauthorizedWithASingleMessage() throws Exception {
    when(authenticationService.authenticateWithGoogle(any()))
        .thenThrow(new AuthenticationException("detalhe interno"));

    var response = controller.loginWithGoogle(new GoogleAuthDto("token"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody()).isEqualTo("Invalid Google token");
  }

  @Test
  void passwordLoginWithAnyMissingFieldIsABadRequest() throws Exception {
    LoginDto[] invalid = {
      null,
      new LoginDto(null, "senha"),
      new LoginDto("  ", "senha"),
      new LoginDto("admin", null),
      new LoginDto("admin", " ")
    };

    for (LoginDto dto : invalid) {
      var response = controller.loginWithPassword(dto);

      assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(response.getBody()).isEqualTo("Missing credentials");
    }
    verify(authenticationService, never()).authenticateWithPassword(any());
  }

  @Test
  void blockedUserGetsTooManyAttemptsWithRetryAfterRoundedUp() throws Exception {
    when(limiter.blockedFor("admin")).thenReturn(Optional.of(Duration.ofMillis(1500)));
    when(limiter.blockedFor("quase")).thenReturn(Optional.of(Duration.ZERO));

    var blocked = controller.loginWithPassword(new LoginDto("admin", "senha"));
    var almostFree = controller.loginWithPassword(new LoginDto("quase", "senha"));

    assertThat(blocked.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
    assertThat(blocked.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("2");
    assertThat(almostFree.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
    verify(authenticationService, never()).authenticateWithPassword(any());
  }

  @Test
  void wrongPasswordRecordsTheFailureAndAnswersWithASingleMessage() throws Exception {
    when(limiter.blockedFor("admin")).thenReturn(Optional.empty());
    when(authenticationService.authenticateWithPassword(any()))
        .thenThrow(new AuthenticationException("senha errada"));

    var response = controller.loginWithPassword(new LoginDto("admin", "errada"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody()).isEqualTo("Invalid credentials");
    verify(limiter).recordFailure("admin");
  }

  @Test
  void meWithAMalformedHeaderOrAFailingLookupIsABadRequest() {
    when(userService.getCurrentUser("Bearer ruim")).thenThrow(new IllegalStateException("x"));

    var semBearer = controller.getAuthenticatedUser("Basic abc");
    var nulo = controller.getAuthenticatedUser(null);
    var tokenRuim = controller.getAuthenticatedUser("Bearer ruim");

    for (var response : new Object[] {semBearer, nulo, tokenRuim}) {
      var typed = (org.springframework.http.ResponseEntity<?>) response;
      assertThat(typed.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
      assertThat(typed.getBody()).isEqualTo("Invalid authorization header");
    }
  }

  @Test
  void logoutWithATokenThatIsNotAcceptedIsUnauthorized() {
    when(jwtProvider.parse("Bearer velho")).thenReturn(Optional.empty());

    var response = controller.logout("Bearer velho");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    verify(sessionService, never()).logout(any());
  }

  @Test
  void logoutWithAValidTokenEndsTheSession() {
    var token = new SessionToken(1L, "jti", 0, Instant.now().plusSeconds(60));
    when(jwtProvider.parse("Bearer ok")).thenReturn(Optional.of(token));

    var response = controller.logout("Bearer ok");

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
    verify(sessionService).logout(token);
  }
}
