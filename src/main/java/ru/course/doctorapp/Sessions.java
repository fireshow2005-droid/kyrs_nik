/*
 * ФАЙЛ: Sessions.java — серверные сессии в памяти.
 * КАК РАБОТАЕТ: SecureRandom создаёт токен, ConcurrentHashMap хранит
 * пользователя и время истечения; браузер получает только cookie SESSION.
 * ПОИСК: [SESSION] создание | поиск | удаление
 */

package ru.course.doctorapp;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class Sessions {

    public record User(long id, String fullName, Role role) {
    }

    private record Session(User user, long expiresAt) {
    }

    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    private final SecureRandom random = new SecureRandom();

    private final long ttlSeconds;

    public Sessions(long ttlSeconds) {
        this.ttlSeconds = ttlSeconds;
    }

    // [SESSION] генерация токена и запись в Map
    public String create(User user) {

        byte[] bytes = new byte[32];
        random.nextBytes(bytes);

        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        sessions.put(token, new Session(user, Instant.now().getEpochSecond() + ttlSeconds));
        return token;
    }

    // [SESSION] поиск токена и проверка TTL
    public User find(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        Session session = sessions.get(token);
        if (session == null) {

            return null;
        }
        if (session.expiresAt() <= Instant.now().getEpochSecond()) {

            sessions.remove(token);
            return null;
        }
        return session.user();
    }

    public void remove(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    public long ttlSeconds() {
        return ttlSeconds;
    }
}
