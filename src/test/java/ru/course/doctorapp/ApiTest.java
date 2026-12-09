package ru.course.doctorapp;

/*
 * FILE: ApiTest.java
 * ROLE: 6 интеграционных тестов реального HTTP API.
 * TECHNOLOGIES: JUnit 5 (@Test/@BeforeEach/@AfterEach/@TempDir),
 *               Java HttpClient, Jackson, временная SQLite.
 * IMPORTANT: тесты поднимают настоящий App на случайном порту, а не MockMvc.
 */

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiTest {

    /** Jackson для проверки JSON-ответов. */
    private static final ObjectMapper JSON = new ObjectMapper();

    /** JUnit создаёт отдельную временную папку на каждый тест. */
    @TempDir
    Path tempDir;

    /** Настоящее приложение с реальным HttpServer. */
    private App app;

    /** Стандартный HTTP-клиент JDK. */
    private HttpClient client;

    /** Базовый URL тестового сервера. */
    private String base;

    /** Cookie SESSION, которую вручную передаём в следующие запросы. */
    private String sessionCookie;

    /**
     * Перед каждым тестом:
     * - временная SQLite-база;
     * - порт 0 => свободный порт;
     * - запуск App.
     */
    @BeforeEach
    void setUp() {
        app = new App(tempDir.resolve("app.db").toString(), 0).start();
        base = app.baseUrl();
        client = HttpClient.newHttpClient();
    }

    /** После каждого теста останавливаем сервер и закрываем БД. */
    @AfterEach
    void tearDown() {
        app.close();
    }

    /** Публичная страница, 5 документов и PNG/PDF доступны без cookie. */
    @Test
    void publicDoctorPageAndDocumentsWorkWithoutLogin() throws Exception {
        HttpResponse<String> page = get("/doctor.html?id=2");
        assertEquals(200, page.statusCode());

        HttpResponse<String> documents = get("/api/public/doctors/2/documents");
        assertEquals(200, documents.statusCode());
        JsonNode list = JSON.readTree(documents.body());
        assertEquals(5, list.size());
        assertEquals("IMAGE", list.get(0).get("type").asText());
        assertEquals("PDF", list.get(2).get("type").asText());

        assertEquals(200, get("/documents/doctors/ivanova-diploma.png").statusCode());
        assertEquals(200, get("/documents/doctors/ivanova-certificate.pdf").statusCode());
    }

    /** Регистрация, cookie, /me и роли: клиент не должен получать админку. */
    @Test
    void registrationLoginAndCookieSessionWork() throws Exception {
        String email = "test-" + UUID.randomUUID() + "@clinic.ru";
        HttpResponse<String> register = post("/api/auth/register", """
                {"email":"%s","password":"client123","fullName":"Тестовый Клиент","phone":"+7 900 111-22-33"}
                """.formatted(email));
        assertEquals(201, register.statusCode());
        rememberCookie(register);

        HttpResponse<String> me = get("/api/auth/me");
        assertEquals(200, me.statusCode());
        assertEquals("CLIENT", JSON.readTree(me.body()).get("role").asText());

        assertEquals(403, get("/api/admin/statistics").statusCode());
        assertEquals(200, get("/api/client/appointments").statusCode());
    }

    /** Запись на слот и 409 SLOT_IS_BOOKED при повторной попытке. */
    @Test
    void clientCanBookAndDuplicateBookingIsRejected() throws Exception {
        login("client@clinic.ru", "client123");
        long slotId = firstPublicSlot(2);

        HttpResponse<String> first = post("/api/client/appointments", "{\"slotId\":" + slotId + "}");
        assertEquals(201, first.statusCode());

        HttpResponse<String> second = post("/api/client/appointments", "{\"slotId\":" + slotId + "}");
        assertEquals(409, second.statusCode());
        assertEquals("SLOT_IS_BOOKED", JSON.readTree(second.body()).get("code").asText());
    }

    /** Врач генерирует слоты; клиент получает 403 на врачебном API. */
    @Test
    void doctorCanCreateScheduleAndClientCannotUseDoctorApi() throws Exception {
        login("doctor@clinic.ru", "doctor123");
        String date = LocalDate.now().plusDays(5).toString();
        HttpResponse<String> created = post("/api/doctor/slots", """
                {"date":"%s","startTime":"14:00","endTime":"15:00","slotMinutes":30}
                """.formatted(date));
        assertEquals(201, created.statusCode());
        assertTrue(JSON.readTree(created.body()).get("created").asInt() > 0);

        login("client@clinic.ru", "client123");
        assertEquals(403, get("/api/doctor/statistics").statusCode());
    }

    /** Администратор создаёт специальность и врача, статистика доступна. */
    @Test
    void adminCanCreateSpecialtyAndDoctor() throws Exception {
        login("admin@clinic.ru", "admin123");
        HttpResponse<String> specialty = post("/api/admin/specialties",
                "{\"name\":\"Офтальмолог\",\"description\":\"Зрение\"}");
        assertEquals(201, specialty.statusCode());
        long specialtyId = JSON.readTree(specialty.body()).get("id").asLong();

        String email = "doctor-" + UUID.randomUUID() + "@clinic.ru";
        HttpResponse<String> doctor = post("/api/admin/doctors", """
                {"email":"%s","password":"doctor123","fullName":"Новый Врач",
                 "phone":"+7 900 222-33-44","specialtyId":%d,"experienceYears":5,
                 "bio":"Описание","photoUrl":null}
                """.formatted(email, specialtyId));
        assertEquals(201, doctor.statusCode());
        assertEquals(200, get("/api/admin/statistics").statusCode());
        assertEquals(email, JSON.readTree(doctor.body()).get("email").asText());
    }

    /** Гость — 401, врач на клиентском API — 403. */
    @Test
    void guestGetsUnauthorizedForClientApiAndWrongRoleGetsForbidden() throws Exception {
        assertEquals(401, get("/api/client/appointments").statusCode());
        login("doctor@clinic.ru", "doctor123");
        assertEquals(403, get("/api/client/appointments").statusCode());
    }

    /** Выполняет вход и запоминает выданную cookie SESSION. */
    private void login(String email, String password) throws Exception {
        HttpResponse<String> response = post("/api/auth/login",
                "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}");
        assertEquals(200, response.statusCode());
        rememberCookie(response);
    }

    /**
     * Достаёт из Set-Cookie только пару SESSION=..., без Path/HttpOnly,
     * и вручную отправляет её в последующих запросах.
     */
    private void rememberCookie(HttpResponse<String> response) {
        sessionCookie = response.headers().firstValue("Set-Cookie")
                .map(value -> value.split(";", 2)[0])
                .orElse(null);
    }

    /** Берёт первый свободный слот врача из публичного API. */
    private long firstPublicSlot(long doctorId) throws Exception {
        HttpResponse<String> response = get("/api/public/doctors/" + doctorId + "/slots");
        assertEquals(200, response.statusCode());
        JsonNode slots = JSON.readTree(response.body());
        assertTrue(slots.size() > 0);
        return slots.get(0).get("id").asLong();
    }

    /** GET-запрос с текущей cookie. */
    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path)).GET();
        if (sessionCookie != null) {
            builder.header("Cookie", sessionCookie);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    /** POST JSON-запроса с текущей cookie. */
    private HttpResponse<String> post(String path, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (sessionCookie != null) {
            builder.header("Cookie", sessionCookie);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }
}
