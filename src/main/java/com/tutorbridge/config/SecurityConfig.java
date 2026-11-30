package com.tutorbridge.config;

import com.tutorbridge.auth.JwtService;
import com.tutorbridge.auth.TokenDenylist;
import com.tutorbridge.common.SecurityProblemHandlers;
import com.tutorbridge.user.Role;
import com.tutorbridge.user.User;
import com.tutorbridge.user.UserRepository;
import java.util.List;
import org.springframework.boot.autoconfigure.security.servlet.PathRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Configures stateless JWT resource-server security, role URL rules, BCrypt(12), and CSP headers.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private final UserRepository userRepository;
    private final TokenDenylist tokenDenylist;
    private final SecurityProblemHandlers securityProblemHandlers;

    public SecurityConfig(
            UserRepository userRepository,
            TokenDenylist tokenDenylist,
            SecurityProblemHandlers securityProblemHandlers) {
        this.userRepository = userRepository;
        this.tokenDenylist = tokenDenylist;
        this.securityProblemHandlers = securityProblemHandlers;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
                .headers(headers -> headers.contentSecurityPolicy(
                        csp -> csp.policyDirectives("script-src 'self'")))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(PathRequest.toStaticResources().atCommonLocations()).permitAll()
                        .requestMatchers("/", "/index.html", "/login.html", "/register.html", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/register", "/api/auth/login").permitAll()
                        .requestMatchers("/swagger-ui.html", "/swagger-ui/**", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/prometheus").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().authenticated())
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint(securityProblemHandlers)
                        .accessDeniedHandler(securityProblemHandlers))
                .oauth2ResourceServer(oauth2 -> oauth2
                        .authenticationEntryPoint(securityProblemHandlers)
                        .accessDeniedHandler(securityProblemHandlers)
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));

        return http.build();
    }

    @Bean
    public static PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    private Converter<Jwt, AbstractAuthenticationToken> jwtAuthenticationConverter() {
        return jwt -> {
            String jti = jwt.getId();
            if (jti == null || jti.isBlank() || tokenDenylist.isRevoked(jti)) {
                throw new DisabledException("Please sign in to continue.");
            }

            Long userId = parseUserId(jwt);
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new DisabledException("Please sign in to continue."));
            if (user.isSuspended()) {
                throw new DisabledException("Your account has been suspended.");
            }

            Role role = parseRole(jwt);
            List<SimpleGrantedAuthority> authorities = List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
            return new JwtAuthenticationToken(jwt, authorities, String.valueOf(userId));
        };
    }

    private static Long parseUserId(Jwt jwt) {
        try {
            return JwtService.userId(jwt);
        } catch (RuntimeException ex) {
            throw new DisabledException("Please sign in to continue.");
        }
    }

    private static Role parseRole(Jwt jwt) {
        try {
            return JwtService.role(jwt);
        } catch (RuntimeException ex) {
            throw new DisabledException("Please sign in to continue.");
        }
    }
}
