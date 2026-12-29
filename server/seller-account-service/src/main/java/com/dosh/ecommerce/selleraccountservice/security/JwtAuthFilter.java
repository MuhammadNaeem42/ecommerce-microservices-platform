package com.dosh.ecommerce.selleraccountservice.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Accepts JWTs issued by authentication-service (shared JWT_SECRET) and maps their "roles" claim. The public
 * display name ("First L.", claim "name") and the account id (claim "uid") are kept as the authentication's details.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(JwtAuthFilter.class);

    private final SecretKey key;

    public JwtAuthFilter(@Value("${security.jwt.secret:}") String secret) {
        if (secret == null || secret.trim().length() < 32) {
            log.warn("JWT_SECRET is missing or shorter than 32 characters: nobody can sign in to this service.");
            this.key = null;
        } else {
            this.key = Keys.hmacShaKeyFor(secret.trim().getBytes(StandardCharsets.UTF_8));
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (key != null && header != null && header.startsWith("Bearer ")) {
            try {
                Claims claims = Jwts.parser().verifyWith(key).build()
                        .parseSignedClaims(header.substring(7).trim()).getPayload();
                List<GrantedAuthority> authorities = claims.get("roles") instanceof List<?> roles
                        ? roles.stream().map(r -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + r)).toList()
                        : List.of();
                UsernamePasswordAuthenticationToken auth =
                        new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities);
                auth.setDetails(new TokenDetails(claims.get("name") instanceof String s && !s.isBlank() ? s.strip() : null,
                        claims.get("uid") instanceof Number n ? n.longValue() : null));
                SecurityContextHolder.getContext().setAuthentication(auth);
            } catch (JwtException | IllegalArgumentException e) {
                log.debug("Ignoring invalid JWT: {}", e.getMessage());
            }
        }
        chain.doFilter(request, response);
    }

    /** From the token: the public display name and the account's id (either may be missing). */
    public record TokenDetails(String name, Long userId) {
    }
}
