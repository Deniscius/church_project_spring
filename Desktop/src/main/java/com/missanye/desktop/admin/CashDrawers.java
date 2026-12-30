package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.desktop.service.OperationErrors;
import com.missanye.desktop.view.*;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** La caisse de la personne au guichet : ce qu'elle contient, ce qui attend le comptable, et le comptage qui la clôture. */
final class CashDrawers {
    private CashDrawers(){}

    static void fill(VBox box,JsonNode page,ParishAdministration service,Consumer<JsonNode> close){
        box.getChildren().clear();if(!page.isObject())return;boolean collects=service.allowed("payment:manage");
        if(collects){
            JsonNode mine=null;for(var drawer:page.path("ouvertes"))if(drawer.path("aMoi").asBoolean())mine=drawer;
            var section=new VBox(6,Ui.text("Votre caisse","section-title"));box.getChildren().add(section);
            if(mine==null)section.getChildren().add(Ui.text("Elle est vide. Elle se remplit à chaque paiement en espèces que vous encaissez.","muted"));
            else{
                section.getChildren().addAll(Ui.text(ScreenFormats.money(mine.path("attendu")),"amount"),Ui.text(payments(mine)+" depuis le "+ScreenFormats.date(mine.path("premier").asText()),"muted"));
                var last=page.path("historique").path(0);
                if("RENVOYEE".equals(last.path("statut").asText())&&last.path("secretaireId").asText().equals(mine.path("secretaireId").asText()))section.getChildren().add(Ui.text("Renvoyée par "+last.path("traitePar").asText()+" : "+last.path("motifRenvoi").asText()+". Recomptez, puis clôturez de nouveau.","attention"));
                section.getChildren().add(button("Clôturer ma caisse","primary-button","closeDrawer",service,mine,close));
            }
        }
        var waiting=page.path("aRecevoir");
        if(!waiting.isEmpty()){
            var section=new VBox(4,Ui.text(service.allowed("treasury:manage")?"À recevoir":"À remettre au comptable","section-title"));box.getChildren().add(section);
            for(var closing:waiting)section.getChildren().add(Ui.text(ScreenFormats.money(closing.path("compte"))+", caisse de "+closing.path("secretaire").asText()+" clôturée le "+ScreenFormats.date(closing.path("clotureLe").asText())));
            if(service.allowed("treasury:manage"))section.getChildren().add(Ui.text("Confirmez sur le site que vous avez reçu l’argent.","muted"));
        }
        if(collects)for(var drawer:page.path("ouvertes"))if(!drawer.path("aMoi").asBoolean()&&drawer.path("aCloturer").asBoolean())
            box.getChildren().add(new VBox(4,Ui.text(ScreenFormats.money(drawer.path("attendu"))+" dans la caisse de "+drawer.path("nom").asText()+", qui n’a plus accès au secrétariat."),button("Clôturer cette caisse","link-button",null,service,drawer,close)));
    }
    private static Button button(String title,String style,String id,ParishAdministration service,JsonNode drawer,Consumer<JsonNode> close){
        var button=new Button(title);button.setId(id);button.getStyleClass().add(style);button.setDisable(!service.online());button.setOnAction(e->close.accept(drawer));return button;
    }
    private static String payments(JsonNode drawer){int count=drawer.path("nombre").asInt();return count+(count>1?" paiements":" paiement");}
    private static String gap(long difference){return ScreenFormats.money(com.fasterxml.jackson.databind.node.LongNode.valueOf(Math.abs(difference)))+(difference<0?" en moins":" en trop");}

    /** Compter l'argent, expliquer un écart, clôturer. Un refus du serveur reste affiché ici, sans perdre la saisie. */
    static Optional<JsonNode> count(WorkbenchView view,ParishAdministration service,JsonNode drawer,boolean refused){
        var worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"cash-drawer");t.setDaemon(true);return t;});
        try{
            long expected=drawer.path("attendu").asLong();var dialog=view.decorate(new Dialog<JsonNode>(),520);dialog.setTitle("Clôturer la caisse");
            dialog.setHeaderText(drawer.path("aMoi").asBoolean()?"Clôturer votre caisse":"Clôturer la caisse de "+drawer.path("nom").asText());
            var close=new ButtonType("Clôturer la caisse",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Revenir",ButtonBar.ButtonData.CANCEL_CLOSE),close);
            var button=(Button)dialog.getDialogPane().lookupButton(close);button.setId("drawerConfirm");
            var counted=new TextField();counted.setId("drawerCounted");counted.setTextFormatter(new TextFormatter<String>(change->change.getControlNewText().matches("[\\d \\u00a0\\u202f]{0,16}")?change:null));
            var reason=new TextField();reason.setId("drawerReason");reason.setTextFormatter(new TextFormatter<String>(change->change.getControlNewText().length()<=250?change:null));
            var countedLabel=Ui.text("Argent compté, en F CFA","field-label");countedLabel.setLabelFor(counted);var reasonLabel=Ui.text("","field-label");reasonLabel.setLabelFor(reason);
            var why=new VBox(6,reasonLabel,reason);Ui.show(why,false);var problem=Ui.text("","error-message");problem.setId("drawerProblem");Ui.show(problem,false);
            counted.textProperty().addListener((o,a,b)->{Ui.show(problem,false);Long amount=amount(b);boolean different=amount!=null&&amount!=expected;if(different)reasonLabel.setText("Pourquoi "+gap(amount-expected)+" ?");Ui.show(why,different);});
            reason.textProperty().addListener((o,a,b)->Ui.show(problem,false));
            var steps=new VBox(14,Ui.text("Il doit y avoir "+ScreenFormats.money(drawer.path("attendu"))+". Comptez l’argent, puis écrivez ce que vous trouvez."),new VBox(6,countedLabel,counted),why,problem);
            if(refused)steps.getChildren().add(Ui.text("Un paiement en espèces a été refusé par le serveur : il n’est pas dans ce total. Mettez cet argent de côté et voyez « Brouillons et envois ».","attention"));
            steps.getChildren().add(Ui.text("Vous avez encaissé sans connexion sur un autre ordinateur ? Envoyez d’abord ces paiements.","muted"));
            dialog.getDialogPane().setContent(steps);dialog.getDialogPane().setPrefHeight(refused?560:480);dialog.setOnShown(e->counted.requestFocus());
            JsonNode[] saved={null};boolean[] sending={false};
            button.addEventFilter(ActionEvent.ACTION,e->{
                if(saved[0]!=null)return;e.consume();if(sending[0])return;Long amount=amount(counted.getText());
                String wrong=amount==null?"Comptez l’argent, puis écrivez le total.":amount!=expected&&reason.getText().isBlank()?"Expliquez l’écart en quelques mots.":"";
                if(!wrong.isEmpty()){problem.setText(wrong);Ui.show(problem,true);(amount==null?counted:reason).requestFocus();return;}
                sending[0]=true;button.setDisable(true);String text=reason.getText().strip();
                var task=new Task<JsonNode>(){protected JsonNode call()throws Exception{return service.closeDrawer(drawer,amount,amount==expected?"":text);}};
                task.setOnSucceeded(done->{sending[0]=false;button.setDisable(false);saved[0]=task.getValue();button.fire();});
                task.setOnFailed(failed->{sending[0]=false;button.setDisable(false);problem.setText(OperationErrors.message(task.getException()));Ui.show(problem,true);});worker.submit(task);
            });
            dialog.setOnCloseRequest(e->{if(sending[0])e.consume();});
            dialog.setResultConverter(type->type==close?saved[0]:null);return dialog.showAndWait();
        }finally{worker.shutdown();}
    }
    private static Long amount(String text){String digits=text.replaceAll("\\D","");return digits.isEmpty()||digits.length()>12?null:Long.valueOf(digits);}
}
