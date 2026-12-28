package binhjeremy.bankappspringcore.config;

import binhjeremy.bankappspringcore.models.Account;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Objects;

@Component
public class JwtUtil {
    @Value("${jwt.secret}")
    private String secret_key;
    private SecretKey key;

    @PostConstruct
    public void init() {
        // Explicit charset: the derived key (and so every token) must not depend on the platform default.
        this.key = Keys.hmacShaKeyFor(secret_key.getBytes(StandardCharsets.UTF_8));
    }
    static final String TOKEN_VERSION_CLAIM = "ver";

    public String generateToken(String username) {
        return generateToken(username, 0);
    }

    public String generateToken(String username, int tokenVersion) {
        return Jwts.builder()
                .subject(username)
                .claim(TOKEN_VERSION_CLAIM, tokenVersion)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + 1000 * 60 * 60 * 10)) // 10 giờ
                .signWith(key)
                .compact();
    }

    public String extractUsername(String token) {
        return Jwts.parser().verifyWith(key).build()
                .parseSignedClaims(token).getPayload().getSubject();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        try {
            // The parser rejects bad signatures and expired tokens by throwing.
            Claims claims = Jwts.parser().verifyWith(key).build().parseSignedClaims(token).getPayload();
            if (!userDetails.getUsername().equals(claims.getSubject())) {
                return false;
            }
            if (userDetails instanceof Account account) {
                // Revocation: tokens from before the last password change / "log out everywhere" no longer
                // match. Tokens issued before versioning existed carry no claim and count as version 0.
                Integer tokenVersion = claims.get(TOKEN_VERSION_CLAIM, Integer.class);
                return Objects.requireNonNullElse(tokenVersion, 0) == account.getTokenVersion();
            }
            return true;
        } catch (JwtException | IllegalArgumentException ex) {
            return false;
        }
    }
}
