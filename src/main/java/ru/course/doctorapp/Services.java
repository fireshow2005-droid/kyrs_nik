package ru.course.doctorapp;

/*
 * FILE: Services.java
 * ROLE: вся бизнес-логика и SQL, шесть вложенных сервисов.
 * TECHNOLOGIES: jBCrypt, java.time, JDBC через Db, DTO, Web.ApiException.
 * RULE: SQL пишется рядом с операцией; ORM и отдельного repository-слоя нет.
 * TRANSACTIONS: только Db.transaction; сервис не делает commit вручную.
 */

import org.mindrot.jbcrypt.BCrypt;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static ru.course.doctorapp.Dtos.*;

/**
 * Вся бизнес-логика в одном файле. Каждый сервис — статический вложенный класс.
 * SQL намеренно написан рядом с операцией, чтобы не было «магии» ORM.
 */
public final class Services {

    /** Формат даты-времени в БД: 2026-12-09T10:30:00. */
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    /** Формат даты без времени: 2026-12-09. */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    /** Если период не задан, расписание показывается на 14 дней. */
    private static final int DEFAULT_DAYS = 14;

    /** Максимальный диапазон расписания — 90 дней. */
    private static final int MAX_RANGE_DAYS = 90;

    /** За одну генерацию можно создать не более 100 слотов. */
    private static final int MAX_SLOTS = 100;

    /** Утилитарный класс: нельзя создать new Services(). */
    private Services() {
    }

    /**
     * Полная строка пользователя для аутентификации.
     * В отличие от DTO, здесь есть passwordHash — наружу он не отдаётся.
     */
    public record UserRow(long id, String email, String passwordHash, String fullName,
                          String phone, Role role, boolean active) {
    }

    /** Слот + вычисленный признак booked; используется планировщиком. */
    private record SlotRow(long id, long doctorId, String startsAt, String endsAt, boolean booked) {
    }

    /** Строка записи с JOIN-полями клиента, врача и специальности. */
    private record AppointmentRow(
            long id, long clientId, String clientName, long doctorId, String doctorName,
            String specialtyName, long slotId, String startsAt, String endsAt,
            String status, String cancelReason, String createdAt
    ) {
    }

    /** Строка отзыва с JOIN-полями и статусом модерации. */
    private record ReviewRow(
            long id, long appointmentId, long clientId, String clientName,
            long doctorId, String doctorName, String specialtyName, String startsAt,
            int rating, String comment, String status, String createdAt, String moderatedAt
    ) {
    }

    /**
     * Регистрация, вход и данные текущего пользователя.
     * Пароли сравниваются только через BCrypt.
     */
    public static final class AuthService {
        private final Db db;

        public AuthService(Db db) {
            this.db = db;
        }

        /** Валидирует поля, проверяет уникальность email и создаёт клиента. */
        public UserRow register(RegisterRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String email = validateEmail(request == null ? null : request.email(), errors);
            String password = required(request == null ? null : request.password(), "password", "Укажите пароль", errors);
            String fullName = required(request == null ? null : request.fullName(), "fullName", "Укажите ФИО", errors);
            String phone = required(request == null ? null : request.phone(), "phone", "Укажите телефон", errors);
            if (password != null && password.length() < 8) {
                errors.put("password", "Пароль должен содержать не менее 8 символов");
            }
            failValidation(errors);

            if (exists(email)) {
                throw new Web.ApiException(409, "EMAIL_ALREADY_EXISTS", "Пользователь с таким email уже зарегистрирован");
            }
            long id = db.insert(
                    "INSERT INTO users (email, password_hash, full_name, phone, role) VALUES (?, ?, ?, ?, 'CLIENT')",
                    email, BCrypt.hashpw(password, BCrypt.gensalt()), fullName.trim(), phone.trim()
            );
            return userById(id);
        }

        /** Проверяет email/пароль и активность аккаунта. */
        public UserRow login(LoginRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String email = validateEmail(request == null ? null : request.email(), errors);
            String password = required(request == null ? null : request.password(), "password", "Укажите пароль", errors);
            failValidation(errors);

            UserRow user = findByEmail(email);
            if (user == null || !BCrypt.checkpw(password, user.passwordHash())) {
                throw new Web.ApiException(401, "UNAUTHORIZED", "Неверный email или пароль");
            }
            if (!user.active()) {
                throw new Web.ApiException(403, "ACCOUNT_DISABLED", "Учётная запись отключена");
            }
            return user;
        }

        /** Загружает пользователя для /api/auth/me и профилей кабинетов. */
        public UserRow userById(long id) {
            UserRow user = db.queryOne(
                    "SELECT id, email, password_hash, full_name, phone, role, is_active FROM users WHERE id = ?",
                    rs -> mapUser(rs), id
            );
            if (user == null) {
                throw new Web.ApiException(401, "UNAUTHORIZED", "Пользователь не найден");
            }
            return user;
        }

        /** Превращает внутреннюю строку UserRow в публичный JSON-DTO. */
        public UserResponse response(UserRow user) {
            return new UserResponse(user.id(), user.email(), user.fullName(), user.phone(),
                    user.role().name(), user.role().title());
        }

        /** SELECT пользователя по email без учёта регистра. */
        private UserRow findByEmail(String email) {
            return db.queryOne(
                    "SELECT id, email, password_hash, full_name, phone, role, is_active FROM users WHERE email = ? COLLATE NOCASE",
                    rs -> mapUser(rs), email
            );
        }

        /** Проверка занятости email перед регистрацией. */
        private boolean exists(String email) {
            return db.count("SELECT COUNT(*) FROM users WHERE email = ? COLLATE NOCASE", email) > 0;
        }
    }

    /**
     * Каталог врачей, специальности и документы.
     * Публичные методы отдают только активных врачей.
     */
    public static final class DoctorService {
        private final Db db;

        public DoctorService(Db db) {
            this.db = db;
        }

        /** Справочник специальностей по алфавиту. */
        public List<SpecialtyResponse> specialties() {
            return db.query("SELECT id, name, description FROM specialties ORDER BY name",
                    rs -> new SpecialtyResponse(rs.getLong("id"), rs.getString("name"), rs.getString("description")));
        }

        /** Создаёт специальность, если такого названия ещё нет. */
        public SpecialtyResponse createSpecialty(CreateSpecialtyRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String name = required(request == null ? null : request.name(), "name", "Укажите название", errors).trim();
            failValidation(errors);
            if (db.count("SELECT COUNT(*) FROM specialties WHERE name = ?", name) > 0) {
                throw new Web.ApiException(409, "SPECIALTY_ALREADY_EXISTS", "Такая специальность уже существует");
            }
            long id = db.insert("INSERT INTO specialties (name, description) VALUES (?, ?)",
                    name, trimToNull(request.description()));
            return new SpecialtyResponse(id, name, trimToNull(request.description()));
        }

        /** Поиск по специальности и фамилии; рейтинг считается по одобренным отзывам. */
        public List<DoctorCardResponse> search(Long specialtyId, String query) {
            StringBuilder sql = new StringBuilder(BASE_DOCTOR_SELECT);
            sql.append(" WHERE u.role = 'DOCTOR' AND u.is_active = 1");
            List<Object> params = new ArrayList<>();
            if (specialtyId != null) {
                sql.append(" AND dp.specialty_id = ?");
                params.add(specialtyId);
            }
            if (query != null && !query.isBlank()) {
                sql.append(" AND LOWER(u.full_name) LIKE ?");
                params.add("%" + query.trim().toLowerCase(Locale.ROOT) + "%");
            }
            sql.append(" GROUP BY u.id, u.full_name, dp.specialty_id, s.name, dp.experience_years, dp.bio, dp.photo_url ORDER BY u.full_name");
            return db.query(sql.toString(), rs -> mapDoctorCard(rs), params.toArray());
        }

        /** Публичная карточка только активного врача. */
        public DoctorCardResponse publicDoctor(long id) {
            return requireDoctor(id, true);
        }

        /** Дипломы и сертификаты: IMAGE и PDF, отсортированные по sort_order. */
        public List<DoctorDocumentResponse> documents(long doctorId) {
            requireDoctor(doctorId, true);
            return db.query(
                    "SELECT id, title, doc_type, url, preview_url FROM doctor_documents WHERE doctor_id = ? ORDER BY sort_order, id",
                    rs -> new DoctorDocumentResponse(rs.getLong("id"), rs.getString("title"),
                            rs.getString("doc_type"), rs.getString("url"), rs.getString("preview_url")),
                    doctorId
            );
        }

        /** Админский список всех врачей, включая отключённых. */
        public List<AdminDoctorResponse> adminDoctors() {
            return db.query("""
                            SELECT u.id, u.full_name, u.email, u.phone, dp.specialty_id, s.name AS specialty_name,
                                   dp.experience_years, dp.bio, dp.photo_url, u.is_active
                            FROM users u
                            JOIN doctor_profiles dp ON dp.user_id = u.id
                            JOIN specialties s ON s.id = dp.specialty_id
                            WHERE u.role = 'DOCTOR'
                            ORDER BY u.full_name
                            """,
                    rs -> new AdminDoctorResponse(rs.getLong("id"), rs.getString("full_name"),
                            rs.getString("email"), rs.getString("phone"), rs.getLong("specialty_id"),
                            rs.getString("specialty_name"), rs.getInt("experience_years"),
                            rs.getString("bio"), rs.getString("photo_url"), rs.getInt("is_active") == 1));
        }

        /** Создаёт пользователя-врача и профиль в одной транзакции. */
        public AdminDoctorResponse createDoctor(CreateDoctorRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String email = validateEmail(request == null ? null : request.email(), errors);
            String password = required(request == null ? null : request.password(), "password", "Укажите пароль", errors);
            String fullName = required(request == null ? null : request.fullName(), "fullName", "Укажите ФИО", errors);
            String phone = required(request == null ? null : request.phone(), "phone", "Укажите телефон", errors);
            if (request == null || request.specialtyId() == null) {
                errors.put("specialtyId", "Выберите специальность");
            }
            if (password != null && password.length() < 8) {
                errors.put("password", "Пароль должен содержать не менее 8 символов");
            }
            failValidation(errors);
            if (db.count("SELECT COUNT(*) FROM users WHERE email = ? COLLATE NOCASE", email) > 0) {
                throw new Web.ApiException(409, "EMAIL_ALREADY_EXISTS", "Пользователь с таким email уже существует");
            }
            requireSpecialty(request.specialtyId());

            long id = db.transaction(() -> {
                long userId = db.insert(
                        "INSERT INTO users (email, password_hash, full_name, phone, role) VALUES (?, ?, ?, ?, 'DOCTOR')",
                        email, BCrypt.hashpw(password, BCrypt.gensalt()), fullName.trim(), phone.trim()
                );
                db.update("INSERT INTO doctor_profiles (user_id, specialty_id, experience_years, bio, photo_url) VALUES (?, ?, ?, ?, ?)",
                        userId, request.specialtyId(), request.experienceYears(), trimToNull(request.bio()), trimToNull(request.photoUrl()));
                return userId;
            });
            return adminDoctor(id);
        }

        /** Обновляет пользователя и профиль; active=false скрывает врача из каталога. */
        public AdminDoctorResponse updateDoctor(long id, UpdateDoctorRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String fullName = required(request == null ? null : request.fullName(), "fullName", "Укажите ФИО", errors);
            String phone = required(request == null ? null : request.phone(), "phone", "Укажите телефон", errors);
            if (request == null || request.specialtyId() == null) {
                errors.put("specialtyId", "Выберите специальность");
            }
            failValidation(errors);
            requireSpecialty(request.specialtyId());
            db.transaction(() -> {
                int updated = db.update("UPDATE users SET full_name = ?, phone = ?, is_active = ? WHERE id = ? AND role = 'DOCTOR'",
                        fullName.trim(), phone.trim(), request.active() ? 1 : 0, id);
                if (updated == 0) {
                    throw new Web.ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
                }
                db.update("UPDATE doctor_profiles SET specialty_id = ?, experience_years = ?, bio = ?, photo_url = ? WHERE user_id = ?",
                        request.specialtyId(), request.experienceYears(), trimToNull(request.bio()),
                        trimToNull(request.photoUrl()), id);
                return null;
            });
            return adminDoctor(id);
        }

        /**
         * Загружает врача или бросает 404.
         *
         * @param id         id пользователя-врача
         * @param activeOnly true — только is_active=1
         */
        public DoctorCardResponse requireDoctor(long id, boolean activeOnly) {
            DoctorCardResponse doctor = db.queryOne(
                    BASE_DOCTOR_SELECT + " WHERE u.id = ?" + (activeOnly ? " AND u.is_active = 1" : "")
                            + " GROUP BY u.id",
                    rs -> mapDoctorCard(rs), id
            );
            if (doctor == null) {
                throw new Web.ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
            }
            return doctor;
        }

        /** Загружает админскую карточку или бросает 404. */
        private AdminDoctorResponse adminDoctor(long id) {
            AdminDoctorResponse doctor = db.queryOne("""
                            SELECT u.id, u.full_name, u.email, u.phone, dp.specialty_id, s.name AS specialty_name,
                                   dp.experience_years, dp.bio, dp.photo_url, u.is_active
                            FROM users u JOIN doctor_profiles dp ON dp.user_id = u.id
                            JOIN specialties s ON s.id = dp.specialty_id
                            WHERE u.id = ? AND u.role = 'DOCTOR'
                            """,
                    rs -> new AdminDoctorResponse(rs.getLong("id"), rs.getString("full_name"),
                            rs.getString("email"), rs.getString("phone"), rs.getLong("specialty_id"),
                            rs.getString("specialty_name"), rs.getInt("experience_years"),
                            rs.getString("bio"), rs.getString("photo_url"), rs.getInt("is_active") == 1), id);
            if (doctor == null) {
                throw new Web.ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
            }
            return doctor;
        }

        /** Проверяет, что специальность существует. */
        private void requireSpecialty(long id) {
            if (db.count("SELECT COUNT(*) FROM specialties WHERE id = ?", id) == 0) {
                throw new Web.ApiException(400, "SPECIALTY_NOT_FOUND", "Специальность не найдена");
            }
        }

        /*
         * Базовый SELECT карточки врача.
         * LEFT JOIN reviews нужен, чтобы врач без отзывов тоже попал в каталог.
         * AVG и COUNT считают только APPROVED-отзывы.
         */
        private static final String BASE_DOCTOR_SELECT = """
                SELECT u.id, u.full_name, dp.specialty_id, s.name AS specialty_name,
                       dp.experience_years, dp.bio, dp.photo_url,
                       COALESCE(AVG(CASE WHEN r.status = 'APPROVED' THEN r.rating END), 0) AS rating,
                       COUNT(CASE WHEN r.status = 'APPROVED' THEN 1 END) AS review_count
                FROM users u
                JOIN doctor_profiles dp ON dp.user_id = u.id
                JOIN specialties s ON s.id = dp.specialty_id
                LEFT JOIN reviews r ON r.doctor_id = u.id
                """;
    }

    /**
     * Расписание: свободные слоты для клиента, полное расписание для врача/админа,
     * генерация и удаление окон.
     */
    public static final class ScheduleService {
        private final Db db;
        private final DoctorService doctors;

        public ScheduleService(Db db, DoctorService doctors) {
            this.db = db;
            this.doctors = doctors;
        }

        /** Только будущие слоты без активной записи — для публичной карточки. */
        public List<SlotResponse> publicSlots(long doctorId) {
            doctors.requireDoctor(doctorId, true);
            String now = now();
            return db.query("""
                            SELECT s.id, s.doctor_id, s.starts_at, s.ends_at, 0 AS booked
                            FROM slots s
                            WHERE s.doctor_id = ? AND s.starts_at > ?
                              AND NOT EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = s.id AND a.status = 'BOOKED')
                            ORDER BY s.starts_at
                            """,
                    rs -> slot(rs, true), doctorId, now);
        }

        /** Расписание за период; available=false означает, что слот уже занят. */
        public List<SlotResponse> schedule(long doctorId, String from, String to, boolean activeOnly) {
            doctors.requireDoctor(doctorId, activeOnly);
            Period period = period(from, to);
            return db.query("""
                            SELECT s.id, s.doctor_id, s.starts_at, s.ends_at,
                                   EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = s.id AND a.status = 'BOOKED') AS booked
                            FROM slots s
                            WHERE s.doctor_id = ? AND s.starts_at >= ? AND s.starts_at < ?
                            ORDER BY s.starts_at
                            """,
                    rs -> slot(rs, rs.getInt("booked") == 0), doctorId, period.from(), period.toExclusive());
        }

        /**
         * Генерирует окна на одну дату с шагом slotMinutes.
         * INSERT OR IGNORE не дублирует уже существующие слоты.
         */
        public GenerateSlotsResponse generate(long doctorId, GenerateSlotsRequest request, boolean activeOnly) {
            doctors.requireDoctor(doctorId, activeOnly);
            Map<String, String> errors = new LinkedHashMap<>();
            LocalDate date = parseDate(request == null ? null : request.date(), errors);
            LocalTime start = parseTime(request == null ? null : request.startTime(), "startTime", errors);
            LocalTime end = parseTime(request == null ? null : request.endTime(), "endTime", errors);
            failValidation(errors);
            if (!start.isBefore(end)) {
                throw invalidSlot("Время окончания должно быть позже начала");
            }
            int minutes = request.slotMinutes();
            if (minutes < 10 || minutes > 240) {
                throw invalidSlot("Длительность должна быть от 10 до 240 минут");
            }
            LocalDateTime first = LocalDateTime.of(date, start);
            if (!first.isAfter(LocalDateTime.now().withSecond(0).withNano(0))) {
                throw invalidSlot("Нельзя создавать слоты в прошлом");
            }
            int count = (int) (Duration.between(start, end).toMinutes() / minutes);
            if (count == 0) {
                throw invalidSlot("Интервал слишком короткий");
            }
            if (count > MAX_SLOTS) {
                throw invalidSlot("За один раз можно создать не более " + MAX_SLOTS + " слотов");
            }
            int created = db.transaction(() -> {
                int inserted = 0;
                for (int index = 0; index < count; index += 1) {
                    LocalDateTime slotStart = first.plusMinutes((long) index * minutes);
                    inserted += db.update("INSERT OR IGNORE INTO slots (doctor_id, starts_at, ends_at) VALUES (?, ?, ?)",
                            doctorId, slotStart.format(FORMATTER), slotStart.plusMinutes(minutes).format(FORMATTER));
                }
                return inserted;
            });
            return new GenerateSlotsResponse(created, count - created);
        }

        /** Удалить слот может только его врач и только если слот не занят. */
        public void delete(long doctorId, long slotId) {
            SlotRow slot = db.queryOne("""
                            SELECT id, doctor_id, starts_at, ends_at,
                                   EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = slots.id AND a.status = 'BOOKED') AS booked
                            FROM slots WHERE id = ?
                            """, rs -> new SlotRow(rs.getLong("id"), rs.getLong("doctor_id"),
                            rs.getString("starts_at"), rs.getString("ends_at"), rs.getInt("booked") == 1), slotId);
            if (slot == null) {
                throw new Web.ApiException(404, "SLOT_NOT_FOUND", "Слот не найден");
            }
            if (slot.doctorId() != doctorId) {
                throw new Web.ApiException(403, "FORBIDDEN", "Нельзя удалить чужой слот");
            }
            if (slot.booked()) {
                throw new Web.ApiException(409, "SLOT_IS_BOOKED", "Нельзя удалить слот с активной записью");
            }
            db.update("DELETE FROM slots WHERE id = ?", slotId);
        }

        /** ResultSet -> SlotResponse; available зависит от статуса записи. */
        private SlotResponse slot(java.sql.ResultSet rs, boolean available) throws java.sql.SQLException {
            return new SlotResponse(rs.getLong("id"), rs.getLong("doctor_id"),
                    rs.getString("starts_at"), rs.getString("ends_at"), available);
        }

        /** Проверяет и нормализует период расписания. */
        private Period period(String from, String to) {
            try {
                LocalDate fromDate = from == null || from.isBlank() ? LocalDate.now() : LocalDate.parse(from);
                LocalDate toDate = to == null || to.isBlank() ? fromDate.plusDays(DEFAULT_DAYS - 1) : LocalDate.parse(to);
                if (toDate.isBefore(fromDate) || ChronoUnit.DAYS.between(fromDate, toDate) > MAX_RANGE_DAYS) {
                    throw new Web.ApiException(400, "INVALID_DATE_RANGE", "Некорректный период");
                }
                return new Period(fromDate.atStartOfDay().format(FORMATTER),
                        toDate.plusDays(1).atStartOfDay().format(FORMATTER));
            } catch (DateTimeParseException exception) {
                throw new Web.ApiException(400, "INVALID_DATE_RANGE", "Дата должна быть в формате YYYY-MM-DD");
            }
        }
    }

    /**
     * Жизненный цикл записи: создание, список, отмена, перенос и завершение.
     * Каждое изменение статуса пишется в appointment_events.
     */
    public static final class AppointmentService {
        private final Db db;

        public AppointmentService(Db db) {
            this.db = db;
        }

        /**
         * Запись на слот. Проверки и INSERT находятся в одной транзакции,
         * а уникальный индекс в БД — последняя защита от двойного бронирования.
         */
        public AppointmentResponse create(long clientId, long slotId) {
            return db.transaction(() -> {
                SlotRow slot = slot(slotId);
                if (slot.booked()) {
                    throw new Web.ApiException(409, "SLOT_IS_BOOKED", "Слот уже занят");
                }
                if (!LocalDateTime.parse(slot.startsAt(), FORMATTER).isAfter(nowDateTime())) {
                    throw new Web.ApiException(409, "SLOT_NOT_AVAILABLE", "Нельзя записаться на прошедший слот");
                }
                if (db.count("SELECT COUNT(*) FROM users WHERE id = ? AND role = 'DOCTOR' AND is_active = 1", slot.doctorId()) == 0) {
                    throw new Web.ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
                }
                if (overlap(clientId, slot.startsAt(), slot.endsAt(), -1)) {
                    throw new Web.ApiException(409, "TIME_CONFLICT", "У вас уже есть приём на это время");
                }
                long id;
                try {
                    id = db.insert("INSERT INTO appointments (client_id, doctor_id, slot_id, status) VALUES (?, ?, ?, 'BOOKED')",
                            clientId, slot.doctorId(), slotId);
                } catch (RuntimeException exception) {
                    throw new Web.ApiException(409, "SLOT_IS_BOOKED", "Слот уже занят");
                }
                event(id, "CREATED", clientId, null, slotId, null);
                return response(id, Role.CLIENT, clientId);
            });
        }

        // Списки строятся одним SQL-запросом с JOIN, а флаги кнопок считает response().
        /** Приёмы конкретного клиента. */
        public List<AppointmentResponse> listClient(long clientId) {
            return db.query(BASE_APPOINTMENT + " WHERE a.client_id = ? ORDER BY s.starts_at",
                    rs -> mapAppointment(rs), clientId).stream().map(row -> response(row, Role.CLIENT, clientId)).toList();
        }

        /** Приёмы конкретного врача. */
        public List<AppointmentResponse> listDoctor(long doctorId) {
            return db.query(BASE_APPOINTMENT + " WHERE a.doctor_id = ? ORDER BY s.starts_at",
                    rs -> mapAppointment(rs), doctorId).stream().map(row -> response(row, Role.DOCTOR, doctorId)).toList();
        }

        /** Все приёмы для администратора. */
        public List<AppointmentResponse> listAdmin() {
            return db.query(BASE_APPOINTMENT + " ORDER BY s.starts_at",
                    rs -> mapAppointment(rs)).stream().map(row -> response(row, Role.ADMIN, 0)).toList();
        }

        /**
         * Отмена: только BOOKED. Клиент — не позднее чем за 2 часа,
         * врач/админ — позже, но с обязательной причиной.
         */
        public AppointmentResponse cancel(long id, long actorId, Role role, String reason) {
            return db.transaction(() -> {
                AppointmentRow row = require(id);
                access(row, actorId, role);
                if (!"BOOKED".equals(row.status())) {
                    throw notActive();
                }
                String normalized = trimToNull(reason);
                if (role == Role.CLIENT && LocalDateTime.parse(row.startsAt(), FORMATTER)
                        .isBefore(nowDateTime().plusHours(2))) {
                    throw new Web.ApiException(409, "CANCELLATION_TOO_LATE", "Отменить можно не позднее чем за 2 часа");
                }
                if (role != Role.CLIENT && normalized == null) {
                    throw new Web.ApiException(400, "CANCEL_REASON_REQUIRED", "Укажите причину отмены");
                }
                int updated = db.update("""
                                UPDATE appointments SET status = 'CANCELLED', cancelled_by = ?, cancel_reason = ?, cancelled_at = ?
                                WHERE id = ? AND status = 'BOOKED'
                                """, actorId, normalized, now(), id);
                if (updated == 0) {
                    throw notActive();
                }
                event(id, "CANCELLED", actorId, null, null, normalized);
                return response(id, role, actorId);
            });
        }

        /**
         * Перенос: только тот же врач, свободный будущий слот,
         * без пересечения с другими записями клиента.
         */
        public AppointmentResponse reschedule(long id, long actorId, Role role, long newSlotId) {
            return db.transaction(() -> {
                if (role == Role.DOCTOR) {
                    throw new Web.ApiException(403, "FORBIDDEN", "Врач не может переносить запись");
                }
                AppointmentRow row = require(id);
                access(row, actorId, role);
                if (!"BOOKED".equals(row.status())) {
                    throw notActive();
                }
                if (role == Role.CLIENT && LocalDateTime.parse(row.startsAt(), FORMATTER)
                        .isBefore(nowDateTime().plusHours(2))) {
                    throw new Web.ApiException(409, "RESCHEDULE_TOO_LATE", "Перенести можно не позднее чем за 2 часа");
                }
                SlotRow newSlot = slot(newSlotId);
                if (newSlot.booked()) {
                    throw new Web.ApiException(409, "SLOT_IS_BOOKED", "Новый слот уже занят");
                }
                if (!LocalDateTime.parse(newSlot.startsAt(), FORMATTER).isAfter(nowDateTime())) {
                    throw new Web.ApiException(409, "SLOT_NOT_AVAILABLE", "Нельзя перенести на прошедший слот");
                }
                if (newSlot.doctorId() != row.doctorId()) {
                    throw new Web.ApiException(400, "RESCHEDULE_TO_ANOTHER_DOCTOR", "Перенести можно только к тому же врачу");
                }
                if (overlap(row.clientId(), newSlot.startsAt(), newSlot.endsAt(), id)) {
                    throw new Web.ApiException(409, "TIME_CONFLICT", "У вас уже есть приём на это время");
                }
                int updated = db.update("UPDATE appointments SET slot_id = ?, rescheduled_at = ? WHERE id = ? AND status = 'BOOKED'",
                        newSlotId, now(), id);
                if (updated == 0) {
                    throw notActive();
                }
                event(id, "RESCHEDULED", actorId, row.slotId(), newSlotId, null);
                return response(id, role, actorId);
            });
        }

        /** Завершить может только врач-владелец и только после времени окончания. */
        public AppointmentResponse complete(long id, long doctorId) {
            return db.transaction(() -> {
                AppointmentRow row = require(id);
                if (row.doctorId() != doctorId) {
                    throw new Web.ApiException(403, "FORBIDDEN", "Это не ваш приём");
                }
                if (!"BOOKED".equals(row.status())) {
                    throw notActive();
                }
                if (nowDateTime().isBefore(LocalDateTime.parse(row.endsAt(), FORMATTER))) {
                    throw new Web.ApiException(409, "APPOINTMENT_NOT_FINISHED", "Завершить можно только после окончания приёма");
                }
                int updated = db.update("UPDATE appointments SET status = 'COMPLETED', completed_at = ? WHERE id = ? AND status = 'BOOKED'",
                        now(), id);
                if (updated == 0) {
                    throw notActive();
                }
                event(id, "COMPLETED", doctorId, null, null, null);
                return response(id, Role.DOCTOR, doctorId);
            });
        }

        /** Загружает запись по id и строит DTO с флагами. */
        private AppointmentResponse response(long id, Role role, long actorId) {
            return response(require(id), role, actorId);
        }

        /**
         * Вычисляет canCancel/canReschedule/canComplete, чтобы frontend
         * не дублировал бизнес-правила и не показывал недоступные кнопки.
         */
        private AppointmentResponse response(AppointmentRow row, Role role, long actorId) {
            LocalDateTime now = nowDateTime();
            LocalDateTime start = LocalDateTime.parse(row.startsAt(), FORMATTER);
            LocalDateTime end = LocalDateTime.parse(row.endsAt(), FORMATTER);
            boolean active = "BOOKED".equals(row.status());
            boolean client = role == Role.CLIENT && row.clientId() == actorId;
            boolean doctor = role == Role.DOCTOR && row.doctorId() == actorId;
            boolean admin = role == Role.ADMIN;
            boolean deadline = !start.isBefore(now.plusHours(2));
            boolean canCancel = active && (admin || doctor || (client && deadline));
            boolean canReschedule = active && (admin || (client && deadline));
            boolean canComplete = active && doctor && !now.isBefore(end);
            return new AppointmentResponse(row.id(), row.clientId(), row.clientName(), row.doctorId(),
                    row.doctorName(), row.specialtyName(), row.slotId(), row.startsAt(), row.endsAt(),
                    row.status(), statusTitle(row.status()), row.cancelReason(), row.createdAt(),
                    canCancel, canReschedule, canComplete);
        }

        /** Загружает запись или бросает 404. */
        private AppointmentRow require(long id) {
            AppointmentRow row = db.queryOne(BASE_APPOINTMENT + " WHERE a.id = ?", rs -> mapAppointment(rs), id);
            if (row == null) {
                throw new Web.ApiException(404, "APPOINTMENT_NOT_FOUND", "Запись не найдена");
            }
            return row;
        }

        /** Загружает слот или бросает 404. */
        private SlotRow slot(long id) {
            SlotRow slot = db.queryOne("""
                            SELECT id, doctor_id, starts_at, ends_at,
                                   EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = slots.id AND a.status = 'BOOKED') AS booked
                            FROM slots WHERE id = ?
                            """, rs -> new SlotRow(rs.getLong("id"), rs.getLong("doctor_id"),
                            rs.getString("starts_at"), rs.getString("ends_at"), rs.getInt("booked") == 1), id);
            if (slot == null) {
                throw new Web.ApiException(404, "SLOT_NOT_FOUND", "Слот не найден");
            }
            return slot;
        }

        /** Пересечение интервалов: [start, end) у двух активных записей клиента. */
        private boolean overlap(long clientId, String startsAt, String endsAt, long excludedId) {
            return db.count("""
                            SELECT COUNT(*) FROM appointments a JOIN slots s ON s.id = a.slot_id
                            WHERE a.client_id = ? AND a.status = 'BOOKED'
                              AND s.starts_at < ? AND s.ends_at > ? AND a.id <> ?
                            """, clientId, endsAt, startsAt, excludedId) > 0;
        }

        /** Проверяет владельца записи для CLIENT/DOCTOR. */
        private void access(AppointmentRow row, long actorId, Role role) {
            if (role == Role.CLIENT && row.clientId() != actorId) {
                throw new Web.ApiException(403, "FORBIDDEN", "Это не ваша запись");
            }
            if (role == Role.DOCTOR && row.doctorId() != actorId) {
                throw new Web.ApiException(403, "FORBIDDEN", "Это не ваш приём");
            }
        }

        /** История действий: CREATED, CANCELLED, RESCHEDULED, COMPLETED. */
        private void event(long appointmentId, String type, Long actorId, Long oldSlotId, Long newSlotId, String comment) {
            db.update("INSERT INTO appointment_events (appointment_id, event_type, actor_id, old_slot_id, new_slot_id, comment) VALUES (?, ?, ?, ?, ?, ?)",
                    appointmentId, type, actorId, oldSlotId, newSlotId, comment);
        }

        private Web.ApiException notActive() {
            return new Web.ApiException(409, "APPOINTMENT_NOT_ACTIVE", "Действие доступно только для активной записи");
        }

        /*
         * Базовый SELECT записи: сразу JOIN-ит клиента, врача, специальность и слот,
         * чтобы не делать несколько запросов на одну карточку.
         */
        private static final String BASE_APPOINTMENT = """
                SELECT a.id, a.client_id, cu.full_name AS client_name, a.doctor_id, du.full_name AS doctor_name,
                       sp.name AS specialty_name, a.slot_id, s.starts_at, s.ends_at, a.status,
                       a.cancel_reason, a.created_at
                FROM appointments a
                JOIN users cu ON cu.id = a.client_id
                JOIN users du ON du.id = a.doctor_id
                JOIN doctor_profiles dp ON dp.user_id = a.doctor_id
                JOIN specialties sp ON sp.id = dp.specialty_id
                JOIN slots s ON s.id = a.slot_id
                """;
    }

    /**
     * Отзывы: создание после завершённого приёма, модерация администратором,
     * публикация только APPROVED.
     */
    public static final class ReviewService {
        private final Db db;

        public ReviewService(Db db) {
            this.db = db;
        }

        /** Один отзыв на завершённый приём; создаётся в статусе PENDING. */
        public ReviewResponse create(long clientId, long appointmentId, CreateReviewRequest request) {
            AppointmentRow appointment = appointment(appointmentId);
            if (appointment.clientId() != clientId) {
                throw new Web.ApiException(403, "FORBIDDEN", "Это не ваша запись");
            }
            if (!"COMPLETED".equals(appointment.status())) {
                throw new Web.ApiException(409, "APPOINTMENT_NOT_COMPLETED", "Отзыв можно оставить только после завершения");
            }
            if (db.count("SELECT COUNT(*) FROM reviews WHERE appointment_id = ?", appointmentId) > 0) {
                throw new Web.ApiException(409, "REVIEW_ALREADY_EXISTS", "Отзыв уже существует");
            }
            validateRating(request);
            long id = db.insert("""
                            INSERT INTO reviews (appointment_id, client_id, doctor_id, rating, comment, status)
                            VALUES (?, ?, ?, ?, ?, 'PENDING')
                            """, appointmentId, clientId, appointment.doctorId(), request.rating(), trimToNull(request.comment()));
            return response(id);
        }

        /** Исправить можно только отклонённый отзыв; после правки он снова на модерации. */
        public ReviewResponse update(long clientId, long reviewId, CreateReviewRequest request) {
            validateRating(request);
            ReviewRow review = require(reviewId);
            if (review.clientId() != clientId) {
                throw new Web.ApiException(403, "FORBIDDEN", "Это не ваш отзыв");
            }
            if (!"REJECTED".equals(review.status())) {
                throw new Web.ApiException(409, "REVIEW_NOT_EDITABLE", "Изменить можно только отклонённый отзыв");
            }
            int updated = db.update("""
                            UPDATE reviews SET rating = ?, comment = ?, status = 'PENDING', moderated_by = NULL, moderated_at = NULL
                            WHERE id = ? AND status = 'REJECTED'
                            """, request.rating(), trimToNull(request.comment()), reviewId);
            if (updated == 0) {
                throw new Web.ApiException(409, "REVIEW_NOT_EDITABLE", "Отзыв уже нельзя изменить");
            }
            return response(reviewId);
        }

        /** Все отзывы клиента, включая PENDING/REJECTED. */
        public List<ReviewResponse> clientReviews(long clientId) {
            return db.query(BASE_REVIEW + " WHERE r.client_id = ? ORDER BY r.created_at DESC",
                    rs -> mapReview(rs), clientId).stream().map(row -> response(row, "REJECTED".equals(row.status()))).toList();
        }

        /** Публично показываются только одобренные отзывы. */
        public List<PublicReviewResponse> publicReviews(long doctorId) {
            return db.query("""
                            SELECT r.id, cu.full_name AS client_name, r.rating, r.comment, r.created_at
                            FROM reviews r JOIN users cu ON cu.id = r.client_id
                            WHERE r.doctor_id = ? AND r.status = 'APPROVED'
                            ORDER BY r.created_at DESC
                            """,
                    rs -> new PublicReviewResponse(rs.getLong("id"), rs.getString("client_name"),
                            rs.getInt("rating"), rs.getString("comment"), rs.getString("created_at")), doctorId);
        }

        /** Только APPROVED-отзывы врача. */
        public List<ReviewResponse> doctorReviews(long doctorId) {
            return db.query(BASE_REVIEW + " WHERE r.doctor_id = ? AND r.status = 'APPROVED' ORDER BY r.created_at DESC",
                    rs -> mapReview(rs), doctorId).stream().map(row -> response(row, false)).toList();
        }

        /** Очередь модерации; по умолчанию PENDING. */
        public List<ReviewResponse> queue(String status) {
            String value = status == null || status.isBlank() ? "PENDING" : status.toUpperCase(Locale.ROOT);
            return db.query(BASE_REVIEW + " WHERE r.status = ? ORDER BY r.created_at",
                    rs -> mapReview(rs), value).stream().map(row -> response(row, false)).toList();
        }

        /** APPROVED или REJECTED; повторная модерация уже проверенного отзыва запрещена. */
        public ReviewResponse moderate(long id, long adminId, boolean approve) {
            ReviewRow review = require(id);
            if (!"PENDING".equals(review.status())) {
                throw new Web.ApiException(409, "REVIEW_ALREADY_MODERATED", "Отзыв уже проверен");
            }
            int updated = db.update("UPDATE reviews SET status = ?, moderated_by = ?, moderated_at = ? WHERE id = ? AND status = 'PENDING'",
                    approve ? "APPROVED" : "REJECTED", adminId, now(), id);
            if (updated == 0) {
                throw new Web.ApiException(409, "REVIEW_ALREADY_MODERATED", "Отзыв уже проверен");
            }
            return response(id);
        }

        /** Загружает отзыв по id и строит полный DTO. */
        private ReviewResponse response(long id) {
            ReviewRow row = require(id);
            return response(row, "REJECTED".equals(row.status()));
        }

        /** Строит DTO отзыва; canEdit=true только для REJECTED. */
        private ReviewResponse response(ReviewRow row, boolean canEdit) {
            return new ReviewResponse(row.id(), row.appointmentId(), row.clientId(), row.clientName(),
                    row.doctorId(), row.doctorName(), row.specialtyName(), row.startsAt(), row.rating(),
                    row.comment(), row.status(), reviewTitle(row.status()), row.createdAt(), row.moderatedAt(), canEdit);
        }

        /** Загружает отзыв или бросает 404. */
        private ReviewRow require(long id) {
            ReviewRow row = db.queryOne(BASE_REVIEW + " WHERE r.id = ?", rs -> mapReview(rs), id);
            if (row == null) {
                throw new Web.ApiException(404, "REVIEW_NOT_FOUND", "Отзыв не найден");
            }
            return row;
        }

        /** Загружает приём для проверки права на отзыв. */
        private AppointmentRow appointment(long id) {
            AppointmentRow row = db.queryOne("""
                            SELECT a.id, a.client_id, cu.full_name AS client_name, a.doctor_id, du.full_name AS doctor_name,
                                   sp.name AS specialty_name, a.slot_id, s.starts_at, s.ends_at, a.status,
                                   a.cancel_reason, a.created_at
                            FROM appointments a
                            JOIN users cu ON cu.id = a.client_id
                            JOIN users du ON du.id = a.doctor_id
                            JOIN doctor_profiles dp ON dp.user_id = a.doctor_id
                            JOIN specialties sp ON sp.id = dp.specialty_id
                            JOIN slots s ON s.id = a.slot_id
                            WHERE a.id = ?
                            """, rs -> new AppointmentRow(rs.getLong("id"), rs.getLong("client_id"),
                            rs.getString("client_name"), rs.getLong("doctor_id"), rs.getString("doctor_name"),
                            rs.getString("specialty_name"), rs.getLong("slot_id"), rs.getString("starts_at"),
                            rs.getString("ends_at"), rs.getString("status"), rs.getString("cancel_reason"),
                            rs.getString("created_at")), id);
            if (row == null) {
                throw new Web.ApiException(404, "APPOINTMENT_NOT_FOUND", "Запись не найдена");
            }
            return row;
        }

        /** Проверяет оценку 1–5 и заполняет fieldErrors. */
        private void validateRating(CreateReviewRequest request) {
            if (request == null || request.rating() < 1 || request.rating() > 5) {
                throw new Web.ApiException(400, "VALIDATION_ERROR", "Оценка должна быть от 1 до 5",
                        Map.of("rating", "Оценка должна быть от 1 до 5"));
            }
        }

        /*
         * Базовый SELECT отзыва: JOIN-ит клиента, врача, специальность,
         * запись и слот. Один запрос даёт все поля для ReviewResponse.
         */
        private static final String BASE_REVIEW = """
                SELECT r.id, r.appointment_id, r.client_id, cu.full_name AS client_name,
                       r.doctor_id, du.full_name AS doctor_name, sp.name AS specialty_name,
                       s.starts_at, r.rating, r.comment, r.status, r.created_at, r.moderated_at
                FROM reviews r
                JOIN users cu ON cu.id = r.client_id
                JOIN users du ON du.id = r.doctor_id
                JOIN doctor_profiles dp ON dp.user_id = r.doctor_id
                JOIN specialties sp ON sp.id = dp.specialty_id
                JOIN appointments a ON a.id = r.appointment_id
                JOIN slots s ON s.id = a.slot_id
                """;
    }

    /** Агрегаты для панелей: COUNT и AVG по таблицам, без отдельного хранилища. */
    public static final class StatisticsService {
        private final Db db;

        public StatisticsService(Db db) {
            this.db = db;
        }

        /** Общая статистика клиники для администратора. */
        public AdminStatisticsResponse admin() {
            return new AdminStatisticsResponse(
                    db.count("SELECT COUNT(*) FROM users"),
                    db.count("SELECT COUNT(*) FROM users WHERE role = 'CLIENT'"),
                    db.count("SELECT COUNT(*) FROM users WHERE role = 'DOCTOR'"),
                    db.count("SELECT COUNT(*) FROM appointments"),
                    db.count("SELECT COUNT(*) FROM appointments WHERE status = 'BOOKED'"),
                    db.count("SELECT COUNT(*) FROM appointments WHERE status = 'CANCELLED'"),
                    db.count("SELECT COUNT(*) FROM appointments WHERE status = 'COMPLETED'"),
                    db.count("SELECT COUNT(*) FROM reviews WHERE status = 'PENDING'"),
                    db.count("SELECT COUNT(*) FROM reviews WHERE status = 'APPROVED'"),
                    db.average("SELECT COALESCE(AVG(rating), 0) FROM reviews WHERE status = 'APPROVED'")
            );
        }

        /** Статистика только по одному врачу. */
        public DoctorStatisticsResponse doctor(long doctorId) {
            return new DoctorStatisticsResponse(
                    db.count("SELECT COUNT(*) FROM appointments WHERE doctor_id = ?", doctorId),
                    db.count("SELECT COUNT(*) FROM appointments WHERE doctor_id = ? AND status = 'BOOKED'", doctorId),
                    db.count("SELECT COUNT(*) FROM appointments WHERE doctor_id = ? AND status = 'CANCELLED'", doctorId),
                    db.count("SELECT COUNT(*) FROM appointments WHERE doctor_id = ? AND status = 'COMPLETED'", doctorId),
                    db.count("SELECT COUNT(*) FROM reviews WHERE doctor_id = ? AND status = 'APPROVED'", doctorId),
                    db.average("SELECT COALESCE(AVG(rating), 0) FROM reviews WHERE doctor_id = ? AND status = 'APPROVED'", doctorId)
            );
        }
    }

    /** Период расписания: from включительно, toExclusive не включается. */
    private record Period(String from, String toExclusive) {
    }

    /** ResultSet -> UserRow; Role.parse превращает строку БД в enum. */
    private static UserRow mapUser(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new UserRow(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"),
                rs.getString("full_name"), rs.getString("phone"), Role.parse(rs.getString("role")),
                rs.getInt("is_active") == 1);
    }

    /** ResultSet -> публичная карточка врача с рейтингом и числом отзывов. */
    private static DoctorCardResponse mapDoctorCard(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new DoctorCardResponse(rs.getLong("id"), rs.getString("full_name"),
                rs.getLong("specialty_id"), rs.getString("specialty_name"),
                rs.getInt("experience_years"), rs.getString("bio"), rs.getString("photo_url"),
                rs.getDouble("rating"), rs.getInt("review_count"));
    }

    /** ResultSet -> AppointmentRow; используется всеми списками записей. */
    private static AppointmentRow mapAppointment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AppointmentRow(rs.getLong("id"), rs.getLong("client_id"), rs.getString("client_name"),
                rs.getLong("doctor_id"), rs.getString("doctor_name"), rs.getString("specialty_name"),
                rs.getLong("slot_id"), rs.getString("starts_at"), rs.getString("ends_at"),
                rs.getString("status"), rs.getString("cancel_reason"), rs.getString("created_at"));
    }

    /** ResultSet -> ReviewRow; используется очередью и публичными отзывами. */
    private static ReviewRow mapReview(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ReviewRow(rs.getLong("id"), rs.getLong("appointment_id"), rs.getLong("client_id"),
                rs.getString("client_name"), rs.getLong("doctor_id"), rs.getString("doctor_name"),
                rs.getString("specialty_name"), rs.getString("starts_at"), rs.getInt("rating"),
                rs.getString("comment"), rs.getString("status"), rs.getString("created_at"), rs.getString("moderated_at"));
    }

    /** Технический статус записи -> русская подпись для UI. */
    private static String statusTitle(String status) {
        return switch (status) {
            case "BOOKED" -> "Запланирован";
            case "CANCELLED" -> "Отменён";
            case "COMPLETED" -> "Завершён";
            default -> status;
        };
    }

    /** Технический статус отзыва -> русская подпись для UI. */
    private static String reviewTitle(String status) {
        return switch (status) {
            case "PENDING" -> "На модерации";
            case "APPROVED" -> "Опубликован";
            case "REJECTED" -> "Отклонён";
            default -> status;
        };
    }

    /** Проверяет обязательное строковое поле и складывает ошибку в Map. */
    private static String required(String value, String field, String message, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            errors.put(field, message);
            return "";
        }
        return value;
    }

    /** Нормализует email и проверяет простым регулярным выражением. */
    private static String validateEmail(String value, Map<String, String> errors) {
        String email = required(value, "email", "Укажите email", errors).trim().toLowerCase(Locale.ROOT);
        if (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            errors.put("email", "Некорректный email");
        }
        return email;
    }

    /** Если есть ошибки, бросает 400 с картой fieldErrors. */
    private static void failValidation(Map<String, String> errors) {
        if (!errors.isEmpty()) {
            throw new Web.ApiException(400, "VALIDATION_ERROR", "Проверьте заполнение полей", errors);
        }
    }

    /** Обрезает строку; пустая превращается в null для SQL. */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Текущее время в формате, который хранится в TEXT-колонках БД. */
    private static String now() {
        return LocalDateTime.now().withSecond(0).withNano(0).format(FORMATTER);
    }

    /** Текущее LocalDateTime без секунд — для сравнения слотов. */
    private static LocalDateTime nowDateTime() {
        return LocalDateTime.now().withSecond(0).withNano(0);
    }

    /** Разбирает дату; при ошибке пишет fieldError date. */
    private static LocalDate parseDate(String value, Map<String, String> errors) {
        try {
            return LocalDate.parse(value, DATE);
        } catch (Exception exception) {
            errors.put("date", "Дата должна быть в формате YYYY-MM-DD");
            return LocalDate.now();
        }
    }

    /** Разбирает время; при ошибке пишет fieldError указанного поля. */
    private static LocalTime parseTime(String value, String field, Map<String, String> errors) {
        try {
            return LocalTime.parse(value);
        } catch (Exception exception) {
            errors.put(field, "Время должно быть в формате HH:MM");
            return LocalTime.MIDNIGHT;
        }
    }

    /** Единая ошибка 400 для неверного интервала слотов. */
    private static Web.ApiException invalidSlot(String message) {
        return new Web.ApiException(400, "INVALID_SLOT_INTERVAL", message);
    }
}
