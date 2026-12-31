package com.eyram.dev.church_project_spring.business.service.pastoral;

import com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.Frequency;
import com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.State;
import com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.StructureKind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Groupes de la paroisse, programme annuel de chacun, agenda commun et bilan. */
public final class ProgramModels {
    private ProgramModels() {}

    public enum ProgramStatus { OPEN, SUBMITTED, VALIDATED }
    public enum Outcome { HELD, MOVED, CANCELLED }
    public enum Source { MASS, ACTIVITY, CATECHISM }

    public record Group(UUID id, String name, StructureKind kind, String leader, String phone, int members, boolean active, long version) {}

    public record GroupInput(@NotBlank @Size(max = 150) String name, @NotNull StructureKind kind,
                             @Size(max = 150) String leader, @Size(max = 40) String phone,
                             boolean active, @PositiveOrZero long version) {}

    public record Year(UUID id, String name, LocalDate startsOn, LocalDate endsOn, LocalDate dueOn, long version) {}

    public record YearInput(@NotBlank @Size(max = 150) String name, @NotNull LocalDate startsOn,
                            @NotNull LocalDate endsOn, LocalDate dueOn, @PositiveOrZero long version) {}

    /** groupId est vide pour le programme de toute la paroisse. */
    public record ProgramSummary(UUID groupId, String name, StructureKind kind, String leader, String phone,
                                 ProgramStatus status, Instant submittedAt, String submittedBy, Instant validatedAt,
                                 int activities, int waiting, int toCheck, int returned, boolean linkGiven) {}

    public record Programs(Year year, List<Year> years, List<ProgramSummary> programs) {}

    /** Une activité dit quand elle a lieu ; sans date, elle attend d'être fixée. */
    public record LineInput(@NotBlank @Size(max = 150) String title, @NotNull Frequency frequency,
                            LocalDate startsOn, LocalDate endsOn, DayOfWeek weekday, LocalTime time,
                            @Min(1) @Max(10080) Integer durationMinutes, @NotBlank @Size(max = 150) String place,
                            @PositiveOrZero long version) {}

    public record LinesInput(@NotEmpty @Size(max = 100) List<@NotNull @Valid LineInput> lines) {}

    /** Le lieu est déjà pris : par qui, le premier jour concerné, et combien d'autres jours. */
    public record Conflict(String with, LocalDate date, LocalTime time, int others, String freePlace) {}

    public record Line(UUID id, long version, String title, Frequency frequency, LocalDate startsOn, LocalDate endsOn,
                       DayOfWeek weekday, LocalTime time, int durationMinutes, String place, State state,
                       String note, Conflict conflict) {}

    public record Program(UUID groupId, String name, StructureKind kind, String leader, String phone, Year year,
                          ProgramStatus status, Instant submittedAt, String submittedBy, Instant validatedAt,
                          String validatedBy, List<Line> lines, List<String> places) {}

    public record LineVersion(@NotNull UUID id, @PositiveOrZero long version) {}

    /** keep : garder l'activité même si le lieu est déjà pris. */
    public record ValidationInput(@NotEmpty @Size(max = 200) List<@NotNull @Valid LineVersion> lines, boolean keep) {}

    public record ReturnInput(@PositiveOrZero long version, @NotBlank @Size(max = 300) String note) {}

    public record LinkInput(boolean renew) {}

    public record Link(String token, LocalDate expiresOn) {}

    /** Ce que voit le responsable avec son lien : son programme, et rien des autres. */
    public record LeaderProgram(String parish, String name, String leader, Year year, ProgramStatus status,
                                Instant submittedAt, List<Line> lines, List<String> places) {}

    public record AgendaItem(Source source, UUID id, LocalDate date, LocalTime time, LocalTime endTime, String title,
                             String group, UUID groupId, String place, int day, int days, boolean recurring,
                             Outcome outcome, LocalDate movedTo, LocalTime movedTime, LocalDate movedFrom) {}

    public record AgendaGroup(UUID id, String name) {}

    public record Agenda(List<AgendaItem> items, List<AgendaGroup> groups) {}

    /** outcome vide : effacer ce qui avait été noté. */
    public record OutcomeInput(Outcome outcome, LocalDate movedTo, LocalTime movedTime) {}

    public record ToConfirm(UUID activityId, LocalDate date, String title, String group) {}

    public record GroupReport(UUID groupId, String name, StructureKind kind, int planned, int held, int moved,
                              int cancelled, int toConfirm) {}

    public record Report(LocalDate from, LocalDate to, List<GroupReport> groups, List<ToConfirm> toConfirm) {}

    /** Une ligne lue dans un fichier : ce qui a été compris, le texte d'origine, et ce qui mérite un coup d'œil. */
    public record FileLine(String title, Frequency frequency, LocalDate startsOn, LocalDate endsOn, DayOfWeek weekday,
                           LocalTime time, Integer durationMinutes, String place, String source, String warning) {}
}
