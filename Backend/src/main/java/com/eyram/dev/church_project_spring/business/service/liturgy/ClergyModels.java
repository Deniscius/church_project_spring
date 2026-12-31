package com.eyram.dev.church_project_spring.business.service.liturgy;

import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class ClergyModels {
    private ClergyModels() {}

    /** Dans l'ordre d'affichage. */
    public enum Duty {
        CURE, VICAIRE, PRETRE, DIACRE, SEMINARISTE;

        boolean celebrates() {
            return this == CURE || this == VICAIRE || this == PRETRE;
        }
    }

    public record MemberInput(
            @NotNull @PositiveOrZero Long version,
            @NotBlank @Size(max = 150) String name,
            @NotNull Duty duty,
            LocalDate startedOn,
            LocalDate endedOn,
            UUID userId
    ) {}

    /** Nouvelle nomination : dernier jour dans la paroisse et, si on le connaît, le remplaçant. */
    public record DepartureInput(
            @NotNull @PositiveOrZero Long version,
            @NotNull LocalDate endedOn,
            @Size(max = 150) String successorName
    ) {}

    public record VisibilityInput(boolean visible) {}

    public record Member(
            UUID id, String name, Duty duty, LocalDate startedOn, LocalDate endedOn, long version,
            UUID participantId, UUID userId, LocalDate accountEndsOn,
            LocalDateTime absentUntil, List<LocalDateTime> nextMasses, int massesToReassign
    ) {}

    /** Prêtre connu par son compte ou par les équipes, absent de la liste du clergé. */
    public record Suggestion(String name, Duty duty, UUID userId) {}

    public record Clergy(boolean visible, List<Member> members, List<Suggestion> suggestions) {}

    public record DepartureResult(int massesToReassign, boolean accountClosed, boolean accountRemains) {}

    public record PublicMember(String name, Duty duty) {}
}
