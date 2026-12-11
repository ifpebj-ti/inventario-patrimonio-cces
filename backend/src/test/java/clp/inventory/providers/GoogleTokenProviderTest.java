package clp.inventory.providers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import javax.security.sasl.AuthenticationException;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * A assinatura e o iss/aud/exp ficam por conta do Nimbus; aqui se testa o que o provider decide
 * depois da decodificação (e-mail verificado, nome, tamanho) com o decoder substituído.
 */
class GoogleTokenProviderTest {

  private static final String JWKS = "http://localhost:1/jwks";

  private static GoogleTokenProvider providerWith(String clientId, JwtDecoder decoder) {
    var provider = new GoogleTokenProvider(clientId, JWKS);
    ReflectionTestUtils.setField(provider, "decoder", decoder);
    return provider;
  }

  private static Jwt jwt(Map<String, Object> extraClaims) {
    Map<String, Object> claims = new HashMap<>();
    claims.put("sub", "google-sub-1");
    claims.putAll(extraClaims);
    return new Jwt(
        "token", Instant.now(), Instant.now().plusSeconds(60), Map.of("alg", "RS256"), claims);
  }

  private static GoogleTokenProvider providerReturning(Map<String, Object> claims) {
    JwtDecoder decoder = mock(JwtDecoder.class);
    when(decoder.decode("credential")).thenReturn(jwt(claims));
    return providerWith("client-id", decoder);
  }

  @Test
  void blankOrMissingClientIdFailsExplicitlyInsteadOfLookingLikeABadToken() {
    for (String clientId : new String[] {null, "", "   "}) {
      var provider = providerWith(clientId, mock(JwtDecoder.class));

      assertThatThrownBy(() -> provider.verify("credential"))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("client-id");
    }
  }

  @Test
  void verifiedEmailWithNameReturnsTheUser() throws Exception {
    var provider =
        providerReturning(
            Map.of("email", "ana@ifpe.edu.br", "email_verified", true, "name", "Ana Souza"));

    var user = provider.verify("credential");

    assertThat(user.sub()).isEqualTo("google-sub-1");
    assertThat(user.email()).isEqualTo("ana@ifpe.edu.br");
    assertThat(user.name()).isEqualTo("Ana Souza");
  }

  @Test
  void emailVerifiedAsStringTrueIsAccepted() throws Exception {
    var provider =
        providerReturning(
            Map.of("email", "ana@ifpe.edu.br", "email_verified", "true", "name", "Ana"));

    assertThat(provider.verify("credential").email()).isEqualTo("ana@ifpe.edu.br");
  }

  @Test
  void missingOrBlankNameFallsBackToTheEmail() throws Exception {
    var semNome = providerReturning(Map.of("email", "a@ifpe.edu.br", "email_verified", true));
    var nomeEmBranco =
        providerReturning(Map.of("email", "b@ifpe.edu.br", "email_verified", true, "name", " "));

    assertThat(semNome.verify("credential").name()).isEqualTo("a@ifpe.edu.br");
    assertThat(nomeEmBranco.verify("credential").name()).isEqualTo("b@ifpe.edu.br");
  }

  @Test
  void longNameIsTruncatedToTheColumnSize() throws Exception {
    var provider =
        providerReturning(
            Map.of("email", "a@ifpe.edu.br", "email_verified", true, "name", "N".repeat(150)));

    assertThat(provider.verify("credential").name()).hasSize(100);
  }

  @Test
  void missingBlankOrUnverifiedEmailIsRejected() {
    var semEmail = providerReturning(Map.of("email_verified", true));
    var emailEmBranco = providerReturning(Map.of("email", " ", "email_verified", true));
    var naoVerificado =
        providerReturning(Map.of("email", "a@ifpe.edu.br", "email_verified", false));
    var semClaimDeVerificacao = providerReturning(Map.of("email", "a@ifpe.edu.br"));

    for (var provider :
        new GoogleTokenProvider[] {semEmail, emailEmBranco, naoVerificado, semClaimDeVerificacao}) {
      assertThatThrownBy(() -> provider.verify("credential"))
          .isInstanceOf(AuthenticationException.class)
          .hasMessageContaining("not verified");
    }
  }

  @Test
  void invalidTokenBecomesAnAuthenticationException() {
    JwtDecoder decoder = mock(JwtDecoder.class);
    when(decoder.decode("ruim")).thenThrow(new BadJwtException("assinatura inválida"));
    var provider = providerWith("client-id", decoder);

    assertThatThrownBy(() -> provider.verify("ruim"))
        .isInstanceOf(AuthenticationException.class)
        .hasMessageContaining("Invalid Google ID token");
  }
}
