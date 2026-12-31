package com.eyram.dev.church_project_spring.business.service.pastoral;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class PastoralModels {
    private PastoralModels() {}
    public enum StructureKind { CPP, CPAE, COMMISSION, ASSOCIATION, CHOIR, MOVEMENT, PRAYER_GROUP, FEDERATION, OTHER }
    public enum Frequency { ONCE, WEEKLY, MONTHLY_DATE, FIRST_WEEKDAY, SECOND_WEEKDAY, THIRD_WEEKDAY, LAST_WEEKDAY }
    public enum State { DRAFT, CONFIRMED, CANCELLED }
    public enum EntityKind { STRUCTURE, PERSON, MANDATE, YEAR, ACTIVITY }
    public record Structure(@NotBlank @Size(max=150) String name,@NotNull StructureKind kind,UUID choirId,boolean active) {}
    public record Person(@NotBlank @Size(max=150) String name,@NotBlank @Pattern(regexp="PRIEST|PERSON|GROUP") String kind,
        @Email @Size(max=200) String email,@Size(max=40) String phone,boolean updateContacts) {
        public Person(String name,String kind,String email,String phone){this(name,kind,email,phone,true);}
    }
    public record Mandate(@NotNull UUID participantId,@NotNull UUID structureId,@NotBlank @Size(max=150) String responsibility,
        @NotNull LocalDate startsOn,LocalDate endsOn) {}
    public record PastoralYear(@NotBlank @Size(max=150) String name,@NotNull LocalDate startsOn,@NotNull LocalDate endsOn,
        @NotNull @Size(max=60) String zone) {}
    public record Activity(@NotBlank @Size(max=150) String title,@NotNull UUID yearId,UUID structureId,
        LocalDate startsOn,LocalDate endsOn,LocalTime time,@NotNull @Min(1) @Max(10080) Integer durationMinutes,
        @NotNull Frequency frequency,DayOfWeek weekday,UUID afterCelebrationId,
        @NotBlank @Size(max=150) String place,@NotNull State state) {}
    public record Command(@NotNull UUID operationId,@NotNull UUID entityId,@NotNull EntityKind kind,
        @NotNull @PositiveOrZero Long version,@NotNull tools.jackson.databind.JsonNode values) {}
    public record Saved(UUID id,long version,boolean replayed) {}
    public record Occurrence(UUID activityId,String title,LocalDate date,LocalDateTime startsAt,LocalDateTime endsAt,
        String place,State state,UUID structureId,String timing) {}
}
