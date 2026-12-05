package ru.course.doctorapp;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Минимальный HTTP-слой: запрос, ответ, роутер и раздача статики.
 *
 * <p>Здесь нет Spring MVC. Request читает HttpExchange, Response пишет ответ,
 * Router ищет обработчик по методу и шаблону пути.</p>
 */
public final class Web {

    /** Единый Jackson для API. Лишние поля в JSON не ломают запрос. */
    public static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private Web() {
    }

    /**
     * Ожидаемая ошибка API: статус, машинный код и сообщение для пользователя.
     * Api ловит её и отдаёт JSON, а не stack trace.
     */
    public static final class ApiException extends RuntimeException {
        private final int status;
        private final String code;
        private final Map<String, String> fieldErrors;

        public ApiException(int status, String code, String message) {
            this(status, code, message, Map.of());
        }

        public ApiException(int status, String code, String message, Map<String, String> fieldErrors) {
            super(message);
            this.status = status;
            this.code = code;
            this.fieldErrors = fieldErrors;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }

        public Map<String, String> fieldErrors() {
            return fieldErrors;
        }
    }

    @FunctionalInterface
    public interface Handler {
        void handle(Request request, Response response) throws Exception;
    }

    /** Всё, что нужно обработчику: путь, query, cookie, тело и текущий пользователь. */
    public static final class Request {
        private final String method;
        private final String path;
        private final Map<String, String> query;
        private final Map<String, String> headers;
        private final Map<String, String> cookies;
        private final byte[] body;
        private Map<String, String> pathParams = Map.of();
        private Sessions.User user;

        public Request(
                String method,
                String path,
                Map<String, String> query,
                Map<String, String> headers,
                Map<String, String> cookies,
                byte[] body
        ) {
            this.method = method;
            this.path = path;
            this.query = query;
            this.headers = headers;
            this.cookies = cookies;
            this.body = body;
        }

        public String method() {
            return method;
        }

        public String path() {
            return path;
        }

        public String query(String name) {
            return query.get(name);
        }

        public String param(String name) {
            return pathParams.get(name);
        }

        public String cookie(String name) {
            return cookies.get(name);
        }

        public Sessions.User user() {
            return user;
        }

        void pathParams(Map<String, String> values) {
            this.pathParams = values;
        }

        void user(Sessions.User value) {
            this.user = value;
        }

        /** Разбирает тело запроса в DTO. Пустое тело возвращает null. */
        public <T> T json(Class<T> type) {
            try {
                if (body.length == 0) {
                    return null;
                }
                return JSON.readValue(body, type);
            } catch (IOException exception) {
                throw new ApiException(400, "VALIDATION_ERROR", "Некорректный JSON в теле запроса");
            }
        }
    }

    /** Собирает ответ: статус, Content-Type, заголовки и тело. */
    public static final class Response {
        private int status = 200;
        private String contentType = "text/plain; charset=UTF-8";
        private byte[] body = new byte[0];
        private final Map<String, String> headers = new LinkedHashMap<>();

        public void status(int value) {
            status = value;
        }

        public void header(String name, String value) {
            headers.put(name, value);
        }

        /** Ставит HttpOnly-cookie; SameSite=Lax снижает риск CSRF для учебного проекта. */
        public void cookie(String name, String value, long maxAgeSeconds) {
            header("Set-Cookie", name + "=" + value
                    + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + maxAgeSeconds);
        }

        public void json(Object value) {
            try {
                contentType = "application/json; charset=UTF-8";
                body = JSON.writeValueAsBytes(value);
            } catch (IOException exception) {
                throw new IllegalStateException("Не удалось сериализовать JSON", exception);
            }
        }

        public void text(String value) {
            contentType = "text/plain; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        public void html(String value) {
            contentType = "text/html; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        public void redirect(String location) {
            status = 302;
            header("Location", location);
            body = new byte[0];
        }

        public void noContent() {
            status = 204;
            body = new byte[0];
        }

        public void bytes(byte[] value, String type) {
            contentType = type;
            body = value;
        }

        public void send(HttpExchange exchange) throws IOException {
            exchange.getResponseHeaders().set("Content-Type", contentType);
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                exchange.getResponseHeaders().add(entry.getKey(), entry.getValue());
            }
            if (status == 204) {
                exchange.sendResponseHeaders(204, -1);
            } else {
                exchange.sendResponseHeaders(status, body.length);
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        }
    }

    public record Match(Route route, Map<String, String> params) {
    }

    public record Route(String method, String pattern, Role role, Handler handler) {
    }

    /** Хранит маршруты и находит первый подходящий по методу и шаблону. */
    public static final class Router {
        private final List<Route> routes = new ArrayList<>();

        public void get(String pattern, Role role, Handler handler) {
            routes.add(new Route("GET", pattern, role, handler));
        }

        public void post(String pattern, Role role, Handler handler) {
            routes.add(new Route("POST", pattern, role, handler));
        }

        public void put(String pattern, Role role, Handler handler) {
            routes.add(new Route("PUT", pattern, role, handler));
        }

        public void delete(String pattern, Role role, Handler handler) {
            routes.add(new Route("DELETE", pattern, role, handler));
        }

        public Match match(String method, String path) {
            for (Route route : routes) {
                if (!route.method().equals(method)) {
                    continue;
                }
                Map<String, String> params = matchPath(route.pattern(), path);
                if (params != null) {
                    return new Match(route, params);
                }
            }
            return null;
        }

        /**
         * Сравнивает сегменты пути. {id} — переменная, остальные сегменты
         * должны совпасть буквально.
         */
        private Map<String, String> matchPath(String pattern, String path) {
            String[] expected = pattern.split("/");
            String[] actual = path.split("/");
            if (expected.length != actual.length) {
                return null;
            }
            Map<String, String> params = new HashMap<>();
            for (int index = 0; index < expected.length; index += 1) {
                String part = expected[index];
                if (part.startsWith("{") && part.endsWith("}")) {
                    params.put(part.substring(1, part.length() - 1), actual[index]);
                } else if (!part.equals(actual[index])) {
                    return null;
                }
            }
            return params;
        }
    }

    /** Преобразует HttpExchange в удобный Request и разбирает query/cookie/body. */
    public static Request readRequest(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Map<String, String> headers = new HashMap<>();
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (!values.isEmpty()) {
                headers.put(name.toLowerCase(), values.get(0));
            }
        });
        Map<String, String> cookies = parseCookies(headers.get("cookie"));
        byte[] body;
        try (InputStream stream = exchange.getRequestBody()) {
            body = stream.readAllBytes();
        }
        return new Request(exchange.getRequestMethod(), path, query, headers, cookies, body);
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> result = new HashMap<>();
        if (rawQuery == null || rawQuery.isBlank()) {
            return result;
        }
        for (String pair : rawQuery.split("&")) {
            String[] parts = pair.split("=", 2);
            result.put(decode(parts[0]), parts.length > 1 ? decode(parts[1]) : "");
        }
        return result;
    }

    private static Map<String, String> parseCookies(String header) {
        Map<String, String> result = new HashMap<>();
        if (header == null || header.isBlank()) {
            return result;
        }
        for (String pair : header.split(";")) {
            String[] parts = pair.trim().split("=", 2);
            if (parts.length == 2) {
                result.put(parts[0], parts[1]);
            }
        }
        return result;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /** Раздаёт HTML/CSS/JS/PNG/PDF из classpath, без отдельного file-сервера. */
    public static final class StaticFiles {
        private StaticFiles() {
        }

        /** Возвращает false, если файла нет или путь подозрительный. */
        public static boolean serve(String path, Response response) {
            String file = "/".equals(path) ? "/index.html" : path;
            if (file.contains("..") || file.contains("\\")) {
                return false;
            }
            try (InputStream stream = StaticFiles.class.getResourceAsStream("/static" + file)) {
                if (stream == null) {
                    return false;
                }
                response.bytes(stream.readAllBytes(), contentType(file));
                return true;
            } catch (IOException exception) {
                return false;
            }
        }

        private static String contentType(String file) {
            String lower = file.toLowerCase();
            if (lower.endsWith(".html")) return "text/html; charset=UTF-8";
            if (lower.endsWith(".css")) return "text/css; charset=UTF-8";
            if (lower.endsWith(".js")) return "text/javascript; charset=UTF-8";
            if (lower.endsWith(".json")) return "application/json; charset=UTF-8";
            if (lower.endsWith(".png")) return "image/png";
            if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
            if (lower.endsWith(".svg")) return "image/svg+xml";
            if (lower.endsWith(".pdf")) return "application/pdf";
            if (lower.endsWith(".ico")) return "image/x-icon";
            return "application/octet-stream";
        }
    }
}
