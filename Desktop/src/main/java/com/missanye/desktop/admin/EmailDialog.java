package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.JsonNode;
import com.missanye.desktop.service.OperationErrors;
import com.missanye.desktop.view.*;
import javafx.concurrent.Task;
import javafx.event.ActionEvent;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Une adresse, puis le code reçu à cette adresse. L'ancienne reste valable jusque-là. */
final class EmailDialog {
    private EmailDialog(){}
    static Optional<JsonNode> show(WorkbenchView view,ParishAdministration service,String module,String start){
        var worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"email-code");t.setDaemon(true);return t;});
        try{
            var dialog=view.decorate(new Dialog<JsonNode>(),520);dialog.setTitle("Adresse e-mail");dialog.setHeaderText(module.equals("parish")?"L’adresse de la paroisse":"Votre adresse e-mail");
            var next=new ButtonType("Recevoir le code",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE),next);
            var button=(Button)dialog.getDialogPane().lookupButton(next);button.setId("emailNext");
            var address=new TextField(start);address.setId("emailAddress");address.setPromptText("prenom.nom@gmail.com");
            var code=new TextField();code.setId("emailCode");code.setPromptText("6 chiffres");
            var problem=Ui.text("","error-message");problem.setId("emailProblem");Ui.show(problem,false);
            for(var field:new TextField[]{address,code})field.textProperty().addListener((o,a,b)->Ui.show(problem,false));
            var explain=Ui.text(module.equals("parish")?"Elle est écrite sur les reçus. Un code y sera envoyé pour vérifier qu’elle existe.":"Votre adresse personnelle convient. Un code y sera envoyé pour vérifier qu’elle existe.","muted");
            var addressLabel=Ui.text("Adresse e-mail","field-label");addressLabel.setLabelFor(address);var codeLabel=Ui.text("Code reçu","field-label");codeLabel.setLabelFor(code);
            var again=new Button("Corriger l’adresse ou recevoir un autre code");again.getStyleClass().add("link-button");
            var first=new VBox(6,addressLabel,address);var second=new VBox(6,codeLabel,code,again);Ui.show(second,false);
            var steps=new VBox(14,explain,first,second,problem);dialog.getDialogPane().setContent(steps);dialog.getDialogPane().setPrefHeight(330);
            boolean[] sent={false};JsonNode[] saved={null};
            Runnable back=()->{sent[0]=false;code.clear();Ui.show(first,true);Ui.show(second,false);Ui.show(problem,false);button.setText("Recevoir le code");address.requestFocus();};again.setOnAction(e->back.run());
            button.addEventFilter(ActionEvent.ACTION,e->{
                if(saved[0]!=null)return;e.consume();Ui.show(problem,false);
                String email=address.getText().strip(),digits=code.getText().replaceAll("\\D","");
                String wrong=!sent[0]&&!email.matches("[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+")?"Écrivez une adresse comme prenom.nom@gmail.com":sent[0]&&digits.length()!=6?"Recopiez les 6 chiffres reçus par e-mail.":"";
                if(!wrong.isEmpty()){problem.setText(wrong);Ui.show(problem,true);return;}
                button.setDisable(true);
                Callable<JsonNode> action=sent[0]?()->service.confirmEmail(module,digits):()->service.sendEmailCode(module,email);
                Consumer<JsonNode> done=answer->{
                    if(sent[0]){saved[0]=answer;button.fire();return;}
                    sent[0]=true;explain.setText("Un code vient de partir à "+answer.path("email").asText(email)+". Il est valable "+answer.path("expiresInMinutes").asInt(10)+" minutes. Regardez aussi dans les indésirables.");
                    Ui.show(first,false);Ui.show(second,true);button.setText("Confirmer l’adresse");code.requestFocus();
                };
                var task=new Task<JsonNode>(){protected JsonNode call()throws Exception{return action.call();}};
                task.setOnSucceeded(event->{button.setDisable(false);done.accept(task.getValue());});
                task.setOnFailed(event->{button.setDisable(false);problem.setText(OperationErrors.message(task.getException()));Ui.show(problem,true);});worker.submit(task);
            });
            dialog.setResultConverter(type->type==next?saved[0]:null);return dialog.showAndWait();
        }finally{worker.shutdownNow();}
    }
}
