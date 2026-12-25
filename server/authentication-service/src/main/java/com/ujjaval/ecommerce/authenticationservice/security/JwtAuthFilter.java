package com.ujjaval.ecommerce.authenticationservice.security;

import com.ujjaval.ecommerce.authenticationservice.dao.UserInfoRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

/**
 * Authenticates "Authorization: Bearer" requests. The account is re-read from the database, so a role
 * change or a disabled account takes effect here immediately rather than when the token expires.
 */
@Component
public class JwtAuthFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final UserInfoRepository users;

    public JwtAuthFilter(JwtService jwtService, UserInfoRepository users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            jwtService.usernameOf(header.substring(7).trim())
                    .flatMap(users::findByUsername)
                    .filter(user -> !user.isDisabled())
                    .ifPresent(user -> SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(user.getUsername(), null,
                                    List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().name())))));
        }
        chain.doFilter(request, response);
    }
}
