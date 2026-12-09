/*
 * БИЗНЕС-ПРОЦЕСС: ScheduleService.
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

public final class ScheduleService {
        private final Db db;
        private final DoctorService doctors;

        public ScheduleService(Db db, DoctorService doctors) {
            this.db = db;
            this.doctors = doctors;
        }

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

        public void delete(long doctorId, long slotId) {
            SlotRow slot = db.queryOne("""
                            SELECT id, doctor_id, starts_at, ends_at,
                                   EXISTS (SELECT 1 FROM appointments a WHERE a.slot_id = slots.id AND a.status = 'BOOKED') AS booked
                            FROM slots WHERE id = ?
                            """, rs -> new SlotRow(rs.getLong("id"), rs.getLong("doctor_id"),
                            rs.getString("starts_at"), rs.getString("ends_at"), rs.getInt("booked") == 1), slotId);
            if (slot == null) {
                throw new ApiException(404, "SLOT_NOT_FOUND", "Слот не найден");
            }
            if (slot.doctorId() != doctorId) {
                throw new ApiException(403, "FORBIDDEN", "Нельзя удалить чужой слот");
            }
            if (slot.booked()) {
                throw new ApiException(409, "SLOT_IS_BOOKED", "Нельзя удалить слот с активной записью");
            }
            db.update("DELETE FROM slots WHERE id = ?", slotId);
        }

        private SlotResponse slot(java.sql.ResultSet rs, boolean available) throws java.sql.SQLException {
            return new SlotResponse(rs.getLong("id"), rs.getLong("doctor_id"),
                    rs.getString("starts_at"), rs.getString("ends_at"), available);
        }

        private Period period(String from, String to) {
            try {
                LocalDate fromDate = from == null || from.isBlank() ? LocalDate.now() : LocalDate.parse(from);
                LocalDate toDate = to == null || to.isBlank() ? fromDate.plusDays(DEFAULT_DAYS - 1) : LocalDate.parse(to);
                if (toDate.isBefore(fromDate) || ChronoUnit.DAYS.between(fromDate, toDate) > MAX_RANGE_DAYS) {
                    throw new ApiException(400, "INVALID_DATE_RANGE", "Некорректный период");
                }
                return new Period(fromDate.atStartOfDay().format(FORMATTER),
                        toDate.plusDays(1).atStartOfDay().format(FORMATTER));
            } catch (DateTimeParseException exception) {
                throw new ApiException(400, "INVALID_DATE_RANGE", "Дата должна быть в формате YYYY-MM-DD");
            }
        }
    }
