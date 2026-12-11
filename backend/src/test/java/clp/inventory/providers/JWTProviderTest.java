package clp.inventory.providers;

import static org.assertj.core.api.Assertions.assertThat;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Um token só é aceito se trouxer tudo o que a revogação de sessão precisa. */
class JWTProviderTest {

  private static final String SECRET = "test-secret-de-pelo-menos-32-bytes-aqui";

  private final JWTProvider provider = newProvider();

  private static JWTProvider newProvider() {
    var provider = new JWTProvider();
    ReflectionTestUtils.setField(provider, "secretKey", SECRET);
    ReflectionTestUtils.setField(provider, "ttl", Duration.ofHours(1));
    return provider;
  }

  private static com.auth0.jwt.JWTCreator.Builder builder() {
    return JWT.create()
        .withIssuer("inventory")
        .withSubject("7")
        .withJWTId(UUID.randomUUID().toString())
        .withClaim("ver", 3)
        .withExpiresAt(Instant.now().plus(Duration.ofHours(1)));
  }

  private static String sign(com.auth0.jwt.JWTCreator.Builder builder) {
    return builder.sign(Algorithm.HMAC256(SECRET));
  }

  @Test
  void aTokenIssuedHereIsParsedBackWithOrWithoutTheBearerPrefix() {
    String token = provider.issue(42, 5);

    var parsed = provider.parse("Bearer " + token);

    assertThat(parsed).isPresent();
    assertThat(parsed.get().userId()).isEqualTo(42);
    assertThat(parsed.get().version()).isEqualTo(5);
    assertThat(provider.parse(token)).isPresent();
  }

  @Test
  void tokensWithoutSubjectJtiVersionOrExpirationAreRejected() {
    String semSubject = sign(builder().withSubject(null));
    String semJti = sign(builder().withJWTId(null));
    String semVersao = sign(builder().withClaim("ver", (Integer) null));
    String versaoAusente =
        sign(
            JWT.create()
                .withIssuer("inventory")
                .withSubject("7")
                .withJWTId("jti")
                .withExpiresAt(Instant.now().plusSeconds(60)));
    String semExpiracao =
        sign(
            JWT.create()
                .withIssuer("inventory")
                .withSubject("7")
                .withJWTId("jti")
                .withClaim("ver", 1));
    String subjectNaoNumerico = sign(builder().withSubject("abc"));

    for (String token :
        new String[] {
          semSubject, semJti, semVersao, versaoAusente, semExpiracao, subjectNaoNumerico
        }) {
      assertThat(provider.parse(token)).isEmpty();
    }
  }

  @Test
  void wrongIssuerSignatureOrGarbageAreRejected() {
    String outroEmissor = sign(builder().withIssuer("outro"));
    String outraChave = builder().sign(Algorithm.HMAC256("outra-chave-de-pelo-menos-32-bytes-ok"));
    String expirado = sign(builder().withExpiresAt(Instant.now().minusSeconds(60)));

    for (String token : new String[] {outroEmissor, outraChave, expirado, "lixo"}) {
      assertThat(provider.parse(token)).isEmpty();
    }
  }
}
