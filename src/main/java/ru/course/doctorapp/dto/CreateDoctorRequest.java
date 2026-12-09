/*
 * DTO: CreateDoctorRequest — Тело создания врача администратором.
 */

package ru.course.doctorapp.dto;

public record CreateDoctorRequest(String email,
            String password,
            String fullName,
            String phone,
            Long specialtyId,
            int experienceYears,
            String bio,
            String photoUrl) {
}
