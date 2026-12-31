package com.eyram.dev.church_project_spring.business.service.catechism;

import jakarta.validation.constraints.*;
import java.time.*;
import java.util.List;
import java.util.UUID;

/** Contrat de la catéchèse. Une année porte le numéro de son début : 2026 pour 2026-2027. */
public final class CatechismModels {
    private CatechismModels() {}

    public enum Path { COMMUNION, CONFIRMATION, ADULT }
    public enum Baptism { YES, NO, UNKNOWN }
    public enum Result { PASSED, REPEAT }
    public enum Sacrament { BAPTISM, COMMUNION, CONFIRMATION }
    public enum SacramentState { CHECK, READY, ADMITTED, RECEIVED }

    public record Settings(@Min(1) @Max(6) int communionYears, @Min(1) @Max(6) int confirmationYears, @Min(1) @Max(6) int adultYears) {
        public int years(Path path) {
            return switch (path) {
                case COMMUNION -> communionYears;
                case CONFIRMATION -> confirmationYears;
                case ADULT -> adultYears;
            };
        }
    }

    public record SettingsInput(@Min(1) @Max(6) int communionYears, @Min(1) @Max(6) int confirmationYears, @Min(1) @Max(6) int adultYears,
                                @NotNull LocalDate startsOn, @NotNull LocalDate endsOn) {}

    public record TeacherName(UUID id, String name) {}

    public record Group(UUID id, Path path, int step, String name, DayOfWeek weekday, LocalTime time, int durationMinutes, String place,
                        List<TeacherName> teachers, int people, LocalDate lastRollCall, long version) {}

    public record GroupInput(@NotNull Path path, @Min(1) @Max(6) int step, @Size(max = 80) String name, DayOfWeek weekday, LocalTime time,
                             @Min(15) @Max(480) Integer durationMinutes, @Size(max = 120) String place,
                             @Size(max = 10) List<@NotNull UUID> teachers, @PositiveOrZero long version) {}

    /** nextReady : l'année suivante a déjà ses groupes. */
    public record Overview(int year, List<Integer> years, LocalDate startsOn, LocalDate endsOn, Settings settings, List<Group> groups,
                           int people, List<String> places, boolean nextReady) {}

    /** absentInRow : absences de suite aux derniers appels, à signaler à partir de trois. */
    public record PersonLine(UUID id, String lastName, String firstNames, UUID groupId, String group, int sessions, int absences, int absentInRow,
                             boolean incomplete) {}

    public record GroupPage(Group group, int year, List<PersonLine> people) {}

    public record PersonInput(@NotBlank @Size(max = 100) String lastName, @NotBlank @Size(max = 150) String firstNames, @PastOrPresent LocalDate birthDate,
                              @NotNull Baptism baptism, @PastOrPresent LocalDate baptisedOn, @Size(max = 150) String baptisedAt,
                              @Size(max = 150) String guardianName, @Size(max = 30) String guardianPhone, boolean guardianConsent, @PositiveOrZero long version) {}

    /** sure : la personne porte le même nom qu'une fiche existante, et c'est bien quelqu'un d'autre. */
    public record EnrolmentInput(@NotNull @jakarta.validation.Valid PersonInput person, @NotNull UUID groupId, boolean sure) {}

    /** Sans identifiant, rien n'est enregistré : la fiche ressemble à celles de same. */
    public record Enrolled(UUID id, List<PersonLine> same) {}

    public record Step(int year, UUID groupId, Path path, int step, String group, Result result, int sessions, int absences, List<String> teachers) {}

    public record Received(Sacrament kind, String admittedBy, LocalDate admittedOn, LocalDate receivedOn) {}

    public record Person(UUID id, String lastName, String firstNames, LocalDate birthDate, Baptism baptism, LocalDate baptisedOn, String baptisedAt,
                         String guardianName, String guardianPhone, boolean guardianConsent, LocalDate leftOn, String leftReason, long version,
                         List<Step> steps, List<Received> sacraments, int absentInRow, boolean removable) {}

    public record MoveInput(@NotNull UUID groupId) {}

    public record LeaveInput(@PastOrPresent LocalDate on, @Size(max = 200) String reason) {}

    public record Candidate(UUID id, String lastName, String firstNames, String group, SacramentState state, List<String> toCheck, LocalDate receivedOn) {}

    public record SacramentPage(int year, Sacrament kind, List<Candidate> people) {}

    /** keep : le curé admet malgré les points à vérifier, en connaissance de cause. */
    public record AdmissionInput(@NotNull Integer year, @NotNull Sacrament kind, @NotEmpty @Size(max = 500) List<@NotNull UUID> people, boolean keep) {}

    public record ReceptionInput(@NotNull Sacrament kind, @NotEmpty @Size(max = 500) List<@NotNull UUID> people, @NotNull @PastOrPresent LocalDate receivedOn) {}

    public record WithdrawalInput(@NotNull Sacrament kind, @NotNull UUID person) {}

    /** account : la personne se connecte elle-même pour faire l'appel. */
    public record Teacher(UUID id, String name, String phone, boolean account, boolean active, List<String> groups, long version) {}

    public record TeacherInput(@NotBlank @Size(max = 150) String name, @Size(max = 30) String phone, boolean active, @PositiveOrZero long version) {}

    public record NextGroup(UUID id, String name, Path path, int step, String next, List<PersonLine> people) {}

    public record NextYear(int from, int to, int moved, List<NextGroup> groups) {}

    public record NextYearInput(@NotNull Integer from, @Size(max = 5000) List<@NotNull UUID> repeats) {}

    public record Pupil(UUID id, String lastName, String firstNames, boolean present, int absentInRow) {}

    public record RollCall(UUID groupId, String group, LocalDate date, boolean taken, String takenBy, List<LocalDate> dates, List<Pupil> people) {}

    public record RollCallInput(@NotNull LocalDate date, @NotNull @Size(max = 500) List<@NotNull UUID> absent) {}
}
