package ru.course.doctorapp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Точка сборки приложения: база, сервисы, API, сессии и HTTP-сервер.
 *
 * <p>Именно App создаёт все зависимости вручную. Это заменяет Spring-контейнер:
 * по конструктору видно, кто от кого зависит и в каком порядке создаётся.</p>
 */
public final class App implements AutoCloseable {

    // Кабинеты, которые сервер закрывает по роли ещё до выдачи HTML.
    // Frontend тоже скрывает ссылки, но окончательная проверка — здесь.
    private static final Set<String> CLIENT_PAGES = Set.of(
            "/client.html", "/client-appointments.html", "/client-reviews.html");
    private static final Set<String> DOCTOR_PAGES = Set.of(
            "/doctor-dashboard.html", "/doctor-schedule.html",
            "/doctor-appointments.html", "/doctor-reviews.html");
    private static final Set<String> ADMIN_PAGES = Set.of(
            "/admin.html", "/admin-doctors.html", "/admin-appointments.html", "/admin-reviews.html");

    private final Db db;
    private final Sessions sessions;
    private final Api api;
    private final HttpServer server;
    private final int port;

    /**
     * Создаёт базу, демо-данные, сервисы, API и HTTP-сервер.
     * requestedPort = 0 означает «выбери свободный порт» — это используется в тестах.
     */
    public App(String dbPath, int requestedPort) {
        this.db = new Db(dbPath);
        this.sessions = new Sessions(3600); // TTL сессии — 60 минут
        new Seeder(db).seed();

        // Ручная сборка зависимостей (composition root).
        Services.AuthService auth = new Services.AuthService(db);
        Services.DoctorService doctors = new Services.DoctorService(db);
        Services.ScheduleService schedule = new Services.ScheduleService(db, doctors);
        Services.AppointmentService appointments = new Services.AppointmentService(db);
        Services.ReviewService reviews = new Services.ReviewService(db);
        Services.StatisticsService statistics = new Services.StatisticsService(db);
        this.api = new Api(sessions, auth, doctors, schedule, appointments, reviews, statistics);

        try {
            server = HttpServer.create(new InetSocketAddress(requestedPort), 0);
            server.createContext("/", this::handle);
            server.setExecutor(Executors.newFixedThreadPool(8));
            port = server.getAddress().getPort();
        } catch (IOException exception) {
            db.close();
            throw new IllegalStateException("Не удалось запустить HTTP-сервер", exception);
        }
    }

    public App start() {
        server.start();
        return this;
    }

    public int port() {
        return port;
    }

    public String baseUrl() {
        return "http://localhost:" + port;
    }

    /**
     * Единая точка входа HttpServer.
     * API уходит в Api, остальное — статические страницы и файлы.
     */
    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path.length() > 1 && path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            if (path.startsWith("/api/")) {
                api.handle(exchange);
                return;
            }

            // Для HTML-кабинетов проверяем сессию и роль до выдачи файла.
            Sessions.User user = sessions.find(cookie(exchange, "SESSION"));
            Role required = pageRole(path);
            if (required != null) {
                if (user == null) {
                    redirect(exchange, "/login.html");
                    return;
                }
                if (user.role() != required) {
                    redirect(exchange, homeFor(user.role()));
                    return;
                }
            }

            Web.Response response = new Web.Response();
            if (!Web.StaticFiles.serve(path, response)) {
                response.status(404);
                response.text("Страница не найдена");
            }
            response.send(exchange);
        } catch (Exception exception) {
            exception.printStackTrace();
            Web.Response response = new Web.Response();
            response.status(500);
            response.text("Внутренняя ошибка сервера");
            response.send(exchange);
        }
    }

    /**
     * Минимальный разбор заголовка Cookie: ищем SESSION=...
     * Отдельная библиотека для этого не нужна.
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

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    /**
     * Возвращает роль, которой принадлежит HTML-страница,
     * или null для публичной страницы.
     */
    private static Role pageRole(String path) {
        if (CLIENT_PAGES.contains(path)) return Role.CLIENT;
        if (DOCTOR_PAGES.contains(path)) return Role.DOCTOR;
        if (ADMIN_PAGES.contains(path)) return Role.ADMIN;
        return null;
    }

    private static String homeFor(Role role) {
        return switch (role) {
            case CLIENT -> "/client.html";
            case DOCTOR -> "/doctor-dashboard.html";
            case ADMIN -> "/admin.html";
        };
    }

    @Override
    public void close() {
        server.stop(0);
        db.close();
    }
}
