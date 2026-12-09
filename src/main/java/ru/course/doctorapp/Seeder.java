package ru.course.doctorapp;

/*
 * FILE: Seeder.java
 * ROLE: идемпотентное наполнение БД демонстрационными данными.
 * TECHNOLOGIES: jBCrypt, java.time, JDBC через Db, INSERT OR IGNORE/UPSERT.
 * RULE: повторный запуск не должен создавать дубликаты.
 */

import org.mindrot.jbcrypt.BCrypt;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Идемпотентные демо-данные. Повторный запуск не создаёт дубликатов.
 *
 * <p>Seeder нужен, чтобы после клонирования репозитория проект сразу
 * открывался с врачами, слотами и документами. Пароли демо-пользователей
 * хешируются BCrypt при первом создании.</p>
 */
public final class Seeder {

    /** Формат даты-времени, совпадающий с форматом slots/appointments. */
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    /** Соединение для вставок; Seeder не создаёт своё подключение. */
    private final Db db;

    public Seeder(Db db) {
        this.db = db;
    }

    /**
     * Создаёт специальности, пользователей, слоты и документы.
     * Порядок важен: врач ссылается на специальность, слоты — на врача.
     */
    public void seed() {
        long therapist = specialty("Терапевт", "Первичная диагностика и лечение общих заболеваний");
        long cardiologist = specialty("Кардиолог", "Диагностика и лечение сердечно-сосудистых заболеваний");
        specialty("Невролог", "Диагностика и лечение заболеваний нервной системы");
        specialty("Педиатр", "Медицинская помощь детям и подросткам");
        specialty("Дерматолог", "Диагностика и лечение кожных заболеваний");

        seedUser("admin@clinic.ru", "admin123", "Администратор Клиники",
                "+7 (900) 000-00-01", Role.ADMIN, null, 0, null, null);
        long ivanova = seedUser("doctor@clinic.ru", "doctor123", "Иванова Анна Сергеевна",
                "+7 (900) 000-00-02", Role.DOCTOR, therapist, 12,
                "Терапевт с опытом ведения пациентов и профилактических осмотров.",
                "/images/doctors/doctor-1.jpg");
        long petrov = seedUser("doctor2@clinic.ru", "doctor123", "Петров Михаил Андреевич",
                "+7 (900) 000-00-03", Role.DOCTOR, cardiologist, 9,
                "Кардиолог, специализируется на диагностике и профилактике.",
                "/images/doctors/doctor-2.jpg");
        long smirnova = seedUser("smirnova@clinic.ru", "doctor123", "Смирнова Ольга Павловна",
                "+7 (900) 000-00-05", Role.DOCTOR, therapist, 8,
                "Терапевт, профилактические приёмы и диагностика.",
                "/images/doctors/doctor-3.jpg");
        seedUser("client@clinic.ru", "client123", "Сидоров Павел Викторович",
                "+7 (900) 000-00-04", Role.CLIENT, null, 0, null, null);

        seedSlots(ivanova, LocalTime.of(9, 0));
        seedSlots(petrov, LocalTime.of(10, 0));
        seedSlots(smirnova, LocalTime.of(11, 0));
        seedDocuments(ivanova, "ivanova");
        seedDocuments(petrov, "petrov");
        seedDocuments(smirnova, "smirnova");
    }

    /** INSERT OR IGNORE + SELECT: специальность создаётся один раз. */
    private long specialty(String name, String description) {
        db.update("INSERT OR IGNORE INTO specialties (name, description) VALUES (?, ?)", name, description);
        Long id = db.queryOne("SELECT id FROM specialties WHERE name = ?", rs -> rs.getLong(1), name);
        if (id == null) {
            throw new IllegalStateException("Специальность не создана: " + name);
        }
        return id;
    }

    /**
     * Создаёт пользователя, если такого email ещё нет.
     * Для врача дополнительно создаёт doctor_profiles.
     */
    private long seedUser(String email, String password, String fullName, String phone,
                          Role role, Long specialtyId, int experience, String bio, String photoUrl) {
        // Проверяем по email без учёта регистра: повторный запуск не создаст второго пользователя.
        Long id = db.queryOne("SELECT id FROM users WHERE email = ? COLLATE NOCASE", rs -> rs.getLong(1), email);
        if (id == null) {
            // Пароль хранится только как BCrypt-хеш; gensalt создаёт случайную соль.
            id = db.insert("INSERT INTO users (email, password_hash, full_name, phone, role) VALUES (?, ?, ?, ?, ?)",
                    email, BCrypt.hashpw(password, BCrypt.gensalt()), fullName, phone, role.name());
        }
        if (role == Role.DOCTOR && specialtyId != null) {
            // Профиль врача создаётся один раз; проверяем по user_id.
            int profiles = (int) db.count("SELECT COUNT(*) FROM doctor_profiles WHERE user_id = ?", id);
            if (profiles == 0) {
                db.update("INSERT INTO doctor_profiles (user_id, specialty_id, experience_years, bio, photo_url) VALUES (?, ?, ?, ?, ?)",
                        id, specialtyId, experience, bio, photoUrl);
            } else if (photoUrl != null) {
                // Если фото не было, аккуратно дополняем старую запись.
                db.update("UPDATE doctor_profiles SET photo_url = ? WHERE user_id = ? AND (photo_url IS NULL OR photo_url = '')",
                        photoUrl, id);
            }
        }
        return id;
    }

    /** Шесть окон на каждый из трёх ближайших дней; существующие не дублируются. */
    private void seedSlots(long doctorId, LocalTime start) {
        // Три ближайших дня, по 6 окон в каждом.
        for (int day = 1; day <= 3; day += 1) {
            LocalDate date = LocalDate.now().plusDays(day);
            for (int index = 0; index < 6; index += 1) {
                // Шаг 30 минут; var здесь — LocalDateTime.
                var slotStart = java.time.LocalDateTime.of(date, start).plusMinutes(index * 30L);
                db.update("INSERT OR IGNORE INTO slots (doctor_id, starts_at, ends_at) VALUES (?, ?, ?)",
                        doctorId, slotStart.format(FORMATTER), slotStart.plusMinutes(30).format(FORMATTER));
            }
        }
    }

    /** Пять документов: 3 изображения для карусели и 2 PDF для списка. */
    private void seedDocuments(long doctorId, String prefix) {
        // Для старых баз добавляем preview_url до вставки документов.
        ensurePreviewColumn();
        upsertDocument(doctorId, "Диплом врача", "IMAGE",
                "/documents/doctors/" + prefix + "-diploma.png", null, 1);
        upsertDocument(doctorId, "Сертификат специалиста", "IMAGE",
                "/documents/doctors/" + prefix + "-specialist.png", null, 2);
        upsertDocument(doctorId, "Сертификат повышения квалификации", "PDF",
                "/documents/doctors/" + prefix + "-certificate.pdf",
                "/documents/doctors/" + prefix + "-certificate-preview.png", 3);
        upsertDocument(doctorId, "Аккредитация специалиста", "PDF",
                "/documents/doctors/" + prefix + "-accreditation.pdf",
                "/documents/doctors/" + prefix + "-accreditation-preview.png", 4);
        upsertDocument(doctorId, "Сертификат по специальности", "IMAGE",
                "/documents/doctors/" + prefix + "-specialty.png", null, 5);
    }

    /** Обновляет документ по паре (doctor_id, title), а не создаёт дубликат. */
    private void upsertDocument(long doctorId, String title, String type, String url,
                                String previewUrl, int sortOrder) {
        // ON CONFLICT обновляет существующий документ, а не падает на UNIQUE.
        db.update("""
                        INSERT INTO doctor_documents (doctor_id, title, doc_type, url, preview_url, sort_order)
                        VALUES (?, ?, ?, ?, ?, ?)
                        ON CONFLICT(doctor_id, title) DO UPDATE SET
                            doc_type = excluded.doc_type,
                            url = excluded.url,
                            preview_url = excluded.preview_url,
                            sort_order = excluded.sort_order
                        """, doctorId, title, type, url, previewUrl, sortOrder);
    }

    /** Небольшая миграция для старых баз, созданных до появления preview_url. */
    private void ensurePreviewColumn() {
        // PRAGMA возвращает описание колонок; проверяем наличие preview_url.
        var columns = db.query("PRAGMA table_info(doctor_documents)", rs -> rs.getString("name"));
        if (!columns.contains("preview_url")) {
            db.update("ALTER TABLE doctor_documents ADD COLUMN preview_url TEXT");
        }
    }
}
