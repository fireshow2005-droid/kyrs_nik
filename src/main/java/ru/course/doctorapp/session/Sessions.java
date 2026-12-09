/*
 * ФАЙЛ: Sessions.java — серверные сессии в памяти.
 * КАК РАБОТАЕТ: SecureRandom создаёт токен, ConcurrentHashMap хранит
 * пользователя и время истечения; браузер получает только cookie SESSION.
 * ПОИСК: [SESSION] создание | поиск | удаление
 */

package ru.course.doctorapp.session;

import ru.course.doctorapp.Role;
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

    // Токен -> сессия; Map потокобезопасна.
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();

    // Криптостойкий генератор для токена.
    private final SecureRandom random = new SecureRandom();

    // Время жизни сессии в секундах.
    private final long ttlSeconds;

    // TTL задаётся при создании Sessions.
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

    // Удаляет сессию при выходе.
    public void remove(String token) {
        if (token != null) {
            sessions.remove(token);
        }
    }

    // TTL нужен для Max-Age cookie.
    public long ttlSeconds() {
        return ttlSeconds;
    }
}
