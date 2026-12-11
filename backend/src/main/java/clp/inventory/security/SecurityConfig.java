package clp.inventory.security;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.web.cors.CorsConfigurationSource;

@Configuration
public class SecurityConfig {

  private final SecurityFilter securityFilter;
  private final CorsConfigurationSource corsConfigurationSource;

  public SecurityConfig(
      SecurityFilter securityFilter, CorsConfigurationSource corsConfigurationSource) {
    this.securityFilter = securityFilter;
    this.corsConfigurationSource = corsConfigurationSource;
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .cors(cors -> cors.configurationSource(corsConfigurationSource))
        // Autenticação é só por Bearer: sessão persistida somada a CSRF desabilitado
        // e CORS aberto a qualquer origem seria o que abriria espaço para CSRF de verdade.
        // As origens permitidas vêm do bean CorsConfigurationSource (CorsConfig).
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(
            auth -> {
              auth
                  // Sem isto, o encaminhamento para /error de qualquer exceção não
                  // tratada é barrado e o cliente recebe 403 vazio no lugar do 500.
                  .requestMatchers("/error")
                  .permitAll()
                  // Endpoints do Actuator (health e prometheus) existem só na porta de
                  // gerenciamento,
                  // que a VM publica em loopback. O EndpointRequest casa apenas nessa porta: na
                  // porta pública da API continua valendo anyRequest().authenticated().
                  .requestMatchers(EndpointRequest.toAnyEndpoint())
                  .permitAll()
                  // Sem HttpMethod: o preflight OPTIONS precisa casar também.
                  .requestMatchers("/auth/google", "/auth/login")
                  .permitAll()
                  // Documentação OpenAPI (contrato e Swagger UI): pública, para quem integra a API
                  // poder lê-la antes de ter um token. Os endpoints em si seguem protegidos.
                  .requestMatchers(
                      "/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**")
                  .permitAll();
              auth.anyRequest().authenticated();
            })
        // Sem credencial, ou sem permissão, o Spring Security respondia pelo encaminhamento a
        // /error (página "Whitelabel" ou JSON do framework). Aqui a resposta é RFC 7807 com texto
        // fixo. Sem token o status continua 403, como sempre foi, para não mudar o contrato.
        .exceptionHandling(
            handling ->
                handling
                    .authenticationEntryPoint(
                        (request, response, authException) ->
                            ProblemResponses.write(
                                response,
                                HttpServletResponse.SC_FORBIDDEN,
                                "Forbidden",
                                "Acesso negado. Informe um token de sessão válido."))
                    .accessDeniedHandler(
                        (request, response, accessDeniedException) ->
                            ProblemResponses.write(
                                response,
                                HttpServletResponse.SC_FORBIDDEN,
                                "Forbidden",
                                "Acesso negado.")))
        .addFilterBefore(securityFilter, BasicAuthenticationFilter.class);

    return http.build();
  }
}
