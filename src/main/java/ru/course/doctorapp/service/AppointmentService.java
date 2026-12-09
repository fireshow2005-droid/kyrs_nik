/*
 * БИЗНЕС-ПРОЦЕСС: AppointmentService.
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

public final class AppointmentService {
        private final Db db;

        public AppointmentService(Db db) {
            this.db = db;
        }

        // Запись: проверка слота, врача, пересечений; INSERT записи и события.
        public AppointmentResponse create(long clientId, long slotId) {
            return db.transaction(() -> {
                SlotRow slot = slot(slotId);
                if (slot.booked()) {
                    throw new ApiException(409, "SLOT_IS_BOOKED", "Слот уже занят");
                }
                if (!LocalDateTime.parse(slot.startsAt(), FORMATTER).isAfter(nowDateTime())) {
                    throw new ApiException(409, "SLOT_NOT_AVAILABLE", "Нельзя записаться на прошедший слот");
                }
                if (db.count("SELECT COUNT(*) FROM users WHERE id = ? AND role = 'DOCTOR' AND is_active = 1", slot.doctorId()) == 0) {
                    throw new ApiException(404, "DOCTOR_NOT_FOUND", "Врач не найден");
                }
                if (overlap(clientId, slot.startsAt(), slot.endsAt(), -1)) {
                    throw new ApiException(409, "TIME_CONFLICT", "У вас уже есть приём на это время");
                }
                long id;
                try {
                    id = db.insert("INSERT INTO appointments (client_id, doctor_id, slot_id, status) VALUES (?, ?, ?, 'BOOKED')",
                            clientId, slot.doctorId(), slotId);
                } catch (RuntimeException exception) {
                    throw new ApiException(409, "SLOT_IS_BOOKED", "Слот уже занят");
                }
                event(id, "CREATED", clientId, null, slotId, null);
                return response(id, Role.CLIENT, clientId);
            });
        }

        public List<AppointmentResponse> listClient(long clientId) {
            return db.query(BASE_APPOINTMENT + " WHERE a.client_id = ? ORDER BY s.starts_at",
                    rs -> mapAppointment(rs), clientId).stream().map(row -> response(row, Role.CLIENT, clientId)).toList();
        }

        public List<AppointmentResponse> listDoctor(long doctorId) {
            return db.query(BASE_APPOINTMENT + " WHERE a.doctor_id = ? ORDER BY s.starts_at",
                    rs -> mapAppointment(rs), doctorId).stream().map(row -> response(row, Role.DOCTOR, doctorId)).toList();
        }

        public List<AppointmentResponse> listAdmin() {
            return db.query(BASE_APPOINTMENT + " ORDER BY s.starts_at",
                    rs -> mapAppointment(rs)).stream().map(row -> response(row, Role.ADMIN, 0)).toList();
        }

        // Отмена: проверка владельца и правила 2 часов; UPDATE и событие.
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
                    throw new ApiException(409, "CANCELLATION_TOO_LATE", "Отменить можно не позднее чем за 2 часа");
                }
                if (role != Role.CLIENT && normalized == null) {
                    throw new ApiException(400, "CANCEL_REASON_REQUIRED", "Укажите причину отмены");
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

        // Перенос: тот же врач, свободный будущий слот, без пересечения.
        public AppointmentResponse reschedule(long id, long actorId, Role role, long newSlotId) {
            return db.transaction(() -> {
                if (role == Role.DOCTOR) {
                    throw new ApiException(403, "FORBIDDEN", "Врач не может переносить запись");
                }
                AppointmentRow row = require(id);
                access(row, actorId, role);
                if (!"BOOKED".equals(row.status())) {
                    throw notActive();
                }
                if (role == Role.CLIENT && LocalDateTime.parse(row.startsAt(), FORMATTER)
                        .isBefore(nowDateTime().plusHours(2))) {
                    throw new ApiException(409, "RESCHEDULE_TOO_LATE", "Перенести можно не позднее чем за 2 часа");
                }
                SlotRow newSlot = slot(newSlotId);
                if (newSlot.booked()) {
                    throw new ApiException(409, "SLOT_IS_BOOKED", "Новый слот уже занят");
                }
                if (!LocalDateTime.parse(newSlot.startsAt(), FORMATTER).isAfter(nowDateTime())) {
                    throw new ApiException(409, "SLOT_NOT_AVAILABLE", "Нельзя перенести на прошедший слот");
                }
                if (newSlot.doctorId() != row.doctorId()) {
                    throw new ApiException(400, "RESCHEDULE_TO_ANOTHER_DOCTOR", "Перенести можно только к тому же врачу");
                }
                if (overlap(row.clientId(), newSlot.startsAt(), newSlot.endsAt(), id)) {
                    throw new ApiException(409, "TIME_CONFLICT", "У вас уже есть приём на это время");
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

        // Завершение: только врач-владелец и только после ends_at.
        public AppointmentResponse complete(long id, long doctorId) {
            return db.transaction(() -> {
                AppointmentRow row = require(id);
                if (row.doctorId() != doctorId) {
                    throw new ApiException(403, "FORBIDDEN", "Это не ваш приём");
                }
                if (!"BOOKED".equals(row.status())) {
                    throw notActive();
                }
                if (nowDateTime().isBefore(LocalDateTime.parse(row.endsAt(), FORMATTER))) {
                    throw new ApiException(409, "APPOINTMENT_NOT_FINISHED", "Завершить можно только после окончания приёма");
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

        private AppointmentResponse response(long id, Role role, long actorId) {
            return response(require(id), role, actorId);
        }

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

        private AppointmentRow require(long id) {
            AppointmentRow row = db.queryOne(BASE_APPOINTMENT + " WHERE a.id = ?", rs -> mapAppointment(rs), id);
            if (row == null) {
                throw new ApiException(404, "APPOINTMENT_NOT_FOUND", "Запись не найдена");
            }
            return row;
        }

        private SlotRow slot(long id) {
            SlotRow slot = db.queryOne("""
                            SELECT id, doctor_id, starts_at, ends_at,
                                   EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = slots.id AND a.status = 'BOOKED') AS booked
                            FROM slots WHERE id = ?
                            """, rs -> new SlotRow(rs.getLong("id"), rs.getLong("doctor_id"),
                            rs.getString("starts_at"), rs.getString("ends_at"), rs.getInt("booked") == 1), id);
            if (slot == null) {
                throw new ApiException(404, "SLOT_NOT_FOUND", "Слот не найден");
            }
            return slot;
        }

        private boolean overlap(long clientId, String startsAt, String endsAt, long excludedId) {
            return db.count("""
                            SELECT COUNT(*) FROM appointments a JOIN slots s ON s.id = a.slot_id
                            WHERE a.client_id = ? AND a.status = 'BOOKED'
                              AND s.starts_at < ? AND s.ends_at > ? AND a.id <> ?
                            """, clientId, endsAt, startsAt, excludedId) > 0;
        }

        private void access(AppointmentRow row, long actorId, Role role) {
            if (role == Role.CLIENT && row.clientId() != actorId) {
                throw new ApiException(403, "FORBIDDEN", "Это не ваша запись");
            }
            if (role == Role.DOCTOR && row.doctorId() != actorId) {
                throw new ApiException(403, "FORBIDDEN", "Это не ваш приём");
            }
        }

        private void event(long appointmentId, String type, Long actorId, Long oldSlotId, Long newSlotId, String comment) {
            db.update("INSERT INTO appointment_events (appointment_id, event_type, actor_id, old_slot_id, new_slot_id, comment) VALUES (?, ?, ?, ?, ?, ?)",
                    appointmentId, type, actorId, oldSlotId, newSlotId, comment);
        }

        private ApiException notActive() {
            return new ApiException(409, "APPOINTMENT_NOT_ACTIVE", "Действие доступно только для активной записи");
        }

        // [SQL] запись с JOIN клиента, врача и слота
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
