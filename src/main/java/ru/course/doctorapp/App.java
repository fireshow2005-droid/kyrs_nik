/*
 * ФАЙЛ: App.java — корень сборки и единый HTTP-обработчик.
 * ЧТО СОБИРАЕТ: Db, Sessions, Seeder, шесть сервисов, Api и HttpServer.
 * ЕЩЁ: отделяет API от статики и закрывает HTML-кабинеты по роли.
 * ПОИСК: [APP] сборка | [HTTP] разделение | [PAGE] защита страниц
 */

package ru.course.doctorapp;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Set;
import java.util.concurrent.Executors;

import ru.course.doctorapp.api.Api;
import ru.course.doctorapp.db.Db;
import ru.course.doctorapp.seed.Seeder;
import ru.course.doctorapp.service.AppointmentService;
import ru.course.doctorapp.service.AuthService;
import ru.course.doctorapp.service.DoctorService;
import ru.course.doctorapp.service.ReviewService;
import ru.course.doctorapp.service.ScheduleService;
import ru.course.doctorapp.service.StatisticsService;
import ru.course.doctorapp.session.Sessions;
import ru.course.doctorapp.web.Response;
import ru.course.doctorapp.web.StaticFiles;

public final class App implements AutoCloseable {

    // HTML-страницы клиента.
    private static final Set<String> CLIENT_PAGES = Set.of(
            "/client.html", "/client-appointments.html", "/client-reviews.html");
    // HTML-страницы врача.
    private static final Set<String> DOCTOR_PAGES = Set.of(
            "/doctor-dashboard.html", "/doctor-schedule.html",
            "/doctor-appointments.html", "/doctor-reviews.html");
    // HTML-страницы администратора.
    private static final Set<String> ADMIN_PAGES = Set.of(
            "/admin.html", "/admin-doctors.html", "/admin-appointments.html", "/admin-reviews.html");

    // Соединение и SQL.
    private final Db db;

    // Серверные сессии.
    private final Sessions sessions;

    // Все API-маршруты.
    private final Api api;

    // Встроенный HTTP-сервер JDK.
    private final HttpServer server;

    private final int port;

    // [APP] ручная сборка зависимостей
    public App(String dbPath, int requestedPort) {

        this.db = new Db(dbPath);

        this.sessions = new Sessions(3600);

        new Seeder(db).seed();

        AuthService auth = new AuthService(db);
        DoctorService doctors = new DoctorService(db);
        ScheduleService schedule = new ScheduleService(db, doctors);
        AppointmentService appointments = new AppointmentService(db);
        ReviewService reviews = new ReviewService(db);
        StatisticsService statistics = new StatisticsService(db);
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

    // Начинает принимать запросы.
    public App start() {
        server.start();
        return this;
    }

    // Фактический порт сервера.
    public int port() {
        return port;
    }

    // Базовый URL для тестов и логов.
    public String baseUrl() {
        return "http://localhost:" + port;
    }

    // [HTTP] разделение API и статики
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

            Response response = new Response();
            if (!StaticFiles.serve(path, response)) {
                response.status(404);
                response.text("Страница не найдена");
            }
            response.send(exchange);
        } catch (Exception exception) {

            exception.printStackTrace();
            Response response = new Response();
            response.status(500);
            response.text("Внутренняя ошибка сервера");
            response.send(exchange);
        }
    }

    // Достаёт cookie по имени из заголовка.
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

    // Отправляет 302 и закрывает exchange.
    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);

        exchange.sendResponseHeaders(302, -1);
        exchange.close();
    }

    // [PAGE] проверка роли для HTML-кабинета
    private static Role pageRole(String path) {
        if (CLIENT_PAGES.contains(path)) return Role.CLIENT;
        if (DOCTOR_PAGES.contains(path)) return Role.DOCTOR;
        if (ADMIN_PAGES.contains(path)) return Role.ADMIN;
        return null;
    }

    // Кабинет пользователя по его роли.
    private static String homeFor(Role role) {
        return switch (role) {
            case CLIENT -> "/client.html";
            case DOCTOR -> "/doctor-dashboard.html";
            case ADMIN -> "/admin.html";
        };
    }

    // Останавливает сервер и закрывает БД.
    @Override
    public void close() {

        server.stop(0);
        db.close();
    }
}
