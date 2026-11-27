
package com.moagonggu.backend;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import com.moagonggu.backend.auth.KakaoOAuth2UserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.endpoint.OAuth2AccessTokenResponseClient;
import org.springframework.security.oauth2.client.endpoint.OAuth2AuthorizationCodeGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientAuthorizationCodeTokenResponseClient;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.web.cors.*;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import java.util.List;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import com.moagonggu.backend.auth.OAuth2ReturnToResolver;

@Configuration
public class SecurityConfig {
    private final String frontendUrl;

    public SecurityConfig(@Value("${APP_FRONTEND_URL:http://localhost:3000}") String frontendUrl) {
        this.frontendUrl = frontendUrl.replaceAll("/$", "");
    }

    @Bean
    public org.springframework.security.crypto.password.PasswordEncoder passwordEncoder() {
        return new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, ObjectProvider<ClientRegistrationRepository> registrations,
            ObjectProvider<KakaoOAuth2UserService> kakaoUsers,
            ObjectProvider<OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest>> tokenClients,
            ObjectProvider<com.moagonggu.backend.groupbuy.CurrentUserResolver> members) throws Exception {

        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .requestCache(cache -> cache.requestCache(new NullRequestCache()))
            .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/health").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET,"/api/categories").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/auth/email/signup", "/api/auth/email/login",
                    "/api/auth/email/resend", "/api/auth/email/verify").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/auth/me", "/api/auth/csrf",
                    "/oauth2/authorization/kakao", "/oauth2/authorization/naver",
                    "/login/oauth2/code/kakao", "/login/oauth2/code/naver").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/group-buys", "/api/group-buys/*",
                    "/api/group-buys/search/suggestions", "/api/group-buys/search/similar",
                    "/api/group-buys/search/popular").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/profiles/*").permitAll()
                .anyRequest().authenticated()
            )
            .logout(logout -> logout.logoutUrl("/api/auth/logout")
                .invalidateHttpSession(true).clearAuthentication(true).deleteCookies("JSESSIONID")
                .logoutSuccessHandler((request, response, authentication) -> response.setStatus(204)))
            .formLogin(form -> form.disable())
            .httpBasic(basic -> basic.disable());

        if (registrations.getIfAvailable() != null) {
            ClientRegistrationRepository repository = registrations.getObject();
            http.oauth2Login(oauth -> oauth
                .authorizationEndpoint(endpoint ->
                    endpoint.authorizationRequestResolver(new OAuth2ReturnToResolver(repository)))
                .tokenEndpoint(endpoint -> endpoint.accessTokenResponseClient(
                    tokenClients.getIfAvailable(SecurityConfig::socialTokenResponseClient)))
                .userInfoEndpoint(info -> info.userService(kakaoUsers.getObject()))
                .successHandler((request, response, authentication) -> {
                    String target=OAuth2ReturnToResolver.consumeReturnTo(request);
                    if (!members.getObject().requireUser(authentication).isNicknameConfigured())
                        target="/auth/setup-nickname?returnTo="+URLEncoder.encode(target,StandardCharsets.UTF_8);
                    response.sendRedirect(frontendUrl+target);
                })
                .failureHandler((request, response, exception) -> {
                    String returnTo = OAuth2ReturnToResolver.consumeReturnTo(request);
                    String query = returnTo.equals("/") ? "" : "&returnTo="
                        + URLEncoder.encode(returnTo, StandardCharsets.UTF_8);
                    response.sendRedirect(frontendUrl+"/auth/login?login=failed" + query);
                }));
        }

        return http.build();
    }

    private static OAuth2AccessTokenResponseClient<OAuth2AuthorizationCodeGrantRequest> socialTokenResponseClient() {
        RestClientAuthorizationCodeTokenResponseClient client = new RestClientAuthorizationCodeTokenResponseClient();
        client.addParametersConverter(request -> {
            if (!"naver".equals(request.getClientRegistration().getRegistrationId())) return null;
            MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
            parameters.add("state", request.getAuthorizationExchange().getAuthorizationRequest().getState());
            return parameters;
        });
        return client;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(frontendUrl));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Content-Type", "X-CSRF-TOKEN"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
