package com.missanye.desktop.view;

import java.util.*;
import javafx.beans.property.*;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.FlowPane;

/** Pastilles à choix unique : toutes les possibilités sont visibles et l'une d'elles est toujours active. */
public final class PillBar extends FlowPane {
    private final Map<String,ToggleButton> pills=new LinkedHashMap<>();
    private final StringProperty value=new SimpleStringProperty();

    public PillBar(){
        super(8,8);getStyleClass().add("pill-bar");
        value.addListener((o,old,chosen)->pills.forEach((name,pill)->pill.setSelected(name.equals(chosen))));
    }
    public void setOptions(String... names){
        pills.clear();getChildren().clear();
        for(String name:names){
            var pill=new ToggleButton(name);pill.getStyleClass().add("pill");
            pill.setOnAction(e->{pill.setSelected(true);value.set(name);});
            pills.put(name,pill);getChildren().add(pill);
        }
        if(names.length>0)value.set(names[0]);
        pills.forEach((name,pill)->pill.setSelected(name.equals(value.get())));
    }
    /** Le nombre n'apparaît que s'il y a quelque chose à voir. */
    public void count(String name,long count){pills.get(name).setText(count==0?name:name+"  "+count);}
    public void setValue(String name){if(!pills.containsKey(name))throw new IllegalArgumentException("Choix inconnu : "+name);value.set(name);}
    public String getValue(){return value.get();}
    public StringProperty valueProperty(){return value;}
}
