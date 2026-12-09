package ru.course.doctorapp;

/*
 * FILE: App.java
 * ROLE: composition root + единый HttpHandler.
 * CHAIN: Main -> App constructor -> Db/Sessions/Seeder/Services/Api/HttpServer.
 * TECHNOLOGIES: JDK HttpServer, HttpExchange, Executors, Set, cookies.
 * IMPORTANT: здесь нет внешнего DI-контейнера; все зависимости передаются вручную.
 */

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Точка сборки приложения: база, сервисы, API, сессии и HTTP-сервер.
 *
 * <p>Именно App создаёт все зависимости вручную. Это заменяет контейнер
 * зависимостей: по конструктору видно, кто от кого зависит и в каком порядке
 * создаётся. App также решает, отдать запрос в API или в статический файл.</p>
 */
public final class App implements AutoCloseable {

    /*
     * Наборы HTML-страниц по ролям.
     *
     * Проверка идёт до чтения файла с диска/classpath: если гость открыл
     * /admin.html, он получит redirect на login, а не HTML админки.
     */
    private static final Set<String> CLIENT_PAGES = Set.of(
            "/client.html", "/client-appointments.html", "/client-reviews.html");
    private static final Set<String> DOCTOR_PAGES = Set.of(
            "/doctor-dashboard.html", "/doctor-schedule.html",
            "/doctor-appointments.html", "/doctor-reviews.html");
    private static final Set<String> ADMIN_PAGES = Set.of(
            "/admin.html", "/admin-doctors.html", "/admin-appointments.html", "/admin-reviews.html");

    /** Одно соединение SQLite и все операции с БД. */
    private final Db db;

    /** Хранилище серверных сессий (токен -> пользователь). */
    private final Sessions sessions;

    /** Все API-маршруты и проверка ролей. */
    private final Api api;

    /** Встроенный HTTP-сервер JDK. */
    private final HttpServer server;

    /** Фактический порт; при requestedPort=0 ОС выбирает свободный. */
    private final int port;

    /**
     * Создаёт базу, демо-данные, сервисы, API и HTTP-сервер.
     * requestedPort = 0 означает «выбери свободный порт» — это используется в тестах.
     */
    /**
     * Создаёт базу, демо-данные, сервисы, API и HTTP-сервер.
     *
     * <p>Порядок важен: Db должен существовать до Seeder и сервисов;
     * Seeder — до Api, чтобы демо-данные уже были в базе; Sessions — до Api,
     * потому что Api проверяет cookie.</p>
     *
     * @param dbPath        путь к SQLite
     * @param requestedPort порт; 0 означает «выбери свободный» (тесты)
     */
    public App(String dbPath, int requestedPort) {
        // 1. Соединение SQLite + schema.sql.
        this.db = new Db(dbPath);

        // 2. Серверные сессии живут 3600 секунд (60 минут).
        this.sessions = new Sessions(3600);

        // 3. Идемпотентные демо-данные: специальности, врачи, слоты, документы.
        new Seeder(db).seed();

        // 4. Ручная сборка зависимостей (composition root).
        //    Каждый сервис получает только то, что ему нужно.
        Services.AuthService auth = new Services.AuthService(db);
        Services.DoctorService doctors = new Services.DoctorService(db);
        Services.ScheduleService schedule = new Services.ScheduleService(db, doctors);
        Services.AppointmentService appointments = new Services.AppointmentService(db);
        Services.ReviewService reviews = new Services.ReviewService(db);
        Services.StatisticsService statistics = new Services.StatisticsService(db);
        this.api = new Api(sessions, auth, doctors, schedule, appointments, reviews, statistics);

        try {
            // 5. HttpServer принимает все запросы; context "/" — единая точка входа.
            server = HttpServer.create(new InetSocketAddress(requestedPort), 0);

            // 6. this::handle — method reference на private void handle(HttpExchange).
            //    Такой обработчик вызывается для каждого HTTP-запроса.
            server.createContext("/", this::handle);

            // 7. Пул из 8 потоков: несколько запросов могут обрабатываться параллельно.
            //    Сам Db синхронизирован, поэтому SQLite не получает одновременную запись.
            server.setExecutor(Executors.newFixedThreadPool(8));

            // 8. Если запрошен порт 0, здесь появится реальный свободный порт.
            port = server.getAddress().getPort();
        } catch (IOException exception) {
            // Если сервер не поднялся, соединение с БД нужно закрыть, чтобы не было утечки.
            db.close();
            throw new IllegalStateException("Не удалось запустить HTTP-сервер", exception);
        }
    }

    /**
     * Запускает приём HTTP-запросов.
     *
     * @return этот же App — удобно писать new App(...).start()
     */
    public App start() {
        server.start();
        return this;
    }

    /** @return фактический порт сервера */
    public int port() {
        return port;
    }

    /** @return базовый URL для тестов и логов */
    public String baseUrl() {
        return "http://localhost:" + port;
    }

    /**
     * Единая точка входа HttpServer.
     *
     * <p>Алгоритм:
     * 1) нормализовать путь;
     * 2) /api/* отдать Api;
     * 3) для HTML проверить сессию и роль;
     * 4) отдать статический файл;
     * 5) при ошибке вернуть 500.</p>
     *
     * @param exchange объект JDK HttpServer с запросом и ответом
     */
    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();

            // Убираем завершающий слэш, кроме корня: /admin/ -> /admin.
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }

            // Всё, что начинается с /api/, обрабатывает Api.
            // Api сам читает HttpExchange, ищет маршрут и проверяет роль.
            if (path.startsWith("/api/")) {
                api.handle(exchange);
                return;
            }

            // Для HTML-кабинетов проверяем сессию и роль до выдачи файла.
            // Публичные страницы (index, doctor, login, register) required == null.
            Sessions.User user = sessions.find(cookie(exchange, "SESSION"));
            Role required = pageRole(path);
            if (required != null) {
                if (user == null) {
                    // Гость не получает кабинет даже если знает URL.
                    redirect(exchange, "/login.html");
                    return;
                }
                if (user.role() != required) {
                    // Чужая роль перенаправляется в свой кабинет, а не получает 403 HTML.
                    redirect(exchange, homeFor(user.role()));
                    return;
                }
            }

            // Статика: HTML/CSS/JS/PNG/PDF из classpath.
            Web.Response response = new Web.Response();
            if (!Web.StaticFiles.serve(path, response)) {
                response.status(404);
                response.text("Страница не найдена");
            }
            response.send(exchange);
        } catch (Exception exception) {
            // Не отдаём stack trace клиенту; он остаётся в консоли сервера.
            exception.printStackTrace();
            Web.Response response = new Web.Response();
            response.status(500);
            response.text("Внутренняя ошибка сервера");
            response.send(exchange);
        }
    }

    /**
     * Минимальный разбор заголовка Cookie: ищем SESSION=...
     *
     * <p>Пример заголовка: {@code SESSION=abc123; theme=light}.
     * split("=", 2) важен, потому что значение токена может содержать
     * символы, похожие на разделители.</p>
     *
     * @param exchange текущий запрос
     * @param name     имя cookie
     * @return значение или null
     */
    private static String cookie(HttpExchange exchange, String name) {
        String header = exchange.getRequestHeaders().getFirst("Cookie");
        if (header == null) {
            return null;
        }
        for (String part : header.split(";")) {
            String[] pair = part.trim().split("=", 2);
            if (pair.length == 2 && pair[0].equals(name)) {
                return pair[1];
            }
        }
        return null;
    }

    /**
     * Отправляет HTTP 302 Redirect и закрывает exchange.
     *
     * @param exchange текущий запрос
     * @param location куда перенаправить
     */
    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        // -1 означает «тела нет», только заголовки.
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    /**
     * Возвращает роль, которой принадлежит HTML-страница,
     * или null для публичной страницы.
     *
     * @param path путь без query
     * @return CLIENT/DOCTOR/ADMIN или null
     */
    private static Role pageRole(String path) {
        if (CLIENT_PAGES.contains(path)) return Role.CLIENT;
        if (DOCTOR_PAGES.contains(path)) return Role.DOCTOR;
        if (ADMIN_PAGES.contains(path)) return Role.ADMIN;
        return null;
    }

    /**
     * Домашняя страница роли — используется при попытке открыть чужой кабинет.
     *
     * @param role роль пользователя
     * @return URL его кабинета
     */
    private static String homeFor(Role role) {
        return switch (role) {
            case CLIENT -> "/client.html";
            case DOCTOR -> "/doctor-dashboard.html";
            case ADMIN -> "/admin.html";
        };
    }

    /**
     * Корректное завершение: остановить сервер и закрыть SQLite.
     * Вызывается shutdown hook из Main и тестами.
     */
    @Override
    public void close() {
        // 0 — не ждать завершения текущих запросов; для учебного проекта достаточно.
        server.stop(0);
        db.close();
    }
}
