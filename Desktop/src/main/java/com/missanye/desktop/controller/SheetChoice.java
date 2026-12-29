package com.missanye.desktop.controller;

import com.missanye.desktop.model.ScreenFormats;
import com.missanye.printing.CelebrationSheetPdf;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Une messe à imprimer ; sans heure, toutes les messes du jour. */
record SheetChoice(LocalTime time,String label){
    static List<SheetChoice> of(List<CelebrationSheetPdf.Mass> groups){
        var choices=new ArrayList<SheetChoice>();
        for(var mass:groups)if(mass.time()!=null||groups.size()==1)choices.add(new SheetChoice(mass.time(),sheetName(mass)+" : "+mass.intentions().size()+(mass.intentions().size()>1?" intentions":" intention")));
        if(groups.size()>1)choices.add(new SheetChoice(null,"Toutes les messes : une feuille pour chacune"));
        return choices;
    }
    /** « Messe du matin (06 h 00) » se lit « 6 h, Messe du matin ». */
    private static String sheetName(CelebrationSheetPdf.Mass mass){
        if(mass.time()==null)return "Heure à fixer";String name=mass.label().replaceFirst("\\s*\\(\\d{1,2} h \\d{2}\\)$","").replaceFirst("^Messe de \\d{1,2} h \\d{2}$","");
        return ScreenFormats.hour(mass.time())+(name.isBlank()?"":", "+name);
    }
    /** La messe qui vient ; à défaut, la première de la liste. */
    static SheetChoice next(List<SheetChoice> choices,LocalDate day){
        var now=LocalDateTime.now(ZoneId.of("Africa/Lome"));
        return choices.stream().filter(choice->choice.time()!=null&&day.atTime(choice.time()).isAfter(now)).findFirst().orElse(choices.isEmpty()?null:choices.get(0));
    }
}
