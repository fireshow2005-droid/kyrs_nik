/*
 * ФАЙЛ: Dtos.java — JSON-контракты API.
 * ЧТО ВНУТРИ: request-DTO читаются Jackson из тела, response-DTO уходят клиенту.
 * ОСОБЕННОСТЬ: это Java record без Jackson-аннотаций; имена полей совпадают с JSON.
 * ПОИСК: [DTO] ответы | запросы | ошибка
 */

package ru.course.doctorapp;

import java.util.Map;

public final class Dtos {

    private Dtos() {
    }

    // [DTO] ответы API
    public record UserResponse(
            long id,
            String email,
            String fullName,
            String phone,
            String role,
            String roleTitle
    ) {
    }

    public record DoctorCardResponse(
            long id,
            String fullName,
            long specialtyId,
            String specialtyName,
            int experienceYears,
            String bio,
            String photoUrl,
            double rating,
            int reviewCount
    ) {
    }

    public record AdminDoctorResponse(
            long id,
            String fullName,
            String email,
            String phone,
            long specialtyId,
            String specialtyName,
            int experienceYears,
            String bio,
            String photoUrl,
            boolean active
    ) {
    }

    public record DoctorDocumentResponse(
            long id,
            String title,
            String type,
            String url,
            String previewUrl
    ) {
    }

    public record SlotResponse(
            long id,
            long doctorId,
            String startsAt,
            String endsAt,
            boolean available
    ) {
    }

    public record AppointmentResponse(
            long id,
            long clientId,
            String clientName,
            long doctorId,
            String doctorName,
            String specialtyName,
            long slotId,
            String startsAt,
            String endsAt,
            String status,
            String statusTitle,
            String cancelReason,
            String createdAt,
            boolean canCancel,
            boolean canReschedule,
            boolean canComplete
    ) {
    }

    public record ReviewResponse(
            long id,
            long appointmentId,
            long clientId,
            String clientName,
            long doctorId,
            String doctorName,
            String specialtyName,
            String startsAt,
            int rating,
            String comment,
            String status,
            String statusTitle,
            String createdAt,
            String moderatedAt,
            boolean canEdit
    ) {
    }

    public record PublicReviewResponse(
            long id,
            String clientName,
            int rating,
            String comment,
            String createdAt
    ) {
    }

    public record SpecialtyResponse(long id, String name, String description) {
    }

    public record AdminStatisticsResponse(
            long users,
            long clients,
            long doctors,
            long appointments,
            long booked,
            long cancelled,
            long completed,
            long pendingReviews,
            long approvedReviews,
            double averageRating
    ) {
    }

    public record DoctorStatisticsResponse(
            long appointments,
            long booked,
            long cancelled,
            long completed,
            long approvedReviews,
            double averageRating
    ) {
    }

    public record GenerateSlotsResponse(int created, int skipped) {
    }

    // [DTO] тела запросов
    public record RegisterRequest(String email, String password, String fullName, String phone) {
    }

    public record LoginRequest(String email, String password) {
    }

    public record CreateAppointmentRequest(long slotId) {
    }

    public record CancelAppointmentRequest(String reason) {
    }

    public record RescheduleAppointmentRequest(long newSlotId) {
    }

    public record CreateReviewRequest(int rating, String comment) {
    }

    public record CreateSpecialtyRequest(String name, String description) {
    }

    public record CreateDoctorRequest(
            String email,
            String password,
            String fullName,
            String phone,
            Long specialtyId,
            int experienceYears,
            String bio,
            String photoUrl
    ) {
    }

    public record UpdateDoctorRequest(
            String fullName,
            String phone,
            Long specialtyId,
            int experienceYears,
            String bio,
            String photoUrl,
            boolean active
    ) {
    }

    public record GenerateSlotsRequest(
            String date,
            String startTime,
            String endTime,
            int slotMinutes
    ) {
    }

    // [DTO] единый формат ошибки
    public record ApiError(String code, String message, Map<String, String> fieldErrors) {
    }
}
