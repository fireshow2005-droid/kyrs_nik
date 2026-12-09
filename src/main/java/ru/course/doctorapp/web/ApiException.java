/*
 * ОЖИДАЕМАЯ ОШИБКА API.
 */

package ru.course.doctorapp.web;

import java.util.Map;
public final class ApiException extends RuntimeException {

        private final int status;
        private final String code;
        private final Map<String, String> fieldErrors;

        public ApiException(int status, String code, String message) {
            this(status, code, message, Map.of());
        }
        public ApiException(int status, String code, String message, Map<String, String> fieldErrors) {
            super(message);
            this.status = status;
            this.code = code;
            this.fieldErrors = fieldErrors;
        }

        public int status() {
            return status;
        }

        public String code() {
            return code;
        }

        public Map<String, String> fieldErrors() {
            return fieldErrors;
        }
    }
