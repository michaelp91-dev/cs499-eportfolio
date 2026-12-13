import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Login sessions kept in memory on the server.
 * A token is random and is not derived from the user id, so the phone cannot
 * guess or edit it to act as another account. The server looks up the user
 * from the token on every protected request.
 */
public final class SessionTokens {

    private static final int TOKEN_BYTES = 32;

    private static final class Session {
        private final long userId;
        private final Instant expires;

        private Session(long userId, Instant expires) {
            this.userId = userId;
            this.expires = expires;
        }
    }

    private final SecureRandom random = new SecureRandom();
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Duration lifetime;
    private final Clock clock;

    public SessionTokens(Duration lifetime) {
        this(lifetime, Clock.systemUTC());
    }

    public SessionTokens(Duration lifetime, Clock clock) {
        this.lifetime = lifetime;
        this.clock = clock;
    }

    /**
     * @return a new token that stands for this user
     */
    public String issue(long userId) {
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = HexFormat.of().formatHex(bytes);
        sessions.put(token, new Session(userId, clock.instant().plus(lifetime)));
        return token;
    }

    /**
     * @return the user id for a live token, or -1 when the token is missing, unknown, or expired
     */
    public long userIdFor(String token) {
        if (token == null || token.isEmpty()) {
            return -1;
        }
        Session session = sessions.get(token);
        if (session == null) {
            return -1;
        }
        if (!clock.instant().isBefore(session.expires)) {
            sessions.remove(token);
            return -1;
        }
        return session.userId;
    }

    public void revoke(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }
}
