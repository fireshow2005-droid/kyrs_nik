/*
 * DTO: SlotResponse — Слот приёма и признак доступности.
 */

package ru.course.doctorapp.dto;

public record SlotResponse(long id,
            long doctorId,
            String startsAt,
            String endsAt,
            boolean available) {
}
