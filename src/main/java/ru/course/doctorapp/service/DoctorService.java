/*
 * БИЗНЕС-ПРОЦЕСС: DoctorService.
 */

package ru.course.doctorapp.service;

import ru.course.doctorapp.Role;
import ru.course.doctorapp.db.Db;
import ru.course.doctorapp.dto.*;
import ru.course.doctorapp.web.ApiException;

import java.time.*;
import java.time.format.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.mindrot.jbcrypt.BCrypt;

import static ru.course.doctorapp.service.ServiceSupport.*;

public final class DoctorService {
        private final Db db;

        public DoctorService(Db db) {
            this.db = db;
        }

        public List<SpecialtyResponse> specialties() {
            return db.query("SELECT id, name, description FROM specialties ORDER BY name",
                    rs -> new SpecialtyResponse(rs.getLong("id"), rs.getString("name"), rs.getString("description")));
        }

        public SpecialtyResponse createSpecialty(CreateSpecialtyRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String name = required(request == null ? null : request.name(), "name", "Укажите название", errors).trim();
            failValidation(errors);
            if (db.count("SELECT COUNT(*) FROM specialties WHERE name = ?", name) > 0) {
                throw new ApiException(409, "SPECIALTY_ALREADY_EXISTS", "Такая специальность уже существует");
            }
            long id = db.insert("INSERT INTO specialties (name, description) VALUES (?, ?)",
                    name, trimToNull(request.description()));
            return new SpecialtyResponse(id, name, trimToNull(request.description()));
        }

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

        public DoctorCardResponse publicDoctor(long id) {
            return requireDoctor(id, true);
        }

        public List<DoctorDocumentResponse> documents(long doctorId) {
            requireDoctor(doctorId, true);
            return db.query(
                    "SELECT id, title, doc_type, url, preview_url FROM doctor_documents WHERE doctor_id = ? ORDER BY sort_order, id",
                    rs -> new DoctorDocumentResponse(rs.getLong("id"), rs.getString("title"),
                            rs.getString("doc_type"), rs.getString("url"), rs.getString("preview_url")),
                    doctorId
            );
        }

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
                throw new ApiException(409, "EMAIL_ALREADY_EXISTS", "Пользователь с таким email уже существует");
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
                    throw new ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
                }
                db.update("UPDATE doctor_profiles SET specialty_id = ?, experience_years = ?, bio = ?, photo_url = ? WHERE user_id = ?",
                        request.specialtyId(), request.experienceYears(), trimToNull(request.bio()),
                        trimToNull(request.photoUrl()), id);
                return null;
            });
            return adminDoctor(id);
        }

        public DoctorCardResponse requireDoctor(long id, boolean activeOnly) {
            DoctorCardResponse doctor = db.queryOne(
                    BASE_DOCTOR_SELECT + " WHERE u.id = ?" + (activeOnly ? " AND u.is_active = 1" : "")
                            + " GROUP BY u.id",
                    rs -> mapDoctorCard(rs), id
            );
            if (doctor == null) {
                throw new ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
            }
            return doctor;
        }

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
                throw new ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
            }
            return doctor;
        }

        private void requireSpecialty(long id) {
            if (db.count("SELECT COUNT(*) FROM specialties WHERE id = ?", id) == 0) {
                throw new ApiException(400, "SPECIALTY_NOT_FOUND", "Специальность не найдена");
            }
        }

        // [SQL] карточка врача с рейтингом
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
