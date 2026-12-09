package ru.course.doctorapp;

/*
 * FILE: Api.java
 * ROLE: таблица всех HTTP-маршрутов и проверка ролей.
 * TECHNOLOGIES: Web.Router, Web.Request/Response, Jackson через request.json,
 *               Sessions, DTO, сервисы.
 * FLOW: App.handle -> Api.handle -> router.match -> role check -> lambda -> service.
 */

import com.sun.net.httpserver.HttpExchange;

import java.util.List;

import static ru.course.doctorapp.Dtos.*;
import static ru.course.doctorapp.Services.*;

/**
 * Все маршруты API в одном месте. Роль маршрута проверяется до вызова обработчика.
 *
 * <p>Маршрут описывается парой «HTTP-метод + шаблон пути». Если в шаблоне есть
 * {id}, Router сохранит значение в path-параметрах запроса. Лямбда-обработчик
 * получает уже разобранный Request и пустой Response.</p>
 */
public final class Api {

    /** Таблица method + path + role + handler. */
    private final Web.Router router = new Web.Router();

    /** Хранилище серверных сессий; используется для cookie SESSION. */
    private final Sessions sessions;

    /** Сервисы — единственное место, где Api берёт бизнес-логику. */
    private final AuthService auth;
    private final DoctorService doctors;
    private final ScheduleService schedule;
    private final AppointmentService appointments;
    private final ReviewService reviews;
    private final StatisticsService statistics;

    /**
     * Получает готовые зависимости из App и сразу регистрирует маршруты.
     * Api ничего не создаёт сам — это облегчает тестирование и объяснение.
     */
    public Api(
            Sessions sessions,
            AuthService auth,
            DoctorService doctors,
            ScheduleService schedule,
            AppointmentService appointments,
            ReviewService reviews,
            StatisticsService statistics
    ) {
        this.sessions = sessions;
        this.auth = auth;
        this.doctors = doctors;
        this.schedule = schedule;
        this.appointments = appointments;
        this.reviews = reviews;
        this.statistics = statistics;
        register();
    }

    /** @return Router, который App использует для поиска маршрута */
    public Web.Router router() {
        return router;
    }

    /**
     * Обрабатывает один API-запрос.
     *
     * <p>Порядок:
     * 1) HttpExchange -> Web.Request;
     * 2) Router ищет маршрут;
     * 3) для защищённого маршрута проверяется cookie SESSION и роль;
     * 4) вызывается лямбда-обработчик;
     * 5) ApiException превращается в JSON, остальное — в 500.</p>
     */
    public void handle(HttpExchange exchange) throws Exception {
        Web.Request request = Web.readRequest(exchange);
        Web.Response response = new Web.Response();

        // Ищем маршрут по HTTP-методу и пути.
        Web.Match match = router.match(request.method(), request.path());
        if (match == null) {
            // Неизвестный /api/... — 404 JSON, а не HTML.
            response.status(404);
            response.json(new ApiError("NOT_FOUND", "Маршрут не найден", java.util.Map.of()));
            response.send(exchange);
            return;
        }
        try {
            // path-параметры вида {id} становятся request.param("id").
            request.pathParams(match.params());

            // null в роли означает публичный маршрут.
            // Для защищённых маршрутов сессия и роль проверяются до сервиса.
            if (match.route().role() != null) {
                Sessions.User user = sessions.find(request.cookie("SESSION"));
                if (user == null) {
                    throw new Web.ApiException(401, "UNAUTHORIZED", "Требуется вход в систему");
                }
                if (user.role() != match.route().role()) {
                    throw new Web.ApiException(403, "FORBIDDEN", "Недостаточно прав");
                }
                // Теперь requireUser(request) в лямбде безопасен.
                request.user(user);
            }
            match.route().handler().handle(request, response);
        } catch (Web.ApiException exception) {
            // Ожидаемая бизнес-ошибка: 400/401/403/404/409 + code/message/fieldErrors.
            response.status(exception.status());
            response.json(new ApiError(exception.code(), exception.getMessage(), exception.fieldErrors()));
        } catch (Exception exception) {
            // Неожиданная ошибка: stack trace в консоль, клиенту — общий JSON.
            exception.printStackTrace();
            response.status(500);
            response.json(new ApiError("INTERNAL_ERROR", "Внутренняя ошибка сервера", java.util.Map.of()));
        }
        response.send(exchange);
    }

    /**
     * Регистрация всех маршрутов.
     * Порядок групп: auth → public → client → doctor → admin.
     */
    private void register() {
        // ---------- Авторизация ----------
        router.post("/api/auth/register", null, (request, response) -> {
            UserRow user = auth.register(request.json(RegisterRequest.class));
            startSession(response, user);
            response.status(201);
            response.json(auth.response(user));
        });
        router.post("/api/auth/login", null, (request, response) -> {
            UserRow user = auth.login(request.json(LoginRequest.class));
            startSession(response, user);
            response.json(auth.response(user));
        });
        router.post("/api/auth/logout", null, (request, response) -> {
            sessions.remove(request.cookie("SESSION"));
            response.cookie("SESSION", "", 0);
            response.noContent();
        });
        router.get("/api/auth/me", null, (request, response) -> {
            Sessions.User session = sessions.find(request.cookie("SESSION"));
            if (session == null) {
                throw new Web.ApiException(401, "UNAUTHORIZED", "Требуется вход в систему");
            }
            UserRow user = auth.userById(session.id());
            response.json(auth.response(user));
        });

        // ---------- Публичный каталог: доступен без входа ----------
        // Публичный справочник: роли нет, авторизация не требуется.
        router.get("/api/public/specialties", null, (request, response) -> response.json(doctors.specialties()));

        // specialtyId необязателен: пустая строка превращается в null.
        // query — фамилия/часть фамилии, поиск выполняет DoctorService.
        router.get("/api/public/doctors", null, (request, response) -> {
            Long specialtyId = request.query("specialtyId") == null || request.query("specialtyId").isBlank()
                    ? null : Long.parseLong(request.query("specialtyId"));
            response.json(doctors.search(specialtyId, request.query("query")));
        });
        router.get("/api/public/doctors/{id}", null, (request, response) ->
                response.json(doctors.publicDoctor(id(request))));
        router.get("/api/public/doctors/{id}/slots", null, (request, response) ->
                response.json(schedule.publicSlots(id(request))));
        router.get("/api/public/doctors/{id}/documents", null, (request, response) ->
                response.json(doctors.documents(id(request))));
        router.get("/api/public/doctors/{id}/reviews", null, (request, response) ->
                response.json(reviews.publicReviews(id(request))));

        // ---------- Кабинет клиента: только Role.CLIENT ----------
        router.get("/api/client/profile", Role.CLIENT, (request, response) ->
                response.json(auth.response(auth.userById(requireUser(request).id()))));
        router.get("/api/client/appointments", Role.CLIENT, (request, response) ->
                response.json(appointments.listClient(requireUser(request).id())));
        // Создание записи: 201 Created, потому что появился новый ресурс.
        // slotId берётся из JSON-тела, клиент — из сессии, а не из тела.
        router.post("/api/client/appointments", Role.CLIENT, (request, response) -> {
            AppointmentResponse value = appointments.create(requireUser(request).id(),
                    request.json(CreateAppointmentRequest.class).slotId());
            response.status(201);
            response.json(value);
        });
        router.post("/api/client/appointments/{id}/cancel", Role.CLIENT, (request, response) ->
                response.json(appointments.cancel(id(request), requireUser(request).id(), Role.CLIENT,
                        optionalReason(request))));
        router.post("/api/client/appointments/{id}/reschedule", Role.CLIENT, (request, response) ->
                response.json(appointments.reschedule(id(request), requireUser(request).id(), Role.CLIENT,
                        request.json(RescheduleAppointmentRequest.class).newSlotId())));
        router.get("/api/client/reviews", Role.CLIENT, (request, response) ->
                response.json(reviews.clientReviews(requireUser(request).id())));
        router.post("/api/client/appointments/{id}/review", Role.CLIENT, (request, response) -> {
            ReviewResponse value = reviews.create(requireUser(request).id(), id(request), request.json(CreateReviewRequest.class));
            response.status(201);
            response.json(value);
        });
        router.put("/api/client/reviews/{id}", Role.CLIENT, (request, response) ->
                response.json(reviews.update(requireUser(request).id(), id(request), request.json(CreateReviewRequest.class))));

        // ---------- Кабинет врача: только Role.DOCTOR ----------
        router.get("/api/doctor/profile", Role.DOCTOR, (request, response) ->
                response.json(auth.response(auth.userById(requireUser(request).id()))));
        router.get("/api/doctor/appointments", Role.DOCTOR, (request, response) ->
                response.json(appointments.listDoctor(requireUser(request).id())));
        router.post("/api/doctor/appointments/{id}/cancel", Role.DOCTOR, (request, response) ->
                response.json(appointments.cancel(id(request), requireUser(request).id(), Role.DOCTOR,
                        optionalReason(request))));
        // Завершить может только врач-владелец; проверка ещё раз в сервисе.
        router.post("/api/doctor/appointments/{id}/complete", Role.DOCTOR, (request, response) ->
                response.json(appointments.complete(id(request), requireUser(request).id())));
        router.get("/api/doctor/schedule", Role.DOCTOR, (request, response) ->
                response.json(schedule.schedule(requireUser(request).id(), request.query("from"),
                        request.query("to"), true)));
        router.post("/api/doctor/slots", Role.DOCTOR, (request, response) -> {
            GenerateSlotsResponse value = schedule.generate(requireUser(request).id(),
                    request.json(GenerateSlotsRequest.class), true);
            response.status(201);
            response.json(value);
        });
        router.delete("/api/doctor/slots/{id}", Role.DOCTOR, (request, response) -> {
            schedule.delete(requireUser(request).id(), id(request));
            response.noContent();
        });
        router.get("/api/doctor/reviews", Role.DOCTOR, (request, response) ->
                response.json(reviews.doctorReviews(requireUser(request).id())));
        router.get("/api/doctor/statistics", Role.DOCTOR, (request, response) ->
                response.json(statistics.doctor(requireUser(request).id())));

        // ---------- Панель администратора: только Role.ADMIN ----------
        router.get("/api/admin/profile", Role.ADMIN, (request, response) ->
                response.json(auth.response(auth.userById(requireUser(request).id()))));
        router.get("/api/admin/appointments", Role.ADMIN, (request, response) ->
                response.json(appointments.listAdmin()));
        router.post("/api/admin/appointments/{id}/cancel", Role.ADMIN, (request, response) ->
                response.json(appointments.cancel(id(request), requireUser(request).id(), Role.ADMIN,
                        optionalReason(request))));
        router.post("/api/admin/appointments/{id}/reschedule", Role.ADMIN, (request, response) ->
                response.json(appointments.reschedule(id(request), requireUser(request).id(), Role.ADMIN,
                        request.json(RescheduleAppointmentRequest.class).newSlotId())));
        router.get("/api/admin/doctors", Role.ADMIN, (request, response) -> response.json(doctors.adminDoctors()));
        router.post("/api/admin/doctors", Role.ADMIN, (request, response) -> {
            AdminDoctorResponse value = doctors.createDoctor(request.json(CreateDoctorRequest.class));
            response.status(201);
            response.json(value);
        });
        router.put("/api/admin/doctors/{id}", Role.ADMIN, (request, response) ->
                response.json(doctors.updateDoctor(id(request), request.json(UpdateDoctorRequest.class))));
        router.get("/api/admin/specialties", Role.ADMIN, (request, response) -> response.json(doctors.specialties()));
        router.post("/api/admin/specialties", Role.ADMIN, (request, response) -> {
            SpecialtyResponse value = doctors.createSpecialty(request.json(CreateSpecialtyRequest.class));
            response.status(201);
            response.json(value);
        });
        router.get("/api/admin/doctors/{doctorId}/schedule", Role.ADMIN, (request, response) ->
                response.json(schedule.schedule(longParam(request, "doctorId"), request.query("from"),
                        request.query("to"), false)));
        router.post("/api/admin/doctors/{doctorId}/slots", Role.ADMIN, (request, response) -> {
            GenerateSlotsResponse value = schedule.generate(longParam(request, "doctorId"),
                    request.json(GenerateSlotsRequest.class), false);
            response.status(201);
            response.json(value);
        });
        router.delete("/api/admin/doctors/{doctorId}/slots/{id}", Role.ADMIN, (request, response) -> {
            schedule.delete(longParam(request, "doctorId"), id(request));
            response.noContent();
        });
        // status=PENDING по умолчанию задаёт ReviewService.queue.
        router.get("/api/admin/reviews", Role.ADMIN, (request, response) ->
                response.json(reviews.queue(request.query("status"))));

        // Один и тот же moderate, но boolean approve задаёт новый статус.
        router.post("/api/admin/reviews/{id}/approve", Role.ADMIN, (request, response) ->
                response.json(reviews.moderate(id(request), requireUser(request).id(), true)));
        router.post("/api/admin/reviews/{id}/reject", Role.ADMIN, (request, response) ->
                response.json(reviews.moderate(id(request), requireUser(request).id(), false)));
        router.get("/api/admin/statistics", Role.ADMIN, (request, response) ->
                response.json(statistics.admin()));
    }

    /**
     * Создаёт серверную сессию и ставит cookie SESSION.
     * Вызывается после register и login.
     */
    private void startSession(Web.Response response, UserRow user) {
        String token = sessions.create(new Sessions.User(user.id(), user.fullName(), user.role()));
        response.cookie("SESSION", token, sessions.ttlSeconds());
    }

    /**
     * Гарантирует, что в Request есть пользователь.
     * Для защищённого маршрута Api уже проверил роль, но helper нужен,
     * чтобы компилятор и разработчик точно видели non-null.
     */
    private Sessions.User requireUser(Web.Request request) {
        Sessions.User user = request.user();
        if (user == null) {
            throw new Web.ApiException(401, "UNAUTHORIZED", "Требуется вход в систему");
        }
        return user;
    }

    /** Читает path-параметр id. */
    private long id(Web.Request request) {
        return longParam(request, "id");
    }

    /**
     * Парсит long из path. Некорректный id — 400, а не 500.
     */
    private long longParam(Web.Request request, String name) {
        try {
            return Long.parseLong(request.param(name));
        } catch (Exception exception) {
            throw new Web.ApiException(400, "VALIDATION_ERROR", "Некорректный идентификатор");
        }
    }

    /**
     * Причина отмены необязательна: тело может быть пустым.
     * Для клиента причина не требуется, для врача/админа проверяется в сервисе.
     */
    private String optionalReason(Web.Request request) {
        CancelAppointmentRequest body = request.json(CancelAppointmentRequest.class);
        return body == null ? null : body.reason();
    }
}
