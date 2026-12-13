import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class SessionTokensTest {

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-12-12T12:00:00Z");

        void advance(Duration amount) {
            now = now.plus(amount);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void aTokenMapsBackToTheUserItWasIssuedFor() {
        SessionTokens sessions = new SessionTokens(Duration.ofHours(1));
        String first = sessions.issue(7);
        String second = sessions.issue(8);

        assertEquals(7, sessions.userIdFor(first));
        assertEquals(8, sessions.userIdFor(second));
        assertNotEquals(first, second);
        assertEquals(64, first.length());
    }

    @Test
    void missingUnknownAndGuessedTokensAreRejected() {
        SessionTokens sessions = new SessionTokens(Duration.ofHours(1));
        sessions.issue(7);

        assertEquals(-1, sessions.userIdFor(null));
        assertEquals(-1, sessions.userIdFor(""));
        assertEquals(-1, sessions.userIdFor("7"));
        assertEquals(-1, sessions.userIdFor("not-a-real-token"));
    }

    @Test
    void aRevokedTokenStopsWorking() {
        SessionTokens sessions = new SessionTokens(Duration.ofHours(1));
        String token = sessions.issue(7);
        sessions.revoke(token);

        assertEquals(-1, sessions.userIdFor(token));
    }

    @Test
    void aTokenExpiresAfterItsLifetime() {
        MovableClock clock = new MovableClock();
        SessionTokens sessions = new SessionTokens(Duration.ofHours(8), clock);
        String token = sessions.issue(7);

        clock.advance(Duration.ofHours(7));
        assertEquals(7, sessions.userIdFor(token));

        clock.advance(Duration.ofHours(1));
        assertEquals(-1, sessions.userIdFor(token));
    }
}
