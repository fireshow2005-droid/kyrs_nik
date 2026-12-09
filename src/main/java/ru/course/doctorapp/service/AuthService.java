/*
 * БИЗНЕС-ПРОЦЕСС: AuthService.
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

public final class AuthService {
        private final Db db;

        public AuthService(Db db) {
            this.db = db;
        }

        // Регистрация: проверка полей, уникальность email, BCrypt и INSERT users.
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
                throw new ApiException(409, "EMAIL_ALREADY_EXISTS", "Пользователь с таким email уже зарегистрирован");
            }
            long id = db.insert(
                    "INSERT INTO users (email, password_hash, full_name, phone, role) VALUES (?, ?, ?, ?, 'CLIENT')",
                    email, BCrypt.hashpw(password, BCrypt.gensalt()), fullName.trim(), phone.trim()
            );
            return userById(id);
        }

        // Вход: поиск по email, BCrypt.checkpw и проверка is_active.
        public UserRow login(LoginRequest request) {
            Map<String, String> errors = new LinkedHashMap<>();
            String email = validateEmail(request == null ? null : request.email(), errors);
            String password = required(request == null ? null : request.password(), "password", "Укажите пароль", errors);
            failValidation(errors);

            UserRow user = findByEmail(email);
            if (user == null || !BCrypt.checkpw(password, user.passwordHash())) {
                throw new ApiException(401, "UNAUTHORIZED", "Неверный email или пароль");
            }
            if (!user.active()) {
                throw new ApiException(403, "ACCOUNT_DISABLED", "Учётная запись отключена");
            }
            return user;
        }

        public UserRow userById(long id) {
            UserRow user = db.queryOne(
                    "SELECT id, email, password_hash, full_name, phone, role, is_active FROM users WHERE id = ?",
                    rs -> mapUser(rs), id
            );
            if (user == null) {
                throw new ApiException(401, "UNAUTHORIZED", "Пользователь не найден");
            }
            return user;
        }

        public UserResponse response(UserRow user) {
            return new UserResponse(user.id(), user.email(), user.fullName(), user.phone(),
                    user.role().name(), user.role().title());
        }

        private UserRow findByEmail(String email) {
            return db.queryOne(
                    "SELECT id, email, password_hash, full_name, phone, role, is_active FROM users WHERE email = ? COLLATE NOCASE",
                    rs -> mapUser(rs), email
            );
        }

        private boolean exists(String email) {
            return db.count("SELECT COUNT(*) FROM users WHERE email = ? COLLATE NOCASE", email) > 0;
        }
    }
