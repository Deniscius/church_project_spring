package com.eyram.dev.church_project_spring.business.service.pastoral;
import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import static org.assertj.core.api.Assertions.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
class PastoralCalendarTest {
    Activity activity(Frequency f,DayOfWeek day){return new Activity("Réunion",UUID.randomUUID(),null,LocalDate.of(2026,12,1),LocalDate.of(2027,2,28),LocalTime.of(16,0),60,f,day,null,"Salle",State.DRAFT);}
    @Test void firstSaturdayAndLastSundayCrossYears(){
        var from=LocalDate.of(2026,12,1);var to=LocalDate.of(2027,2,28);
        assertThat(PastoralCalendar.dates(activity(Frequency.FIRST_WEEKDAY,DayOfWeek.SATURDAY),from,to)).containsExactly(LocalDate.of(2026,12,5),LocalDate.of(2027,1,2),LocalDate.of(2027,2,6));
        assertThat(PastoralCalendar.dates(activity(Frequency.LAST_WEEKDAY,DayOfWeek.SUNDAY),from,to)).containsExactly(LocalDate.of(2026,12,27),LocalDate.of(2027,1,31),LocalDate.of(2027,2,28));
    }
    @Test void day31DoesNotInventAnOccurrenceInFebruary(){
        var a=new Activity("Réunion",UUID.randomUUID(),null,LocalDate.of(2026,12,31),LocalDate.of(2027,3,31),null,60,Frequency.MONTHLY_DATE,null,null,"Salle",State.DRAFT);
        assertThat(PastoralCalendar.dates(a,a.startsOn(),a.endsOn())).containsExactly(LocalDate.of(2026,12,31),LocalDate.of(2027,1,31),LocalDate.of(2027,3,31));
    }
    @Test void unknownDatesRemainUnknownAndCannotBeConfirmed(){
        var a=new Activity("Confirmation à fixer",UUID.randomUUID(),null,null,null,null,60,Frequency.ONCE,null,null,"Église",State.DRAFT);
        var year=new PastoralYear("2026–27",LocalDate.of(2026,9,1),LocalDate.of(2027,8,31),"Africa/Lome");
        PastoralCalendar.validate(a,year);assertThat(PastoralCalendar.dates(a,year.startsOn(),year.endsOn())).isEmpty();
        assertThatThrownBy(()->PastoralCalendar.validate(new Activity(a.title(),a.yearId(),null,null,null,null,60,Frequency.ONCE,null,null,"Église",State.CONFIRMED),year)).hasMessageContaining("brouillon");
    }
}
