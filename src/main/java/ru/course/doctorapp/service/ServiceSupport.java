/*
 * ОБЩИЕ ОПЕРАЦИИ СЕРВИСОВ: SQL-мапперы, валидация, даты, статусы.
 */

package ru.course.doctorapp.service;

import ru.course.doctorapp.Role;
import ru.course.doctorapp.dto.*;
import ru.course.doctorapp.web.ApiException;

import java.time.*;
import java.time.format.*;
import java.util.*;

public final class ServiceSupport {
    static final DateTimeFormatter FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    static final DateTimeFormatter DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    static final int DEFAULT_DAYS = 14;
    static final int MAX_RANGE_DAYS = 90;
    static final int MAX_SLOTS = 100;

    private ServiceSupport() {
    }

static UserRow mapUser(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new UserRow(rs.getLong("id"), rs.getString("email"), rs.getString("password_hash"),
                rs.getString("full_name"), rs.getString("phone"), Role.parse(rs.getString("role")),
                rs.getInt("is_active") == 1);
    }

    // ResultSet -> карточка врача.
    static DoctorCardResponse mapDoctorCard(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new DoctorCardResponse(rs.getLong("id"), rs.getString("full_name"),
                rs.getLong("specialty_id"), rs.getString("specialty_name"),
                rs.getInt("experience_years"), rs.getString("bio"), rs.getString("photo_url"),
                rs.getDouble("rating"), rs.getInt("review_count"));
    }

    // ResultSet -> запись.
    static AppointmentRow mapAppointment(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new AppointmentRow(rs.getLong("id"), rs.getLong("client_id"), rs.getString("client_name"),
                rs.getLong("doctor_id"), rs.getString("doctor_name"), rs.getString("specialty_name"),
                rs.getLong("slot_id"), rs.getString("starts_at"), rs.getString("ends_at"),
                rs.getString("status"), rs.getString("cancel_reason"), rs.getString("created_at"));
    }

    // ResultSet -> отзыв.
    static ReviewRow mapReview(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new ReviewRow(rs.getLong("id"), rs.getLong("appointment_id"), rs.getLong("client_id"),
                rs.getString("client_name"), rs.getLong("doctor_id"), rs.getString("doctor_name"),
                rs.getString("specialty_name"), rs.getString("starts_at"), rs.getInt("rating"),
                rs.getString("comment"), rs.getString("status"), rs.getString("created_at"), rs.getString("moderated_at"));
    }

    // Статус записи на русском.
    static String statusTitle(String status) {
        return switch (status) {
            case "BOOKED" -> "Запланирован";
            case "CANCELLED" -> "Отменён";
            case "COMPLETED" -> "Завершён";
            default -> status;
        };
    }

    // Статус отзыва на русском.
    static String reviewTitle(String status) {
        return switch (status) {
            case "PENDING" -> "На модерации";
            case "APPROVED" -> "Опубликован";
            case "REJECTED" -> "Отклонён";
            default -> status;
        };
    }

    // Проверяет обязательное поле.
    static String required(String value, String field, String message, Map<String, String> errors) {
        if (value == null || value.isBlank()) {
            errors.put(field, message);
            return "";
        }
        return value;
    }

    // Нормализует и проверяет email.
    static String validateEmail(String value, Map<String, String> errors) {
        String email = required(value, "email", "Укажите email", errors).trim().toLowerCase(Locale.ROOT);
        if (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            errors.put("email", "Некорректный email");
        }
        return email;
    }

    // Бросает 400 с fieldErrors.
    static void failValidation(Map<String, String> errors) {
        if (!errors.isEmpty()) {
            throw new ApiException(400, "VALIDATION_ERROR", "Проверьте заполнение полей", errors);
        }
    }

    // Пустую строку превращает в null.
    static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    // Текущее время в формате БД.
    static String now() {
        return LocalDateTime.now().withSecond(0).withNano(0).format(FORMATTER);
    }

    // Текущее время без секунд.
    static LocalDateTime nowDateTime() {
        return LocalDateTime.now().withSecond(0).withNano(0);
    }

    // Парсит дату YYYY-MM-DD.
    static LocalDate parseDate(String value, Map<String, String> errors) {
        try {
            return LocalDate.parse(value, DATE);
        } catch (Exception exception) {
            errors.put("date", "Дата должна быть в формате YYYY-MM-DD");
            return LocalDate.now();
        }
    }

    // Парсит время HH:MM.
    static LocalTime parseTime(String value, String field, Map<String, String> errors) {
        try {
            return LocalTime.parse(value);
        } catch (Exception exception) {
            errors.put(field, "Время должно быть в формате HH:MM");
            return LocalTime.MIDNIGHT;
        }
    }

    // Ошибка 400 для неверного интервала.
    static ApiException invalidSlot(String message) {
        return new ApiException(400, "INVALID_SLOT_INTERVAL", message);
    }
}
