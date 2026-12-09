/*
 * БИЗНЕС-ПРОЦЕСС: StatisticsService.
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

public final class StatisticsService {
        private final Db db;

        public StatisticsService(Db db) {
            this.db = db;
        }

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
