package com.eyram.dev.church_project_spring.business.service.liturgy;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class LiturgyModels {
    private LiturgyModels() {}
    public enum Kind { MASS, ADORATION, CONFESSION, MEETING, PASSION, OTHER }
    public enum ParticipantKind { PRIEST, PERSON, GROUP }
    public enum Status { DRAFT, PUBLISHED, CANCELLED }
    public record Participant(UUID id,String name,ParticipantKind kind,boolean active,UUID choirId,List<String> serviceCodes,long version) {}
    public record ParticipantInput(@NotBlank @Size(max=150) String name,@NotNull ParticipantKind kind,UUID choirId,@Size(max=50) List<@NotBlank String> serviceCodes) {
        public ParticipantInput(String name,ParticipantKind kind,UUID choirId){this(name,kind,choirId,null);}
    }
    public record ParticipantUpdate(@NotNull @Valid ParticipantInput participant,@NotNull @PositiveOrZero Long version) {}
    public record ParticipantActivation(boolean active,@NotNull @PositiveOrZero Long version) {}
    public record Role(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{0,39}") String code,@NotBlank @Size(max=100) String label) {}
    public record Assignment(@NotNull UUID participantId,@NotBlank @Size(max=40) String roleCode) {}
    public record EventInput(@NotBlank @Size(max=150) String title,@NotNull Kind kind,
        @NotNull LocalDateTime startsAt,@NotNull LocalDateTime endsAt,@NotBlank @Size(max=150) String place,
        @NotNull @PositiveOrZero Long version) {}
    public record AssignmentsInput(@NotNull @PositiveOrZero Long version,@NotNull @Size(max=100) List<@NotNull @Valid Assignment> assignments,
        @NotBlank @Size(max=250) String reason) {}
    public record Transition(@NotNull @PositiveOrZero Long version,@NotNull Status status) {}
    public record AbsenceInput(@NotNull UUID participantId,@NotNull LocalDateTime startsAt,@NotNull LocalDateTime endsAt) {}
    public record Absence(UUID id,UUID participantId,LocalDateTime startsAt,LocalDateTime endsAt) {}
    public record Event(UUID id,String title,Kind kind,LocalDateTime startsAt,LocalDateTime endsAt,String place,Status status,long version,List<Assignment> assignments,UUID sourceHoraireId,LocalDate sourceDate,String sourceState) {}
    public record Snapshot(List<Participant> participants,List<Role> roles,List<Event> events,List<Absence> absences) {}
}
