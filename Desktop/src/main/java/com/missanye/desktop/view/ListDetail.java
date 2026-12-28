package com.missanye.desktop.view;

import javafx.scene.control.Button;
import javafx.scene.layout.*;

/** Une liste, puis la fiche choisie : à côté si la place le permet, sinon à la place de la liste. */
public final class ListDetail {
    private static final double SIDE_BY_SIDE=760;
    private final HBox page;private final Region list,detail;private final Button back;private boolean open,alone;

    public ListDetail(HBox page,Region list,Region detail,Button back,Runnable close){
        this.page=page;this.list=list;this.detail=detail;this.back=back;back.setGraphic(Ui.chevron(180));back.setOnAction(e->close.run());
        page.widthProperty().addListener((o,a,b)->arrange());setOpen(false);
    }
    /** Une rubrique sans liste occupe toute la page. */
    public void setAlone(boolean value){alone=value;arrange();}
    public void setOpen(boolean value){open=value;arrange();}
    private void arrange(){
        boolean wide=page.getWidth()>=SIDE_BY_SIDE;double side=Math.max(300,Math.min(360,page.getWidth()*.36));
        if(alone){Ui.show(list,false);Ui.show(detail,true);Ui.show(back,false);detail.setMinWidth(0);detail.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(detail,Priority.ALWAYS);return;}
        Ui.show(list,wide||!open);Ui.show(detail,open);Ui.show(back,!wide);
        detail.setMinWidth(wide?side:0);detail.setPrefWidth(side);detail.setMaxWidth(wide?side:Double.MAX_VALUE);HBox.setHgrow(detail,wide?Priority.NEVER:Priority.ALWAYS);
    }
}
