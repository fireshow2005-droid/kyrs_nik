/*
 * DTO: GenerateSlotsRequest — Параметры генерации слотов.
 */

package ru.course.doctorapp.dto;

public record GenerateSlotsRequest(String date,
            String startTime,
            String endTime,
            int slotMinutes) {
}
