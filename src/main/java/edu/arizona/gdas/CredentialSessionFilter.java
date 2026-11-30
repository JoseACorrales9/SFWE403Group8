package edu.arizona.gdas;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/** Every real account session expires on the next request after any password update. */
final class CredentialSessionFilter extends OncePerRequestFilter {
    private final JdbcTemplate db;
    CredentialSessionFilter(JdbcTemplate db) { this.db = db; }
    @Override protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AccountPrincipal principal) {
            var hashes = db.queryForList("SELECT password_hash FROM accounts WHERE username=?", String.class, principal.username());
            boolean current = hashes.size() == 1 && MessageDigest.isEqual(principal.credentialVersion().getBytes(StandardCharsets.UTF_8), AdmissionsService.digest(hashes.get(0)).getBytes(StandardCharsets.UTF_8));
            if (!current) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
                response.sendError(401, "Credentials changed. Sign in again.");
                return;
            }
        }
        chain.doFilter(request, response);
    }
}

