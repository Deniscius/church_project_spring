package com.missanye.desktop.view;

import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Font;

/** Petites pièces communes à tous les écrans, reprises du site. */
public final class Ui {
    private Ui(){}
    /** Même police que le site et les reçus, sans dépendre des polices installées sur le poste. */
    static void loadFonts(){
        for(String name:new String[]{"Figtree-Regular.ttf","Figtree-Bold.ttf"})
            try(var font=Ui.class.getResourceAsStream("/com/missanye/printing/fonts/"+name)){if(font!=null)Font.loadFont(font,14);}
            catch(java.io.IOException unavailable){/* La police du système prend le relais. */}
    }
    public static void show(Node node,boolean visible){node.setVisible(visible);node.setManaged(visible);}
    public static Label text(String value,String... classes){
        var label=new Label(value);label.setWrapText(true);label.setMinHeight(Region.USE_PREF_SIZE);label.getStyleClass().addAll(classes);return label;
    }
    public static SVGPath chevron(double angle){var path=new SVGPath();path.setContent("M0 0 L5 5 L0 10");path.getStyleClass().add("chevron");path.setRotate(angle);return path;}
    public static Button link(String title,Runnable action){var button=new Button(title);button.getStyleClass().add("link-button");button.setOnAction(e->action.run());return button;}
    /** Ligne cliquable : repère facultatif, titre, précision, valeur à droite. */
    public static Button row(String lead,String title,String detail,String end,boolean attention,Runnable action){
        var line=new HBox(16);line.setAlignment(Pos.CENTER_LEFT);
        if(lead!=null){var mark=new Label(lead);mark.getStyleClass().add("row-lead");mark.setMinWidth(76);line.getChildren().add(mark);}
        var name=new Label(title);name.getStyleClass().add("row-title");name.setMinWidth(0);var words=new VBox(3,name);words.setMinWidth(0);words.setAlignment(Pos.CENTER_LEFT);HBox.setHgrow(words,Priority.ALWAYS);
        if(detail!=null&&!detail.isBlank()){var more=new Label(detail);more.getStyleClass().add("muted");more.setMinWidth(0);words.getChildren().add(more);}
        line.getChildren().add(words);
        if(end!=null&&!end.isBlank()){var value=new Label(end);value.setMinWidth(Region.USE_PREF_SIZE);if(attention)value.getStyleClass().add("attention");line.getChildren().add(value);}
        line.getChildren().add(chevron(0));
        var button=new Button();button.getStyleClass().add("row-button");button.setGraphic(line);button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);button.setMaxWidth(Double.MAX_VALUE);button.setMinWidth(0);button.setPrefWidth(300);
        line.prefWidthProperty().bind(button.widthProperty().subtract(20));line.maxWidthProperty().bind(button.widthProperty().subtract(20));line.setMinWidth(0);
        button.setAccessibleText(title+(detail==null||detail.isBlank()?"":", "+detail)+(end==null||end.isBlank()?"":", "+end));button.setOnAction(e->action.run());return button;
    }
    /** Cellule à deux lignes : le nom en gras, la précision en dessous. */
    public static <S> javafx.util.Callback<TableColumn<S,String>,TableCell<S,String>> twoLines(java.util.function.Function<S,String> detail){
        return column->new TableCell<>(){
            private final Label name=new Label(),more=new Label();private final VBox words=new VBox(3,name,more);
            {name.getStyleClass().add("row-title");more.getStyleClass().add("muted");words.setAlignment(Pos.CENTER_LEFT);for(var label:new Label[]{name,more})label.maxWidthProperty().bind(column.widthProperty().subtract(18));}
            @Override protected void updateItem(String value,boolean empty){
                super.updateItem(value,empty);setText(null);var row=getTableView()==null||getIndex()<0||getIndex()>=getTableView().getItems().size()?null:getTableView().getItems().get(getIndex());if(empty||row==null){setGraphic(null);return;}
                name.setText(value);String text=detail.apply(row);more.setText(text==null?"":text.replaceAll("\\s+"," "));show(more,!more.getText().isBlank());setGraphic(words);setTooltip(more.getText().length()<45?null:new Tooltip(text));
            }
        };
    }
    /** État en toutes lettres ; ce qui attend une action ressort. */
    public static <S> javafx.util.Callback<TableColumn<S,String>,TableCell<S,String>> status(java.util.function.Predicate<String> attention){
        return column->new TableCell<>(){@Override protected void updateItem(String value,boolean empty){super.updateItem(value,empty);setText(null);if(empty||value==null){setGraphic(null);return;}var label=text(value);if(attention.test(value))label.getStyleClass().add("attention");label.maxWidthProperty().bind(column.widthProperty().subtract(16));setGraphic(label);}};
    }
    /** Informations d'une fiche : l'intitulé à gauche, la valeur à droite, un trait entre chaque ligne. */
    public static void fact(GridPane facts,String name,String value){
        if(value==null||value.isBlank()||value.equals("—"))return;
        if(facts.getColumnConstraints().isEmpty()){var names=new ColumnConstraints(118);var values=new ColumnConstraints();values.setHgrow(Priority.ALWAYS);values.setMinWidth(0);facts.getColumnConstraints().addAll(names,values);facts.getStyleClass().add("facts");}
        int row=facts.getRowCount();var left=text(name,"muted","fact");var right=text(value,"fact");
        for(var cell:new Label[]{left,right}){cell.setMaxWidth(Double.MAX_VALUE);cell.setMaxHeight(Double.MAX_VALUE);GridPane.setFillHeight(cell,true);}
        facts.addRow(row,left,right);
    }
    /** Fenêtres de message : même style que l'application, sans l'icône par défaut. */
    public static <T> Dialog<T> style(Dialog<T> dialog){
        var pane=dialog.getDialogPane();String sheet=java.util.Objects.requireNonNull(Ui.class.getResource("desktop.css")).toExternalForm();
        if(!pane.getStylesheets().contains(sheet))pane.getStylesheets().add(sheet);if(!pane.getStyleClass().contains("app-dialog"))pane.getStyleClass().add("app-dialog");
        dialog.setGraphic(null);return dialog;
    }
}
