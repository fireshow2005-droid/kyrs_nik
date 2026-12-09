/*
 * ФАЙЛ: Api.java — все HTTP-маршруты и проверка ролей.
 * ЦЕПОЧКА: App.handle -> Api.handle -> Router.match -> проверка роли -> сервис.
 * ВАЖНО: для защищённого маршрута сессия и роль проверяются до обработчика.
 * ПОИСК: [AUTH] [PUBLIC] [CLIENT] [DOCTOR] [ADMIN] [HELPERS]
 */

package ru.course.doctorapp;

import com.sun.net.httpserver.HttpExchange;

import java.util.List;

import static ru.course.doctorapp.Dtos.*;
import static ru.course.doctorapp.Services.*;

public final class Api {

    // Таблица маршрутов.
    private final Web.Router router = new Web.Router();

    // Хранилище cookie-сессий.
    private final Sessions sessions;

    private final AuthService auth;
    private final DoctorService doctors;
    private final ScheduleService schedule;
    private final AppointmentService appointments;
    private final ReviewService reviews;
    private final StatisticsService statistics;

    // Получает сервисы из App и регистрирует маршруты.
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

    // Отдаёт Router наружу.
    public Web.Router router() {
        return router;
    }

    // Точка входа API: найти маршрут, проверить сессию и роль, вызвать обработчик.
    public void handle(HttpExchange exchange) throws Exception {
        Web.Request request = Web.readRequest(exchange);
        Web.Response response = new Web.Response();

        Web.Match match = router.match(request.method(), request.path());
        if (match == null) {

            response.status(404);
            response.json(new ApiError("NOT_FOUND", "Маршрут не найден", java.util.Map.of()));
            response.send(exchange);
            return;
        }
        try {

            request.pathParams(match.params());

            if (match.route().role() != null) {
                Sessions.User user = sessions.find(request.cookie("SESSION"));
                if (user == null) {
                    throw new Web.ApiException(401, "UNAUTHORIZED", "Требуется вход в систему");
                }
                if (user.role() != match.route().role()) {
                    throw new Web.ApiException(403, "FORBIDDEN", "Недостаточно прав");
                }

                request.user(user);
            }
            match.route().handler().handle(request, response);
        } catch (Web.ApiException exception) {

            response.status(exception.status());
            response.json(new ApiError(exception.code(), exception.getMessage(), exception.fieldErrors()));
        } catch (Exception exception) {

            exception.printStackTrace();
            response.status(500);
            response.json(new ApiError("INTERNAL_ERROR", "Внутренняя ошибка сервера", java.util.Map.of()));
        }
        response.send(exchange);
    }

    // Регистрация всех маршрутов: auth, public, client, doctor, admin.
    private void register() {

        // [AUTH] регистрация, вход, выход и /me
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

        // [PUBLIC] публичный каталог без входа
        router.get("/api/public/specialties", null, (request, response) -> response.json(doctors.specialties()));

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

        // [CLIENT] маршруты клиента
        router.get("/api/client/profile", Role.CLIENT, (request, response) ->
                response.json(auth.response(auth.userById(requireUser(request).id()))));
        router.get("/api/client/appointments", Role.CLIENT, (request, response) ->
                response.json(appointments.listClient(requireUser(request).id())));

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

        // [DOCTOR] маршруты врача
        router.get("/api/doctor/profile", Role.DOCTOR, (request, response) ->
                response.json(auth.response(auth.userById(requireUser(request).id()))));
        router.get("/api/doctor/appointments", Role.DOCTOR, (request, response) ->
                response.json(appointments.listDoctor(requireUser(request).id())));
        router.post("/api/doctor/appointments/{id}/cancel", Role.DOCTOR, (request, response) ->
                response.json(appointments.cancel(id(request), requireUser(request).id(), Role.DOCTOR,
                        optionalReason(request))));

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

        // [ADMIN] маршруты администратора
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

        router.get("/api/admin/reviews", Role.ADMIN, (request, response) ->
                response.json(reviews.queue(request.query("status"))));

        router.post("/api/admin/reviews/{id}/approve", Role.ADMIN, (request, response) ->
                response.json(reviews.moderate(id(request), requireUser(request).id(), true)));
        router.post("/api/admin/reviews/{id}/reject", Role.ADMIN, (request, response) ->
                response.json(reviews.moderate(id(request), requireUser(request).id(), false)));
        router.get("/api/admin/statistics", Role.ADMIN, (request, response) ->
                response.json(statistics.admin()));
    }

    // Создаёт сессию и ставит cookie SESSION.
    private void startSession(Web.Response response, UserRow user) {
        String token = sessions.create(new Sessions.User(user.id(), user.fullName(), user.role()));
        response.cookie("SESSION", token, sessions.ttlSeconds());
    }

    // [HELPERS] сессия, id из пути, причина отмены
    private Sessions.User requireUser(Web.Request request) {
        Sessions.User user = request.user();
        if (user == null) {
            throw new Web.ApiException(401, "UNAUTHORIZED", "Требуется вход в систему");
        }
        return user;
    }

    // Читает id из path-параметра.
    private long id(Web.Request request) {
        return longParam(request, "id");
    }

    // Парсит long; ошибка -> 400.
    private long longParam(Web.Request request, String name) {
        try {
            return Long.parseLong(request.param(name));
        } catch (Exception exception) {
            throw new Web.ApiException(400, "VALIDATION_ERROR", "Некорректный идентификатор");
        }
    }

    // Причина отмены может отсутствовать.
    private String optionalReason(Web.Request request) {
        CancelAppointmentRequest body = request.json(CancelAppointmentRequest.class);
        return body == null ? null : body.reason();
    }
}
