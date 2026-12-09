/*
 * Р¤РђР™Р›: Api.java вЂ” РІСЃРµ HTTP-РјР°СЂС€СЂСѓС‚С‹ Рё РїСЂРѕРІРµСЂРєР° СЂРѕР»РµР№.
 * Р¦Р•РџРћР§РљРђ: App.handle -> Api.handle -> Router.match -> РїСЂРѕРІРµСЂРєР° СЂРѕР»Рё -> СЃРµСЂРІРёСЃ.
 * Р’РђР–РќРћ: РґР»СЏ Р·Р°С‰РёС‰С‘РЅРЅРѕРіРѕ РјР°СЂС€СЂСѓС‚Р° СЃРµСЃСЃРёСЏ Рё СЂРѕР»СЊ РїСЂРѕРІРµСЂСЏСЋС‚СЃСЏ РґРѕ РѕР±СЂР°Р±РѕС‚С‡РёРєР°.
 * РџРћРРЎРљ: [AUTH] [PUBLIC] [CLIENT] [DOCTOR] [ADMIN] [HELPERS]
 */

package ru.course.doctorapp.api;

import com.sun.net.httpserver.HttpExchange;

import ru.course.doctorapp.Role;
import ru.course.doctorapp.dto.*;
import ru.course.doctorapp.service.*;
import ru.course.doctorapp.session.Sessions;
import ru.course.doctorapp.web.*;

import java.util.List;


public final class Api {

    // РўР°Р±Р»РёС†Р° РјР°СЂС€СЂСѓС‚РѕРІ.
    private final Router router = new Router();

    // РҐСЂР°РЅРёР»РёС‰Рµ cookie-СЃРµСЃСЃРёР№.
    private final Sessions sessions;

    private final AuthService auth;
    private final DoctorService doctors;
    private final ScheduleService schedule;
    private final AppointmentService appointments;
    private final ReviewService reviews;
    private final StatisticsService statistics;

    // РџРѕР»СѓС‡Р°РµС‚ СЃРµСЂРІРёСЃС‹ РёР· App Рё СЂРµРіРёСЃС‚СЂРёСЂСѓРµС‚ РјР°СЂС€СЂСѓС‚С‹.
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

    // РћС‚РґР°С‘С‚ Router РЅР°СЂСѓР¶Сѓ.
    public Router router() {
        return router;
    }

    // РўРѕС‡РєР° РІС…РѕРґР° API: РЅР°Р№С‚Рё РјР°СЂС€СЂСѓС‚, РїСЂРѕРІРµСЂРёС‚СЊ СЃРµСЃСЃРёСЋ Рё СЂРѕР»СЊ, РІС‹Р·РІР°С‚СЊ РѕР±СЂР°Р±РѕС‚С‡РёРє.
    public void handle(HttpExchange exchange) throws Exception {
        Request request = Request.readRequest(exchange);
        Response response = new Response();

        Match match = router.match(request.method(), request.path());
        if (match == null) {

            response.status(404);
            response.json(new ApiError("NOT_FOUND", "РњР°СЂС€СЂСѓС‚ РЅРµ РЅР°Р№РґРµРЅ", java.util.Map.of()));
            response.send(exchange);
            return;
        }
        try {

            request.pathParams(match.params());

            if (match.route().role() != null) {
                Sessions.User user = sessions.find(request.cookie("SESSION"));
                if (user == null) {
                    throw new ApiException(401, "UNAUTHORIZED", "РўСЂРµР±СѓРµС‚СЃСЏ РІС…РѕРґ РІ СЃРёСЃС‚РµРјСѓ");
                }
                if (user.role() != match.route().role()) {
                    throw new ApiException(403, "FORBIDDEN", "РќРµРґРѕСЃС‚Р°С‚РѕС‡РЅРѕ РїСЂР°РІ");
                }

                request.user(user);
            }
            match.route().handler().handle(request, response);
        } catch (ApiException exception) {

            response.status(exception.status());
            response.json(new ApiError(exception.code(), exception.getMessage(), exception.fieldErrors()));
        } catch (Exception exception) {

            exception.printStackTrace();
            response.status(500);
            response.json(new ApiError("INTERNAL_ERROR", "Р’РЅСѓС‚СЂРµРЅРЅСЏСЏ РѕС€РёР±РєР° СЃРµСЂРІРµСЂР°", java.util.Map.of()));
        }
        response.send(exchange);
    }

    // Р РµРіРёСЃС‚СЂР°С†РёСЏ РІСЃРµС… РјР°СЂС€СЂСѓС‚РѕРІ: auth, public, client, doctor, admin.
    private void register() {

        // [AUTH] СЂРµРіРёСЃС‚СЂР°С†РёСЏ, РІС…РѕРґ, РІС‹С…РѕРґ Рё /me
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
                throw new ApiException(401, "UNAUTHORIZED", "РўСЂРµР±СѓРµС‚СЃСЏ РІС…РѕРґ РІ СЃРёСЃС‚РµРјСѓ");
            }
            UserRow user = auth.userById(session.id());
            response.json(auth.response(user));
        });

        // [PUBLIC] РїСѓР±Р»РёС‡РЅС‹Р№ РєР°С‚Р°Р»РѕРі Р±РµР· РІС…РѕРґР°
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

        // [CLIENT] РјР°СЂС€СЂСѓС‚С‹ РєР»РёРµРЅС‚Р°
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

        // [DOCTOR] РјР°СЂС€СЂСѓС‚С‹ РІСЂР°С‡Р°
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

        // [ADMIN] РјР°СЂС€СЂСѓС‚С‹ Р°РґРјРёРЅРёСЃС‚СЂР°С‚РѕСЂР°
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

    // РЎРѕР·РґР°С‘С‚ СЃРµСЃСЃРёСЋ Рё СЃС‚Р°РІРёС‚ cookie SESSION.
    private void startSession(Response response, UserRow user) {
        String token = sessions.create(new Sessions.User(user.id(), user.fullName(), user.role()));
        response.cookie("SESSION", token, sessions.ttlSeconds());
    }

    // [HELPERS] СЃРµСЃСЃРёСЏ, id РёР· РїСѓС‚Рё, РїСЂРёС‡РёРЅР° РѕС‚РјРµРЅС‹
    private Sessions.User requireUser(Request request) {
        Sessions.User user = request.user();
        if (user == null) {
            throw new ApiException(401, "UNAUTHORIZED", "РўСЂРµР±СѓРµС‚СЃСЏ РІС…РѕРґ РІ СЃРёСЃС‚РµРјСѓ");
        }
        return user;
    }

    // Р§РёС‚Р°РµС‚ id РёР· path-РїР°СЂР°РјРµС‚СЂР°.
    private long id(Request request) {
        return longParam(request, "id");
    }

    // РџР°СЂСЃРёС‚ long; РѕС€РёР±РєР° -> 400.
    private long longParam(Request request, String name) {
        try {
            return Long.parseLong(request.param(name));
        } catch (Exception exception) {
            throw new ApiException(400, "VALIDATION_ERROR", "РќРµРєРѕСЂСЂРµРєС‚РЅС‹Р№ РёРґРµРЅС‚РёС„РёРєР°С‚РѕСЂ");
        }
    }

    // РџСЂРёС‡РёРЅР° РѕС‚РјРµРЅС‹ РјРѕР¶РµС‚ РѕС‚СЃСѓС‚СЃС‚РІРѕРІР°С‚СЊ.
    private String optionalReason(Request request) {
        CancelAppointmentRequest body = request.json(CancelAppointmentRequest.class);
        return body == null ? null : body.reason();
    }
}

