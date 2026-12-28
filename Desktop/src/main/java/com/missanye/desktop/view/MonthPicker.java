package com.missanye.desktop.view;

import com.missanye.desktop.model.ScreenFormats;
import java.time.*;
import java.util.function.Predicate;
import javafx.beans.property.ObjectProperty;
import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Calendrier toujours ouvert, comme sur le site : un clic choisit le jour. */
public final class MonthPicker extends VBox {
    private final ObjectProperty<LocalDate> value;
    private final Label title=new Label();
    private final Button previous=new Button(),next=new Button();
    private final GridPane days=new GridPane();
    private Predicate<LocalDate> allowed=day->true;
    private YearMonth month;

    public MonthPicker(ObjectProperty<LocalDate> value){
        super(8);this.value=value;getStyleClass().add("month-picker");
        title.getStyleClass().add("month-title");title.setMaxWidth(Double.MAX_VALUE);title.setAlignment(Pos.CENTER);HBox.setHgrow(title,Priority.ALWAYS);
        previous.setGraphic(Ui.chevron(180));previous.setAccessibleText("Mois précédent");next.setGraphic(Ui.chevron(0));next.setAccessibleText("Mois suivant");
        for(var arrow:new Button[]{previous,next})arrow.getStyleClass().add("month-arrow");
        previous.setOnAction(e->{month=month.minusMonths(1);refresh();});next.setOnAction(e->{month=month.plusMonths(1);refresh();});
        days.setHgap(4);days.setVgap(4);
        for(int i=0;i<7;i++){var column=new ColumnConstraints();column.setPercentWidth(100.0/7);column.setHalignment(HPos.CENTER);days.getColumnConstraints().add(column);}
        getChildren().addAll(new HBox(previous,title,next),days);
        value.addListener((o,a,b)->{if(b!=null)month=YearMonth.from(b);refresh();});
        month=YearMonth.from(value.get()==null?LocalDate.now():value.get());refresh();
    }
    public void setAllowed(Predicate<LocalDate> test){allowed=test;refresh();}
    public void refresh(){
        title.setText(ScreenFormats.month(month));previous.setDisable(!month.isAfter(YearMonth.now()));days.getChildren().clear();
        String[] names={"L","M","M","J","V","S","D"};
        for(int i=0;i<7;i++){var name=new Label(names[i]);name.getStyleClass().add("month-weekday");days.add(name,i,0);}
        int first=month.atDay(1).getDayOfWeek().getValue()-1;
        for(int number=1;number<=month.lengthOfMonth();number++){
            LocalDate day=month.atDay(number);var cell=new ToggleButton(Integer.toString(number));cell.getStyleClass().add("month-day");cell.setMaxWidth(Double.MAX_VALUE);
            cell.setAccessibleText(ScreenFormats.longDay(day));cell.setDisable(!allowed.test(day));cell.setSelected(day.equals(value.get()));
            cell.setOnAction(e->{cell.setSelected(true);value.set(day);});days.add(cell,(first+number-1)%7,1+(first+number-1)/7);
        }
    }
}
