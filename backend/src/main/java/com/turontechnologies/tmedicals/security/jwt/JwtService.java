package com.turontechnologies.tmedicals.security.jwt;

import com.turontechnologies.tmedicals.config.AppProperties;
import com.turontechnologies.tmedicals.security.UserKind;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/** Issues and checks short-lived access tokens. Refresh tokens are opaque and live in the database. */
@Service
public class JwtService {

    private static final String KIND = "kind";
    private static final String HOSPITAL = "hid";
    private static final String SESSION = "sid";

    private final SecretKey key;
    private final Duration ttl;
    private final Clock clock;

    public JwtService(AppProperties props, Clock clock) {
        this.key = Keys.hmacShaKeyFor(props.security().jwt().secret().getBytes(StandardCharsets.UTF_8));
        this.ttl = props.security().jwt().accessTokenTtl();
        this.clock = clock;
    }

    public record AccessClaims(String userId, UserKind kind, String sessionId) {}

    public String issue(String userId, UserKind kind, String hospitalId, String sessionId) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(userId)
                .claim(KIND, kind.label())
                .claim(HOSPITAL, hospitalId)
                .claim(SESSION, sessionId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(ttl)))
                .signWith(key)
                .compact();
    }

    /** Empty when the token is malformed, tampered with or expired. */
    public Optional<AccessClaims> parse(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(key)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            UserKind kind = UserKind.SUPER.label().equals(claims.get(KIND, String.class))
                    ? UserKind.SUPER
                    : UserKind.STAFF;
            return Optional.of(new AccessClaims(claims.getSubject(), kind, claims.get(SESSION, String.class)));
        } catch (JwtException | IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
