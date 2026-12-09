/*
 * DTO: GenerateSlotsResponse — Сколько слотов создано и пропущено.
 */

package ru.course.doctorapp.dto;

public record GenerateSlotsResponse(int created, int skipped) {
}
