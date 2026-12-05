package ru.course.doctorapp;

import java.util.Map;

/**
 * Все JSON-контракты API собраны в одном файле, чтобы их было легко найти и объяснить.
 *
 * <p>Response-записи сериализуются Jackson в ответ, Request-записи разбираются
 * из тела POST/PUT. ApiError — единый формат ошибки.</p>
 */
public final class Dtos {

    private Dtos() {
    }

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

    public record ApiError(String code, String message, Map<String, String> fieldErrors) {
    }
}
