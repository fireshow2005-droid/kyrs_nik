/*
 * DTO: DoctorCardResponse — Карточка врача для публичного каталога.
 */

package ru.course.doctorapp.dto;

public record DoctorCardResponse(long id,
            String fullName,
            long specialtyId,
            String specialtyName,
            int experienceYears,
            String bio,
            String photoUrl,
            double rating,
            int reviewCount) {
}
