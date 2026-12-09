/*
 * DTO: ApiError — Единый JSON-формат ошибки.
 */

package ru.course.doctorapp.dto;

import java.util.Map;

public record ApiError(String code, String message, Map<String, String> fieldErrors) {
}
