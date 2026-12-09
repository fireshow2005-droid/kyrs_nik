package ru.course.doctorapp;

/*
 * FILE: Web.java
 * ROLE: минимальный HTTP-слой без готового MVC-фреймворка.
 * COMPONENTS: JSON, ApiException, Handler, Request, Response, Router, StaticFiles.
 * TECHNOLOGIES: com.sun.net.httpserver.HttpExchange, Jackson, URLDecoder,
 *               java.nio.charset.StandardCharsets, java.util collections.
 * FLOW: HttpExchange -> readRequest -> Router.match -> Handler -> Response.send.
 */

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
 * <p>Здесь нет готового MVC-фреймворка. Request читает HttpExchange, Response пишет ответ,
 * Router ищет обработчик по методу и шаблону пути.</p>
 */
public final class Web {

    /**
     * Единый Jackson для API.
     *
     * <p>FAIL_ON_UNKNOWN_PROPERTIES=false: если frontend пришлёт лишнее поле,
     * запрос не упадёт. Это удобно при развитии API. Запись JSON идёт через
     * те же record-классы DTO.</p>
     */
    public static final ObjectMapper JSON = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private Web() {
    }

    /**
     * Ожидаемая ошибка API: статус, машинный код и сообщение для пользователя.
     *
     * <p>Api ловит её и отдаёт JSON, а не stack trace. `code` нужен frontend
     * для программной обработки, `message` — для показа пользователю,
     * `fieldErrors` — для подсветки конкретных полей формы.</p>
     */
    public static final class ApiException extends RuntimeException {
        /** HTTP-статус: 400, 401, 403, 404, 409. */
        private final int status;

        /** Машинный код, например SLOT_IS_BOOKED. */
        private final String code;

        /** Ошибки полей: имя поля -> текст ошибки. */
        private final Map<String, String> fieldErrors;

        /** Ответ без ошибок конкретных полей. */
        public ApiException(int status, String code, String message) {
            this(status, code, message, Map.of());
        }

        /**
         * @param status      HTTP-статус
         * @param code        машинный код
         * @param message     сообщение пользователю
         * @param fieldErrors ошибки полей
         */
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

    /**
     * Функциональный интерфейс обработчика.
     *
     * <p>Именно поэтому маршрут в Api можно задать лямбдой:
     * (request, response) -> { ... }.</p>
     */
    @FunctionalInterface
    public interface Handler {
        void handle(Request request, Response response) throws Exception;
    }

    /**
     * Всё, что нужно обработчику: путь, query, cookie, тело и текущий пользователь.
     * Request не знает, откуда пришёл запрос, — он просто хранит разобранные данные.
     */
    public static final class Request {
        /** HTTP-метод: GET/POST/PUT/DELETE. */
        private final String method;

        /** Путь без query string. */
        private final String path;

        /** Query-параметры: from, to, specialtyId, query. */
        private final Map<String, String> query;

        /** Заголовки в нижнем регистре. */
        private final Map<String, String> headers;

        /** Cookie в виде имя -> значение. */
        private final Map<String, String> cookies;

        /** Сырое тело запроса; JSON разбирается только по требованию. */
        private final byte[] body;

        /** Path-параметры, собранные Router из шаблона {id}. */
        private Map<String, String> pathParams = Map.of();

        /** Пользователь, установленный Api после проверки сессии и роли. */
        private Sessions.User user;

        /**
         * Создаётся только из Web.readRequest; снаружи Request не собирается.
         */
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

        /** @return query-параметр или null, если его нет */
        public String query(String name) {
            return query.get(name);
        }

        /** @return path-параметр {id} или null */
        public String param(String name) {
            return pathParams.get(name);
        }

        /** @return значение cookie или null */
        public String cookie(String name) {
            return cookies.get(name);
        }

        /** @return пользователь, установленный после проверки роли */
        public Sessions.User user() {
            return user;
        }

        /** Вызывается Router после успешного match. */
        void pathParams(Map<String, String> values) {
            this.pathParams = values;
        }

        /** Вызывается Api после проверки сессии и роли. */
        void user(Sessions.User value) {
            this.user = value;
        }

        /**
         * Разбирает тело запроса в DTO.
         *
         * @param type класс record-запроса
         * @param <T>  тип DTO
         * @return DTO или null при пустом теле
         * @throws ApiException 400, если JSON некорректный
         */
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

    /**
     * Собирает ответ: статус, Content-Type, заголовки и тело.
     * Один объект Response используется ровно для одного HTTP-запроса.
     */
    public static final class Response {
        /** По умолчанию 200 OK. */
        private int status = 200;

        /** По умолчанию текст; методы json/html/bytes меняют тип. */
        private String contentType = "text/plain; charset=UTF-8";

        /** Тело ответа в байтах; так можно отдавать и JSON, и PNG/PDF. */
        private byte[] body = new byte[0];

        /** Дополнительные заголовки: Location, Set-Cookie и т.п. */
        private final Map<String, String> headers = new LinkedHashMap<>();

        /** Устанавливает HTTP-статус. */
        public void status(int value) {
            status = value;
        }

        /** Добавляет/заменяет заголовок ответа. */
        public void header(String name, String value) {
            headers.put(name, value);
        }

        /**
         * Ставит HttpOnly-cookie.
         *
         * <p>HttpOnly запрещает чтение cookie из JavaScript, SameSite=Lax
         * ограничивает межсайтовые запросы, Max-Age задаёт TTL.</p>
         */
        public void cookie(String name, String value, long maxAgeSeconds) {
            header("Set-Cookie", name + "=" + value
                    + "; Path=/; HttpOnly; SameSite=Lax; Max-Age=" + maxAgeSeconds);
        }

        /** Сериализует объект через Jackson и ставит Content-Type JSON. */
        public void json(Object value) {
            try {
                contentType = "application/json; charset=UTF-8";
                body = JSON.writeValueAsBytes(value);
            } catch (IOException exception) {
                throw new IllegalStateException("Не удалось сериализовать JSON", exception);
            }
        }

        /** Текстовый ответ. */
        public void text(String value) {
            contentType = "text/plain; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        /** HTML-ответ. */
        public void html(String value) {
            contentType = "text/html; charset=UTF-8";
            body = value.getBytes(StandardCharsets.UTF_8);
        }

        /** 302 Redirect. */
        public void redirect(String location) {
            status = 302;
            header("Location", location);
            body = new byte[0];
        }

        /** 204 No Content — успех без тела. */
        public void noContent() {
            status = 204;
            body = new byte[0];
        }

        /** Бинарный ответ: PNG/PDF/CSS/JS. */
        public void bytes(byte[] value, String type) {
            contentType = type;
            body = value;
        }

        /**
         * Записывает статус, заголовки и тело в HttpExchange и закрывает его.
         * Для 204 длина тела должна быть -1.
         */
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

    /**
     * Результат поиска маршрута: найденный Route и извлечённые path-параметры.
     */
    public record Match(Route route, Map<String, String> params) {
    }

    /**
     * Один маршрут API.
     *
     * @param method  HTTP-метод
     * @param pattern шаблон вида /api/client/appointments/{id}
     * @param role    требуемая роль; null — публичный
     * @param handler функция-обработчик
     */
    public record Route(String method, String pattern, Role role, Handler handler) {
    }

    /** Хранит маршруты и находит первый подходящий по методу и шаблону. */
    public static final class Router {
        /** Порядок добавления важен: возвращается первый совпавший маршрут. */
        private final List<Route> routes = new ArrayList<>();

        /** Регистрирует GET-маршрут. */
        public void get(String pattern, Role role, Handler handler) {
            routes.add(new Route("GET", pattern, role, handler));
        }

        /** Регистрирует POST-маршрут. */
        public void post(String pattern, Role role, Handler handler) {
            routes.add(new Route("POST", pattern, role, handler));
        }

        /** Регистрирует PUT-маршрут. */
        public void put(String pattern, Role role, Handler handler) {
            routes.add(new Route("PUT", pattern, role, handler));
        }

        /** Регистрирует DELETE-маршрут. */
        public void delete(String pattern, Role role, Handler handler) {
            routes.add(new Route("DELETE", pattern, role, handler));
        }

        /**
         * Ищет маршрут по методу и пути.
         *
         * @return Match или null, если ничего не подошло
         */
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

    /**
     * Преобразует HttpExchange в удобный Request.
     *
     * <p>Здесь читаются путь, query, заголовки, cookie и тело.
     * Тело читается один раз; дальше Request.json() разбирает его в DTO.</p>
     */
    public static Request readRequest(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        // Нормализуем завершающий слэш, чтобы /api/.../ и /api/... совпадали.
        if (path.length() > 1 && path.endsWith("/")) {
            path = path.substring(0, path.length() - 1);
        }
        Map<String, String> query = parseQuery(exchange.getRequestURI().getRawQuery());
        Map<String, String> headers = new HashMap<>();
        exchange.getRequestHeaders().forEach((name, values) -> {
            if (!values.isEmpty()) {
                // Приводим имена к нижнему регистру: Cookie/cookie должны быть одним ключом.
                headers.put(name.toLowerCase(), values.get(0));
            }
        });
        Map<String, String> cookies = parseCookies(headers.get("cookie"));
        byte[] body;
        try (InputStream stream = exchange.getRequestBody()) {
            // try-with-resources закрывает поток автоматически.
            body = stream.readAllBytes();
        }
        return new Request(exchange.getRequestMethod(), path, query, headers, cookies, body);
    }

    /** Разбирает query string: a=1&b=2. */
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

    /** Разбирает заголовок Cookie: SESSION=...; theme=... */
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

    /** Декодирует URL-кодировку в UTF-8. */
    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /**
     * Раздаёт HTML/CSS/JS/PNG/PDF из classpath, без отдельного file-сервера.
     * Файлы лежат в src/main/resources/static.
     */
    public static final class StaticFiles {
        private StaticFiles() {
        }

        /**
         * Возвращает false, если файла нет или путь подозрительный.
         *
         * @param path     путь запроса
         * @param response сюда записываются байты и Content-Type
         */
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
