package com.eyram.dev.church_project_spring.business.service.collections;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.*;
import java.util.*;

public final class CollectionModels {
    private CollectionModels() {}
    public record Category(@NotBlank @Pattern(regexp="[A-Z][A-Z0-9_]{0,39}") String code,@NotBlank @Size(max=100) String label) {}
    public record Line(@NotBlank @Size(max=40) String categoryCode,@com.fasterxml.jackson.databind.annotation.JsonDeserialize(using=WholeFrancAmountDeserializer.class) @PositiveOrZero @Max(1000000000000L) Long amount,
        UUID eventId,LocalTime celebrationTime,@NotBlank @Size(max=150) String place) {}
    public record Draft(@NotNull UUID operationId,@NotNull LocalDate collectedOn,@NotBlank @Size(max=150) String title,
        @com.fasterxml.jackson.databind.annotation.JsonDeserialize(using=WholeFrancAmountDeserializer.class) @PositiveOrZero @Max(1000000000000L) Long declaredTotal,@NotNull @PositiveOrZero Long version,
        @NotNull @Size(max=100) List<@NotNull @Valid Line> lines) {}
    public record Decision(@NotNull @PositiveOrZero Long version,@NotBlank @Size(max=250) String reason) {}
    public record Reversal(@NotNull UUID operationId,@NotNull LocalDate postedOn,@NotBlank @Size(max=250) String reason) {}
    public record Entry(UUID id,UUID operationId,LocalDate collectedOn,String title,Long declaredTotal,String status,
        UUID reversalOf,String reason,long version,UUID createdBy,UUID preparedBy,UUID submittedBy,UUID validatedBy,List<Line> lines,Long computedTotal,boolean complete) {}
    public record Page(List<Entry> entries,long total,List<Category> categories,boolean closed,int page,int size) {}
    public record ReportRow(String month,String category,LocalTime celebrationTime,String place,long total) {}
    public record Report(List<ReportRow> rows,long total,long draftCount,long submittedCount,String currency) {}
}
