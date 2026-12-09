/*
 * БИЗНЕС-ПРОЦЕСС: ReviewService.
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

public final class ReviewService {
        private final Db db;

        public ReviewService(Db db) {
            this.db = db;
        }

        // Отзыв: только после COMPLETED, один раз, начальный статус PENDING.
        public ReviewResponse create(long clientId, long appointmentId, CreateReviewRequest request) {
            AppointmentRow appointment = appointment(appointmentId);
            if (appointment.clientId() != clientId) {
                throw new ApiException(403, "FORBIDDEN", "Это не ваша запись");
            }
            if (!"COMPLETED".equals(appointment.status())) {
                throw new ApiException(409, "APPOINTMENT_NOT_COMPLETED", "Отзыв можно оставить только после завершения");
            }
            if (db.count("SELECT COUNT(*) FROM reviews WHERE appointment_id = ?", appointmentId) > 0) {
                throw new ApiException(409, "REVIEW_ALREADY_EXISTS", "Отзыв уже существует");
            }
            validateRating(request);
            long id = db.insert("""
                            INSERT INTO reviews (appointment_id, client_id, doctor_id, rating, comment, status)
                            VALUES (?, ?, ?, ?, ?, 'PENDING')
                            """, appointmentId, clientId, appointment.doctorId(), request.rating(), trimToNull(request.comment()));
            return response(id);
        }

        public ReviewResponse update(long clientId, long reviewId, CreateReviewRequest request) {
            validateRating(request);
            ReviewRow review = require(reviewId);
            if (review.clientId() != clientId) {
                throw new ApiException(403, "FORBIDDEN", "Это не ваш отзыв");
            }
            if (!"REJECTED".equals(review.status())) {
                throw new ApiException(409, "REVIEW_NOT_EDITABLE", "Изменить можно только отклонённый отзыв");
            }
            int updated = db.update("""
                            UPDATE reviews SET rating = ?, comment = ?, status = 'PENDING', moderated_by = NULL, moderated_at = NULL
                            WHERE id = ? AND status = 'REJECTED'
                            """, request.rating(), trimToNull(request.comment()), reviewId);
            if (updated == 0) {
                throw new ApiException(409, "REVIEW_NOT_EDITABLE", "Отзыв уже нельзя изменить");
            }
            return response(reviewId);
        }

        public List<ReviewResponse> clientReviews(long clientId) {
            return db.query(BASE_REVIEW + " WHERE r.client_id = ? ORDER BY r.created_at DESC",
                    rs -> mapReview(rs), clientId).stream().map(row -> response(row, "REJECTED".equals(row.status()))).toList();
        }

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

        public List<ReviewResponse> doctorReviews(long doctorId) {
            return db.query(BASE_REVIEW + " WHERE r.doctor_id = ? AND r.status = 'APPROVED' ORDER BY r.created_at DESC",
                    rs -> mapReview(rs), doctorId).stream().map(row -> response(row, false)).toList();
        }

        public List<ReviewResponse> queue(String status) {
            String value = status == null || status.isBlank() ? "PENDING" : status.toUpperCase(Locale.ROOT);
            return db.query(BASE_REVIEW + " WHERE r.status = ? ORDER BY r.created_at",
                    rs -> mapReview(rs), value).stream().map(row -> response(row, false)).toList();
        }

        // Модерация: PENDING -> APPROVED или REJECTED.
        public ReviewResponse moderate(long id, long adminId, boolean approve) {
            ReviewRow review = require(id);
            if (!"PENDING".equals(review.status())) {
                throw new ApiException(409, "REVIEW_ALREADY_MODERATED", "Отзыв уже проверен");
            }
            int updated = db.update("UPDATE reviews SET status = ?, moderated_by = ?, moderated_at = ? WHERE id = ? AND status = 'PENDING'",
                    approve ? "APPROVED" : "REJECTED", adminId, now(), id);
            if (updated == 0) {
                throw new ApiException(409, "REVIEW_ALREADY_MODERATED", "Отзыв уже проверен");
            }
            return response(id);
        }

        private ReviewResponse response(long id) {
            ReviewRow row = require(id);
            return response(row, "REJECTED".equals(row.status()));
        }

        private ReviewResponse response(ReviewRow row, boolean canEdit) {
            return new ReviewResponse(row.id(), row.appointmentId(), row.clientId(), row.clientName(),
                    row.doctorId(), row.doctorName(), row.specialtyName(), row.startsAt(), row.rating(),
                    row.comment(), row.status(), reviewTitle(row.status()), row.createdAt(), row.moderatedAt(), canEdit);
        }

        private ReviewRow require(long id) {
            ReviewRow row = db.queryOne(BASE_REVIEW + " WHERE r.id = ?", rs -> mapReview(rs), id);
            if (row == null) {
                throw new ApiException(404, "REVIEW_NOT_FOUND", "Отзыв не найден");
            }
            return row;
        }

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
                throw new ApiException(404, "APPOINTMENT_NOT_FOUND", "Запись не найдена");
            }
            return row;
        }

        private void validateRating(CreateReviewRequest request) {
            if (request == null || request.rating() < 1 || request.rating() > 5) {
                throw new ApiException(400, "VALIDATION_ERROR", "Оценка должна быть от 1 до 5",
                        Map.of("rating", "Оценка должна быть от 1 до 5"));
            }
        }

        // [SQL] отзыв с JOIN клиента, врача и слота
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
