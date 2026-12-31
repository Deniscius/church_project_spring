package com.eyram.dev.church_project_spring.business.service.pastoral;

import static com.eyram.dev.church_project_spring.business.service.pastoral.PastoralModels.*;
import com.eyram.dev.church_project_spring.shared.BusinessRuleException;
import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

/** Calendar dates remain parish-local; unknown times are never invented. */
public final class PastoralCalendar {
    private PastoralCalendar() {}
    public static List<LocalDate> dates(Activity a,LocalDate from,LocalDate to) {
        if(from==null||to==null||to.isBefore(from)||to.isAfter(from.plusDays(370)))
            throw new BusinessRuleException("Choisissez une période de 371 jours maximum.");
        if(a.startsOn()==null)return List.of();
        LocalDate end=a.endsOn()==null?a.startsOn():a.endsOn();
        if(end.isBefore(a.startsOn()))throw new BusinessRuleException("La fin doit suivre le début.");
        var result=new ArrayList<LocalDate>();
        if(a.frequency()==Frequency.ONCE){if(!a.startsOn().isAfter(to)&&!end.isBefore(from))result.add(a.startsOn());return result;}
        if(a.frequency()!=Frequency.MONTHLY_DATE&&a.weekday()==null)
            throw new BusinessRuleException("Choisissez le jour de la récurrence.");
        for(var d=from.isAfter(a.startsOn())?from:a.startsOn();!d.isAfter(to)&&!d.isAfter(end);d=d.plusDays(1)){
            boolean include=switch(a.frequency()){
                case ONCE->false;
                case WEEKLY->d.getDayOfWeek()==a.weekday();
                case MONTHLY_DATE->d.getDayOfMonth()==a.startsOn().getDayOfMonth();
                case FIRST_WEEKDAY->d.equals(d.with(TemporalAdjusters.firstInMonth(a.weekday())));
                case SECOND_WEEKDAY->d.equals(d.with(TemporalAdjusters.dayOfWeekInMonth(2,a.weekday())));
                case THIRD_WEEKDAY->d.equals(d.with(TemporalAdjusters.dayOfWeekInMonth(3,a.weekday())));
                case LAST_WEEKDAY->d.equals(d.with(TemporalAdjusters.lastInMonth(a.weekday())));
            };
            if(include)result.add(d);
        }
        return List.copyOf(result);
    }
    public static void validate(Activity a,PastoralYear year){
        try{ZoneId.of(year.zone());}catch(DateTimeException ex){throw new BusinessRuleException("Fuseau horaire invalide.");}
        if(year.endsOn().isBefore(year.startsOn())||year.endsOn().isAfter(year.startsOn().plusYears(2)))throw new BusinessRuleException("L’année pastorale doit couvrir au maximum deux ans.");
        if(a.startsOn()==null){
            if(a.endsOn()!=null||a.time()!=null||a.frequency()!=Frequency.ONCE||a.afterCelebrationId()!=null||a.state()==State.CONFIRMED)
                throw new BusinessRuleException("Une activité sans date reste en brouillon, sans heure ni récurrence.");
            return;
        }
        var end=a.endsOn()==null?a.startsOn():a.endsOn();
        if(a.startsOn().isBefore(year.startsOn())||end.isAfter(year.endsOn())||end.isBefore(a.startsOn()))throw new BusinessRuleException("Les dates doivent appartenir à l’année pastorale.");
        if(a.frequency()!=Frequency.ONCE&&a.endsOn()==null)throw new BusinessRuleException("Indiquez la fin de la récurrence.");
        if(a.afterCelebrationId()!=null&&(a.frequency()!=Frequency.ONCE||a.time()!=null||!end.equals(a.startsOn())))throw new BusinessRuleException("Après une célébration : une seule date, sans heure fixe.");
        dates(a,a.startsOn(),end.isAfter(a.startsOn().plusDays(370))?a.startsOn().plusDays(370):end);
    }
}
