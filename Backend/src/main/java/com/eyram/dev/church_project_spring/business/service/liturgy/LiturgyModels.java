package com.eyram.dev.church_project_spring.business.service.liturgy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class LiturgyModels {
    private LiturgyModels() {}
    public enum Kind { MASS, ADORATION, CONFESSION, MEETING, PASSION, OTHER }
    public enum ParticipantKind { PRIEST, PERSON, GROUP }
    public enum Answer { PENDING, CONFIRMED, UNAVAILABLE }
    /** Quand la paroisse attend ce service : à chaque messe, le dimanche et les fêtes, au besoin, ou jamais. */
    public enum Need { ALWAYS, SUNDAY, OPTIONAL, HIDDEN }
    public enum Status { DRAFT, PUBLISHED, CANCELLED }
    public record Participant(UUID id,String name,ParticipantKind kind,boolean active,UUID choirId,List<String> serviceCodes,long version,List<UUID> memberIds,int recentServices,LocalDate leftOn) {}
    public record ParticipantInput(@NotBlank @Size(max=150) String name,@NotNull ParticipantKind kind,UUID choirId,@Size(max=50) List<@NotBlank String> serviceCodes,@Size(max=50) List<@NotNull UUID> memberIds) {
        public ParticipantInput(String name,ParticipantKind kind,UUID choirId){this(name,kind,choirId,null,null);}
        public ParticipantInput(String name,ParticipantKind kind,UUID choirId,List<String> serviceCodes){this(name,kind,choirId,serviceCodes,null);}
    }
    public record ParticipantUpdate(@NotNull @Valid ParticipantInput participant,@NotNull @PositiveOrZero Long version) {}
    public record ParticipantActivation(boolean active,@NotNull @PositiveOrZero Long version) {}
    public record Role(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{0,39}") String code,@NotBlank @Size(max=100) String label,Need need) {}
    public record Assignment(@NotNull UUID participantId,@NotBlank @Size(max=40) String roleCode) {}
    /** Où en est chaque personne : sa réponse, puis sa présence réelle. */
    public record Follow(UUID participantId,String roleCode,Answer answer,Instant answeredAt,String answeredBy,Boolean served,UUID replaces) {}
    public record AnswerInput(@NotNull @PositiveOrZero Long version,@NotNull UUID participantId,@NotNull Answer answer) {}
    public record PsalmInput(@NotNull @PositiveOrZero Long version,boolean sung) {}
    public record Absentee(@NotNull UUID participantId,@NotBlank @Size(max=40) String roleCode,UUID replacementId) {}
    public record AttendanceInput(@NotNull @PositiveOrZero Long version,@NotNull @Size(max=100) List<@NotNull @Valid Absentee> absentees) {}
    public record EventInput(@NotBlank @Size(max=150) String title,@NotNull Kind kind,
        @NotNull LocalDateTime startsAt,@NotNull LocalDateTime endsAt,@NotBlank @Size(max=150) String place,
        @NotNull @PositiveOrZero Long version) {}
    public record AssignmentsInput(@NotNull @PositiveOrZero Long version,@NotNull @Size(max=100) List<@NotNull @Valid Assignment> assignments,
        @NotBlank @Size(max=250) String reason) {}
    public record Transition(@NotNull @PositiveOrZero Long version,@NotNull Status status) {}
    public record AbsenceInput(@NotNull UUID participantId,@NotNull LocalDateTime startsAt,@NotNull LocalDateTime endsAt) {}
    public record Absence(UUID id,UUID participantId,LocalDateTime startsAt,LocalDateTime endsAt) {}
    public record Event(UUID id,String title,Kind kind,LocalDateTime startsAt,LocalDateTime endsAt,String place,Status status,long version,List<Assignment> assignments,UUID sourceHoraireId,LocalDate sourceDate,String sourceState,List<Follow> follow,boolean psalmSung,boolean special,Instant attendanceAt) {}
    public record Snapshot(List<Participant> participants,List<Role> roles,List<Event> events,List<Absence> absences) {}
}
