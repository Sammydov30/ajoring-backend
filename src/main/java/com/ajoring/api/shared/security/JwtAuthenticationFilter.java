package com.ajoring.api.shared.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jws;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Reads a {@code Bearer} access token, and on a valid signature populates the
 * security context with the caller and their authorities. An absent or invalid
 * token leaves the request anonymous; the authorization rules then decide.
 *
 * <p>Not a {@code @Component}: it is wired into the security chain by
 * {@link SecurityConfig}, which avoids double registration as a servlet filter.
 */
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;

    public JwtAuthenticationFilter(JwtService jwtService) {
        this.jwtService = jwtService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            authenticate(header.substring(BEARER_PREFIX.length()), request);
        }
        chain.doFilter(request, response);
    }

    @SuppressWarnings("unchecked")
    private void authenticate(String token, HttpServletRequest request) {
        try {
            Jws<Claims> jws = jwtService.parse(token);
            Claims claims = jws.getPayload();
            Long userId = Long.valueOf(claims.getSubject());
            String email = claims.get("email", String.class);
            List<String> roleNames = claims.get("roles", List.class);
            Set<String> roles = roleNames == null ? Set.of() : Set.copyOf(roleNames);

            var authorities = roles.stream()
                    .map(name -> new SimpleGrantedAuthority("ROLE_" + name))
                    .collect(Collectors.toSet());

            var principal = new AuthPrincipal(userId, email, roles);
            var authentication = new UsernamePasswordAuthenticationToken(principal, null, authorities);
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);
        } catch (JwtException | IllegalArgumentException ex) {
            // Invalid/expired token: stay anonymous. Do not leak the reason.
            SecurityContextHolder.clearContext();
        }
    }
}
