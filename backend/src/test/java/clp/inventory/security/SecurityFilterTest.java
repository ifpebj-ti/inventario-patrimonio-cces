package clp.inventory.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import clp.inventory.model.User;
import clp.inventory.providers.JWTProvider;
import clp.inventory.providers.SessionToken;
import clp.inventory.repository.UserRepository;
import clp.inventory.service.auth.SessionService;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/** Decisões do filtro de sessão que dependem do estado do usuário e da lista de revogação. */
class SecurityFilterTest {

  private final JWTProvider jwtProvider = mock(JWTProvider.class);
  private final UserRepository userRepository = mock(UserRepository.class);
  private final SessionService sessionService = mock(SessionService.class);
  private final SecurityFilter filter =
      new SecurityFilter(jwtProvider, userRepository, sessionService);

  @AfterEach
  void clearContext() {
    SecurityContextHolder.clearContext();
  }

  private static SessionToken token(int version) {
    return new SessionToken(7L, "jti", version, Instant.now().plusSeconds(60));
  }

  private MockHttpServletResponse run(MockHttpServletRequest request) throws Exception {
    var response = new MockHttpServletResponse();
    filter.doFilter(request, response, new MockFilterChain());
    return response;
  }

  private static MockHttpServletRequest bearer() {
    var request = new MockHttpServletRequest("GET", "/inventory/1");
    request.setServletPath("/inventory/1");
    request.addHeader("Authorization", "Bearer abc");
    return request;
  }

  private static User user(boolean active, int version) {
    User user = mock(User.class);
    when(user.isActive()).thenReturn(active);
    when(user.getTokenVersion()).thenReturn(version);
    return user;
  }

  @Test
  void publicRoutesSkipTheFilter() {
    for (String path :
        new String[] {
          "/auth/google",
          "/auth/login",
          "/actuator/health",
          "/v3/api-docs",
          "/swagger-ui/index.html"
        }) {
      var request = new MockHttpServletRequest("GET", path);
      request.setServletPath(path);
      assertThat(filter.shouldNotFilter(request)).as(path).isTrue();
    }
    var protectedRoute = new MockHttpServletRequest("GET", "/auth/me");
    protectedRoute.setServletPath("/auth/me");
    assertThat(filter.shouldNotFilter(protectedRoute)).isFalse();
  }

  @Test
  void withoutABearerHeaderTheRequestPassesUnauthenticated() throws Exception {
    var semHeader = new MockHttpServletRequest("GET", "/x");
    var basic = new MockHttpServletRequest("GET", "/x");
    basic.addHeader("Authorization", "Basic abc");

    assertThat(run(semHeader).getStatus()).isEqualTo(200);
    assertThat(run(basic).getStatus()).isEqualTo(200);
    assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
  }

  @Test
  void invalidTokenInactiveAccountAndStaleVersionAreRejected() throws Exception {
    when(jwtProvider.parse("Bearer abc")).thenReturn(Optional.empty());
    assertThat(run(bearer()).getStatus()).isEqualTo(401);

    when(jwtProvider.parse("Bearer abc")).thenReturn(Optional.of(token(1)));
    User inativo = user(false, 1);
    when(userRepository.findById(7L)).thenReturn(Optional.of(inativo));
    assertThat(run(bearer()).getContentAsString()).contains("Conta desativada");

    User versaoNova = user(true, 2);
    when(userRepository.findById(7L)).thenReturn(Optional.of(versaoNova));
    assertThat(run(bearer()).getContentAsString()).contains("Sessão encerrada");
  }

  @Test
  void revokedSessionIsRejectedEvenWhenTheUserIsUnknown() throws Exception {
    var token = token(1);
    when(jwtProvider.parse("Bearer abc")).thenReturn(Optional.of(token));
    when(userRepository.findById(7L)).thenReturn(Optional.empty());
    when(sessionService.isRevoked(token)).thenReturn(true);

    assertThat(run(bearer()).getContentAsString()).contains("Sessão encerrada");
  }

  @Test
  void validSessionAuthenticatesTheRequest() throws Exception {
    when(jwtProvider.parse("Bearer abc")).thenReturn(Optional.of(token(1)));
    User ativo = user(true, 1);
    when(userRepository.findById(7L)).thenReturn(Optional.of(ativo));

    var request = bearer();
    assertThat(run(request).getStatus()).isEqualTo(200);

    assertThat(request.getAttribute("id_user")).isEqualTo("7");
    assertThat(SecurityContextHolder.getContext().getAuthentication().getName()).isEqualTo("7");
  }

  @Test
  void validSessionWhoseUserRowIsMissingStillPassesWhenNotRevoked() throws Exception {
    when(jwtProvider.parse("Bearer abc")).thenReturn(Optional.of(token(1)));
    when(userRepository.findById(7L)).thenReturn(Optional.empty());

    assertThat(run(bearer()).getStatus()).isEqualTo(200);
  }
}
