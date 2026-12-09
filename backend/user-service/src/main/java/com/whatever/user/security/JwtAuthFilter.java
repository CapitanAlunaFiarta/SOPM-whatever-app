package com.whatever.user.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/**
 * Citește "Authorization: Bearer ..." și autentifică cererea dacă token-ul de sesiune e valid.
 * Un cont cu ban primește 403 (cu motivul și perioada) la orice, în afară de propriul cont și deconectare.
 */
public class JwtAuthFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final BanList bans;

    public JwtAuthFilter(JwtService jwtService, BanList bans) {
        this.jwtService = jwtService;
        this.bans = bans;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
            Optional<AuthUser> user = jwtService.parseAccess(header.substring(7).trim());
            if (user.isPresent()) {
                Optional<BanList.Ban> ban = allowedWhileBanned(request) ? Optional.empty() : bans.active(user.get().email());
                if (ban.isPresent()) {
                    SecurityConfig.writeBanned(request, response, ban.get());
                    return;
                }
                var authentication = new UsernamePasswordAuthenticationToken(
                        user.get(), null, List.of(new SimpleGrantedAuthority("ROLE_" + user.get().role())));
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        chain.doFilter(request, response);
    }

    /** Cu ban: aplicația arată doar pagina de ban (din /users/me) și se poate deconecta. */
    private static boolean allowedWhileBanned(HttpServletRequest request) {
        String path = request.getRequestURI();
        return "GET".equals(request.getMethod()) ? "/api/users/me".equals(path)
                : "POST".equals(request.getMethod()) && ("/api/users/logout".equals(path) || "/api/push/unsubscribe".equals(path));
    }
}
