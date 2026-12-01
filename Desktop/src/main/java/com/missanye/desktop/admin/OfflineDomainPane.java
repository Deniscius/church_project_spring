package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import java.time.*;
import java.util.*;
import java.util.function.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Native editor queues only admitted draft operations. Server decisions remain authoritative. */
public final class OfflineDomainPane extends VBox {
    private static final ObjectMapper JSON=new ObjectMapper();
    private record Choice(String id,String label){public String toString(){return label;}}
    public interface Runner{void run(java.util.concurrent.Callable<JsonNode> action,Consumer<JsonNode> success);}
    private final PastoralWorkspace service;private final JsonNode snapshot;private final String domain;private final Runnable dirty;private final Runner runner;
    private final VBox fields=new VBox(10),lineBox=new VBox(10);private final Map<String,Supplier<JsonNode>> values=new LinkedHashMap<>();
    private final ComboBox<Choice> type=new ComboBox<>(),records=new ComboBox<>();private final Label notice=new Label();
    private boolean building,queued;private final Button submit=new Button("Conserver et transmettre au retour de la connexion");private final VBox journal=new VBox(8);private JsonNode selected;private String rejectedId;private final List<Supplier<ObjectNode>> lines=new ArrayList<>();
    public OfflineDomainPane(PastoralWorkspace service,String domain,JsonNode snapshot,Runnable dirty,Runner runner){
        super(12);this.service=service;this.snapshot=snapshot;this.domain=domain;this.dirty=dirty;this.runner=runner;getStyleClass().add("administration-editor");
        var title=new Label(domain.equals("pastoral")?"Vie pastorale et annuaire":domain.equals("collections")?"Préparer un comptage":"Préparer l’équipe liturgique");title.getStyleClass().add("section-title");
        notice.setWrapText(true);if(snapshot.hasNonNull("cachedAt")){var stamp=new Label("Dernière copie du serveur : "+com.missanye.desktop.model.ScreenFormats.date(snapshot.path("cachedAt").asText()));stamp.getStyleClass().add("muted");getChildren().add(stamp);}
        var hint=new Label("Enregistrement dans le journal chiffré de ce poste. Transmission avec contrôle des droits et des versions au retour de la connexion. La validation, la clôture et la publication restent sur le web.");hint.setWrapText(true);
        if(domain.equals("pastoral"))type.getItems().addAll(new Choice("ACTIVITY","Activités"),new Choice("PERSON","Personnes"),new Choice("STRUCTURE","Structures"),new Choice("MANDATE","Mandats"),new Choice("YEAR","Années pastorales"));
        else type.getItems().add(new Choice(domain,"collections".equals(domain)?"Quêtes":"Équipes"));
        var fresh=new Button("Nouvelle fiche");fresh.setOnAction(e->{records.getSelectionModel().clearSelection();selected=null;rejectedId=null;render(null);});fresh.setDisable(domain.equals("liturgy"));
        submit.setId("pastoralQueue");submit.getStyleClass().add("primary-button");submit.setWrapText(true);submit.setOnAction(e->queue());
        try{submit.setDisable(!service.writable(domain));}catch(Exception e){submit.setDisable(true);notice.setText(e.getMessage());}
        records.setPromptText("Choisir une fiche existante");records.setMaxWidth(Double.MAX_VALUE);type.setMaxWidth(Double.MAX_VALUE);
        type.setOnAction(e->loadRecords());records.setOnAction(e->{var choice=records.getValue();if(choice==null)return;for(var r:rows())if(choice.id().equals(r.path("id").asText())){selected=r;rejectedId=null;render(r);break;}});
        var export=new Button("Exporter la rubrique sans coordonnées");export.setOnAction(e->exportCsv());
        var refreshJournal=new Button("Actualiser le journal local");refreshJournal.setOnAction(e->pending());var toolbar=new FlowPane(8,8,fresh,export,refreshJournal);
        if(domain.equals("pastoral")){var word=new Button("Examiner un document Word");word.setDisable(!service.online());word.setOnAction(e->wordPreview());toolbar.getChildren().add(word);}
        getChildren().addAll(title,hint,type,records,toolbar,fields,submit,notice,journal);type.getSelectionModel().selectFirst();loadRecords();pending();
    }
    private void changed(){if(!building)dirty.run();}
    private String kind(){return type.getValue().id();}
    private JsonNode rows(){return snapshot.path(switch(kind()){case "PERSON"->"people";case "STRUCTURE"->"structures";case "MANDATE"->"mandates";case "YEAR"->"years";case "ACTIVITY"->"activities";case "collections"->"entries";default->"events";});}
    private String title(JsonNode r){var v=r.has("values")?r.path("values"):r;String text=v.path("name").asText(v.path("title").asText(v.path("responsibility").asText("Fiche")));return text+(v.hasNonNull("startsOn")?" · "+v.path("startsOn").asText():"");}
    private void loadRecords(){selected=null;rejectedId=null;records.getItems().clear();for(var r:rows())records.getItems().add(new Choice(r.path("id").asText(),title(r)));render(null);}
    private JsonNode node(Object value){return value==null?JSON.nullNode():JSON.valueToTree(value);}
    private void text(String key,String label,JsonNode initial,boolean required){var input=new TextField(initial.path(key).asText(""));input.setId("pastoral-"+key);input.setPromptText(required?"Obligatoire":"Facultatif");input.setMaxWidth(Double.MAX_VALUE);input.textProperty().addListener((o,a,b)->dirty.run());fields.getChildren().addAll(new Label(label+(required?" *":"")),input);values.put(key,()->{String v=input.getText().trim();if(required&&v.isBlank())throw new IllegalArgumentException("Complétez "+label+".");return v.isBlank()?JSON.nullNode():node(v);});}
    private void date(String key,String label,JsonNode initial,boolean required){var input=new DatePicker(initial.path(key).asText("").isBlank()?null:LocalDate.parse(initial.path(key).asText()));input.setMaxWidth(Double.MAX_VALUE);input.valueProperty().addListener((o,a,b)->dirty.run());fields.getChildren().addAll(new Label(label+(required?" *":"")),input);values.put(key,()->{if(required&&input.getValue()==null)throw new IllegalArgumentException("Complétez "+label+".");return node(input.getValue()==null?null:input.getValue().toString());});}
    private void choice(String key,String label,JsonNode initial,List<Choice> options,boolean required){var input=new ComboBox<Choice>();input.setId("pastoral-"+key);input.getItems().addAll(options);input.setMaxWidth(Double.MAX_VALUE);input.setPromptText(required?"Choisir":"Facultatif");for(var c:options)if(c.id().equals(initial.path(key).asText()))input.setValue(c);input.valueProperty().addListener((o,a,b)->dirty.run());fields.getChildren().addAll(new Label(label+(required?" *":"")),input);values.put(key,()->{if(required&&input.getValue()==null)throw new IllegalArgumentException("Choisissez "+label+".");return node(input.getValue()==null?null:input.getValue().id());});}
    private List<Choice> options(String... pairs){var rows=new ArrayList<Choice>();for(int i=0;i<pairs.length;i+=2)rows.add(new Choice(pairs[i],pairs[i+1]));return rows;}
    private List<Choice> refs(String field){var rows=new ArrayList<Choice>();for(var r:snapshot.path(field))rows.add(new Choice(r.path("id").asText(),title(r)));return rows;}
    private void render(JsonNode row){
        building=true;queued=false;fields.setDisable(false);try{submit.setDisable(!service.writable(domain));}catch(Exception ex){submit.setDisable(true);}values.clear();lines.clear();fields.getChildren().clear();lineBox.getChildren().clear();var initial=row==null?JSON.createObjectNode():row.has("values")?row.path("values"):row;
        switch(kind()){
            case "STRUCTURE"->{text("name","Nom de la structure",initial,true);choice("kind","Type",initial,options("CPP","CPP","CPAE","CPAE","COMMISSION","Commission","ASSOCIATION","Association","CHOIR","Chorale","MOVEMENT","Mouvement","FEDERATION","Fédération","OTHER","Autre"),true);var active=new CheckBox("Structure active");active.setSelected(!initial.has("active")||initial.path("active").asBoolean());active.setOnAction(e->dirty.run());fields.getChildren().add(active);values.put("active",()->node(active.isSelected()));choice("choirId","Chorale existante (type Chorale uniquement)",initial,refs("choirs"),false);}
            case "PERSON"->{text("name","Nom complet",initial,true);choice("kind","Type",initial,options("PERSON","Personne","PRIEST","Prêtre","GROUP","Groupe"),true);values.put("email",JSON::nullNode);values.put("phone",JSON::nullNode);values.put("updateContacts",()->node(false));fields.getChildren().add(new Label("Les coordonnées privées se gèrent uniquement en ligne."));}
            case "MANDATE"->{choice("participantId","Personne ou groupe",initial,refs("people"),true);choice("structureId","Structure",initial,refs("structures"),true);text("responsibility","Responsabilité",initial,true);date("startsOn","Début du mandat",initial,true);date("endsOn","Fin du mandat",initial,false);}
            case "YEAR"->{text("name","Nom de l’année pastorale",initial,true);date("startsOn","Début",initial,true);date("endsOn","Fin",initial,true);text("zone","Fuseau horaire",initial.has("zone")?initial:JSON.createObjectNode().put("zone","Africa/Lome"),true);}
            case "ACTIVITY"->{text("title","Titre",initial,true);choice("yearId","Année pastorale",initial,refs("years"),true);choice("structureId","Structure organisatrice",initial,refs("structures"),false);date("startsOn","Date de début (vide si à fixer)",initial,false);date("endsOn","Fin de période",initial,false);text("time","Heure locale (HH:mm, facultative)",initial,false);text("durationMinutes","Durée en minutes",initial.has("durationMinutes")?initial:JSON.createObjectNode().put("durationMinutes",60),true);choice("frequency","Récurrence",initial,options("ONCE","Une seule fois","WEEKLY","Chaque semaine","MONTHLY_DATE","Même date du mois","FIRST_WEEKDAY","Premier jour choisi du mois","LAST_WEEKDAY","Dernier jour choisi du mois"),true);choice("weekday","Jour de semaine",initial,options("MONDAY","Lundi","TUESDAY","Mardi","WEDNESDAY","Mercredi","THURSDAY","Jeudi","FRIDAY","Vendredi","SATURDAY","Samedi","SUNDAY","Dimanche"),false);text("place","Lieu",initial,true);values.put("state",()->node("DRAFT"));var celebrations=new ArrayList<Choice>();for(var c:snapshot.path("celebrations"))celebrations.add(new Choice(c.path("id").asText(),c.path("startsAt").asText()+" · "+c.path("title").asText()));choice("afterCelebrationId","Après une messe (même date, sans heure fixe)",initial,celebrations,false);}
            case "collections"->{date("collectedOn","Date de recette",initial,true);text("title","Titre du comptage",initial,true);text("declaredTotal","Total physique (F CFA, facultatif)",initial,false);fields.getChildren().add(lineBox);for(var line:initial.path("lines"))collectionLine(line);if(lines.isEmpty())collectionLine(JSON.createObjectNode());var add=new Button("Ajouter une ligne de recette");add.setOnAction(e->{collectionLine(JSON.createObjectNode());changed();});fields.getChildren().add(add);}
            default->{text("reason","Motif de la révision",JSON.createObjectNode(),true);fields.getChildren().add(lineBox);for(var a:initial.path("assignments"))assignment(a);var add=new Button("Ajouter un intervenant");add.setOnAction(e->{assignment(JSON.createObjectNode());changed();});fields.getChildren().add(add);}
        }
        building=false;
    }
    private void collectionLine(JsonNode initial){
        var category=new ComboBox<Choice>();for(var c:snapshot.path("categories"))category.getItems().add(new Choice(c.path("code").asText(),c.path("label").asText()));for(var c:category.getItems())if(c.id().equals(initial.path("categoryCode").asText()))category.setValue(c);
        var amount=new TextField(initial.path("amount").asText(""));var place=new TextField(initial.path("place").asText(""));var time=new TextField(initial.path("celebrationTime").asText(""));
        var box=new VBox(6,new Label("Catégorie"),category,new Label("Montant entier (vide = non renseigné)"),amount,new Label("Lieu"),place,new Label("Heure (facultative)"),time);box.getStyleClass().add("administration-editor");var remove=new Button("Retirer cette ligne");box.getChildren().add(remove);
        Supplier<ObjectNode> read=()->{if(category.getValue()==null||place.getText().isBlank())throw new IllegalArgumentException("Complétez la catégorie et le lieu de chaque ligne.");var v=JSON.createObjectNode().put("categoryCode",category.getValue().id()).put("place",place.getText().trim());v.set("amount",amount.getText().isBlank()?JSON.nullNode():node(whole(amount.getText())));v.set("celebrationTime",time.getText().isBlank()?JSON.nullNode():node(LocalTime.parse(time.getText()).toString()));v.set("eventId",initial.path("eventId").isMissingNode()?JSON.nullNode():initial.path("eventId"));return v;};
        lines.add(read);lineBox.getChildren().add(box);remove.setOnAction(e->{lines.remove(read);lineBox.getChildren().remove(box);changed();});for(var input:List.of(amount,place,time))input.textProperty().addListener((o,a,b)->dirty.run());category.valueProperty().addListener((o,a,b)->dirty.run());
    }
    private void assignment(JsonNode initial){
        var role=new ComboBox<Choice>();for(var r:snapshot.path("roles"))role.getItems().add(new Choice(r.path("code").asText(),r.path("label").asText()));var person=new ComboBox<Choice>();
        Runnable filter=()->{person.getItems().clear();if(role.getValue()==null)return;for(var p:snapshot.path("participants"))if(p.path("active").asBoolean()){boolean qualified=false;for(var code:p.path("serviceCodes"))if(code.asText().equals(role.getValue().id()))qualified=true;if(qualified)person.getItems().add(new Choice(p.path("id").asText(),p.path("name").asText()));}};
        role.setOnAction(e->{filter.run();changed();});for(var r:role.getItems())if(r.id().equals(initial.path("roleCode").asText()))role.setValue(r);filter.run();for(var p:person.getItems())if(p.id().equals(initial.path("participantId").asText()))person.setValue(p);person.setOnAction(e->dirty.run());
        var box=new VBox(6,new Label("Service"),role,new Label("Intervenant qualifié"),person);var remove=new Button("Retirer l’affectation");box.getChildren().add(remove);
        Supplier<ObjectNode> read=()->{if(role.getValue()==null||person.getValue()==null)throw new IllegalArgumentException("Complétez chaque affectation.");return JSON.createObjectNode().put("roleCode",role.getValue().id()).put("participantId",person.getValue().id());};lines.add(read);lineBox.getChildren().add(box);remove.setOnAction(e->{lines.remove(read);lineBox.getChildren().remove(box);changed();});
    }
    private long whole(String value){if(!value.matches("[0-9]{1,13}"))throw new IllegalArgumentException("Saisissez un montant entier positif ou nul.");long n=Long.parseLong(value);if(n>1_000_000_000_000L)throw new IllegalArgumentException("Montant trop élevé.");return n;}
    private void queue(){
        if(queued)return;
        try{var body=JSON.createObjectNode();for(var field:values.entrySet())body.set(field.getKey(),field.getValue().get());
            String id=selected==null?(domain.equals("pastoral")?UUID.randomUUID().toString():null):selected.path("id").asText();long version=selected==null?0:selected.path("version").asLong();
            if(domain.equals("pastoral")){
                if(selected==null&&Set.of("PERSON","STRUCTURE").contains(kind()))for(var row:rows())if(row.path("values").path("name").asText().strip().equalsIgnoreCase(body.path("name").asText().strip())){
                    var duplicate=new Alert(Alert.AlertType.CONFIRMATION,"Une fiche porte déjà ce nom. Vérifiez qu’il s’agit d’une autre personne ou structure avant de créer un doublon.",ButtonType.OK,ButtonType.CANCEL);duplicate.setHeaderText("Nom déjà présent dans l’annuaire");if(duplicate.showAndWait().orElse(ButtonType.CANCEL)!=ButtonType.OK)return;break;
                }
                if(kind().equals("ACTIVITY")){body.put("durationMinutes",Integer.parseInt(body.path("durationMinutes").asText()));if(body.path("time").isTextual())LocalTime.parse(body.path("time").asText());}
                var command=JSON.createObjectNode().put("kind",kind());command.set("values",body);body=command;
                if(selected!=null&&kind().equals("ACTIVITY")&&!"DRAFT".equals(selected.path("values").path("state").asText()))throw new IllegalArgumentException("Repassez cette activité en brouillon sur le web.");
            }else if(domain.equals("collections")){
                if(snapshot.path("closed").asBoolean()||(selected!=null&&(!"DRAFT".equals(selected.path("status").asText())||selected.hasNonNull("reversalOf"))))throw new IllegalArgumentException("Seul un comptage ordinaire en brouillon dans un mois ouvert est modifiable.");
                body.set("declaredTotal",body.path("declaredTotal").isNull()?JSON.nullNode():node(whole(body.path("declaredTotal").asText())));var items=body.putArray("lines");for(var line:lines)items.add(line.get());if(items.isEmpty()||items.size()>100)throw new IllegalArgumentException("Un comptage comporte entre 1 et 100 lignes.");
            }else{
                if(selected==null||!"DRAFT".equals(selected.path("status").asText())||"REMOVED".equals(selected.path("sourceState").asText()))throw new IllegalArgumentException("Sélectionnez une célébration active en brouillon.");var items=body.putArray("assignments");for(var line:lines)items.add(line.get());
            }
            String target=id;long expected=version;String rejected=rejectedId;var payload=body;
            runner.run(()->service.queue(domain,target,expected,payload,rejected),result->{queued=true;submit.setDisable(true);fields.setDisable(true);pending();notice.setText("Opération conservée localement. La confirmation du serveur apparaîtra dans le journal après synchronisation.");changed();});
        }catch(Exception ex){notice.setText(ex.getMessage()==null?"Vérifiez les champs saisis.":ex.getMessage());}
    }
    private void pending(){
        try{journal.getChildren().clear();var entries=service.pending(domain);if(entries.isEmpty())return;var box=journal;box.getChildren().add(new Label("Votre journal de cette rubrique"));
            for(var e:entries){String state=e.path("state").asText();var label=new Label((switch(state){case "REJECTED"->"À rapprocher";case "BLOCKED"->"Droits à vérifier";default->"En attente de transmission";})+" · "+com.missanye.desktop.model.ScreenFormats.date(e.path("createdAt").asText())+"\n"+e.path("error").asText(""));label.setWrapText(true);box.getChildren().add(label);
                if(state.equals("REJECTED")){var compare=new Button("Comparer ma saisie avec le serveur");compare.setOnAction(event->compare(e));box.getChildren().add(compare);}
            }
        }catch(Exception ex){notice.setText(ex.getMessage());}
    }
    private void compare(JsonNode entry){
        var local=entry.path("payload");if(domain.equals("pastoral")){String k=local.path("values").path("kind").asText();for(var c:type.getItems())if(c.id().equals(k)){type.setValue(c);break;}}
        JsonNode server=null;for(var r:rows())if(r.path("id").asText().equals(local.path("entityId").asText()))server=r;
        if(server==null){notice.setText("La fiche n’est pas dans la copie de ce mois. Actualisez en ligne avant de rapprocher le conflit.");return;}
        var localValues=domain.equals("pastoral")?local.path("values").path("values"):local.path("values");var serverValues=server.has("values")?server.path("values"):server;
        var dialog=new Dialog<ButtonType>();dialog.setTitle("Rapprocher le conflit sans écraser le serveur");var content=new VBox(10,new Label("Comparez les deux versions. Reprendre la saisie ouvre le formulaire avec la version serveur affichée ; aucun envoi n’a lieu avant votre nouvel enregistrement."));
        var a=new TextArea(readable(localValues));var b=new TextArea(readable(serverValues));a.setEditable(false);b.setEditable(false);a.setWrapText(true);b.setWrapText(true);content.getChildren().addAll(new Label("Votre saisie locale"),a,new Label("Version du serveur : "+server.path("version").asLong()),b);dialog.getDialogPane().setContent(content);dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);dialog.setHeaderText("Reprendre votre saisie pour la corriger ?");
        if(dialog.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK){selected=server;rejectedId=entry.path("id").asText();var reviewed=(ObjectNode)server.deepCopy();if(domain.equals("pastoral"))reviewed.set("values",localValues.deepCopy());else{reviewed=(ObjectNode)localValues.deepCopy();reviewed.set("id",server.path("id"));reviewed.set("version",server.path("version"));reviewed.set("status",server.path("status"));}render(reviewed);changed();}
    }
    private void wordPreview(){
        if(!Set.of("PERSON","STRUCTURE","ACTIVITY").contains(kind())){notice.setText("Choisissez Personnes, Structures ou Activités pour préparer la reprise.");return;}
        var chooser=new javafx.stage.FileChooser();chooser.setTitle("Examiner un document Word");chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Document Word","*.docx"));var file=chooser.showOpenDialog(getScene().getWindow());if(file==null)return;
        runner.run(()->service.preview(file.toPath()),rows->{
            var dialog=new Dialog<ButtonType>();dialog.setTitle("Aperçu avant reprise : aucun enregistrement automatique");var list=new ListView<Choice>();
            for(var row:rows)for(var cell:row.path("cells"))if(!cell.asText().isBlank())list.getItems().add(new Choice(cell.asText(),"Tableau "+row.path("table").asInt()+", ligne "+row.path("line").asInt()+" · "+cell.asText()));
            list.setPrefSize(700,400);dialog.getDialogPane().setContent(new VBox(10,new Label("Choisissez un texte puis complétez et vérifiez la fiche. Les dates inconnues restent vides."),list));dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,ButtonType.CANCEL);
            if(dialog.showAndWait().orElse(ButtonType.CANCEL)==ButtonType.OK&&list.getSelectionModel().getSelectedItem()!=null){var proposed=JSON.createObjectNode();proposed.putObject("values").put(kind().equals("ACTIVITY")?"title":"name",list.getSelectionModel().getSelectedItem().id());selected=null;rejectedId=null;render(proposed);changed();notice.setText("Texte repris pour vérification. Vérifiez les fiches existantes et complétez les références avant enregistrement.");}
        });
    }
    private void exportCsv(){
        var chooser=new javafx.stage.FileChooser();chooser.setTitle("Exporter sans coordonnées privées");chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Tableur CSV","*.csv"));chooser.setInitialFileName("pastorale-"+domain+".csv");var file=chooser.showSaveDialog(getScene().getWindow());if(file==null)return;
        try{var output=new StringBuilder("\uFEFFNom;Début ou date;Fin;État;Lieu;Montant calculé XOF;Total physique XOF;Détail\r\n");
            for(var r:rows()){
                var v=r.has("values")?r.path("values"):r;var detail=new ArrayList<String>();
                if(domain.equals("collections"))for(var line:v.path("lines")){String category="Recette";for(var c:snapshot.path("categories"))if(c.path("code").equals(line.path("categoryCode")))category=c.path("label").asText();detail.add(category+" · "+line.path("place").asText()+" : "+(line.path("amount").isNumber()?line.path("amount").asText():"Non renseigné"));}
                if(domain.equals("liturgy"))for(var link:v.path("assignments")){String person="Intervenant",role="Service";for(var p:snapshot.path("participants"))if(p.path("id").equals(link.path("participantId")))person=p.path("name").asText();for(var p:snapshot.path("roles"))if(p.path("code").equals(link.path("roleCode")))role=p.path("label").asText();detail.add(role+" : "+person);}
                String state=switch(v.path("state").asText(v.path("status").asText(""))){case "DRAFT"->"Brouillon";case "CONFIRMED"->"Confirmé";case "PUBLISHED"->"Publié";case "SUBMITTED"->"À valider";case "VALIDATED"->"Validé";case "CANCELLED"->"Annulé";default->"";};
                var cells=List.of(title(r),v.path("startsOn").asText(v.path("collectedOn").asText(v.path("startsAt").asText(""))),v.path("endsOn").asText(v.path("endsAt").asText("")),state,v.path("place").asText(""),v.path("computedTotal").asText(""),v.path("declaredTotal").asText(""),String.join(" | ",detail));
                output.append(String.join(";",cells.stream().map(OfflineDomainPane::csv).toList())).append("\r\n");
            }
            java.nio.file.Files.writeString(file.toPath(),output.toString(),java.nio.charset.StandardCharsets.UTF_8);notice.setText("Export enregistré sans coordonnées privées.");
        }catch(Exception ex){notice.setText("Impossible d’enregistrer cet export.");}
    }
    static String csv(String text){String safe=text.matches("(?s)^\\s*[=+@-].*")?"'"+text:text;return "\""+safe.replace("\"","\"\"")+"\"";}
    private String reference(String field,JsonNode id){
        if(id.isNull()||id.isMissingNode()||id.asText().isBlank())return "Non renseigné";
        var pools=switch(field){case "participantId"->List.of("people","participants");case "structureId"->List.of("structures");case "yearId"->List.of("years");case "afterCelebrationId","eventId"->List.of("celebrations","events");default->List.<String>of();};
        for(var pool:pools)for(var row:snapshot.path(pool))if(row.path("id").asText().equals(id.asText()))return title(row);
        return "Référence à vérifier dans le registre";
    }
    private String readable(JsonNode object){
        var text=new StringBuilder();
        object.fields().forEachRemaining(e->{
            String key=e.getKey();var value=e.getValue();
            if(Set.of("operationId","entityId","id","version","createdBy","preparedBy","submittedBy","validatedBy","sourceHoraireId","sourceDate","sourceState","reversalOf","complete").contains(key))return;
            String label=switch(key){case "name"->"Nom";case "title"->"Titre";case "responsibility"->"Responsabilité";case "startsOn","collectedOn","startsAt"->"Début / date";case "endsOn","endsAt"->"Fin";case "place"->"Lieu";case "time"->"Heure";case "durationMinutes"->"Durée en minutes";case "frequency"->"Récurrence";case "declaredTotal"->"Comptage physique";case "computedTotal"->"Somme des lignes";case "lines"->"Lignes de recettes";case "assignments"->"Équipe";case "participantId"->"Personne ou groupe";case "structureId"->"Structure";case "yearId"->"Année pastorale";case "afterCelebrationId"->"Messe liée";case "reason"->"Motif";case "state","status"->"État";case "kind"->"Type";case "weekday"->"Jour de semaine";case "zone"->"Fuseau";case "active"->"Actif";default->null;};
            if(label==null)return;text.append(label).append(" : ");
            if(Set.of("participantId","structureId","yearId","afterCelebrationId").contains(key))text.append(reference(key,value));
            else if(key.equals("assignments"))for(var link:value){String role="Service";for(var r:snapshot.path("roles"))if(r.path("code").equals(link.path("roleCode")))role=r.path("label").asText();text.append("\n  ").append(role).append(" : ").append(reference("participantId",link.path("participantId")));}
            else if(key.equals("lines"))for(var line:value){String category="Recette";for(var c:snapshot.path("categories"))if(c.path("code").equals(line.path("categoryCode")))category=c.path("label").asText();text.append("\n  ").append(category).append(" · ").append(line.path("place").asText()).append(" : ").append(line.path("amount").isNumber()?line.path("amount").asText()+" F CFA":"Non renseigné");}
            else if(value.isNull())text.append("Non renseigné");
            else if(value.isBoolean())text.append(value.asBoolean()?"Oui":"Non");
            else text.append(switch(value.asText()){case "DRAFT"->"Brouillon";case "CONFIRMED"->"Confirmé";case "CANCELLED"->"Annulé";case "PUBLISHED"->"Publié";case "SUBMITTED"->"À valider";case "VALIDATED"->"Validé";case "ONCE"->"Une seule fois";case "WEEKLY"->"Chaque semaine";case "MONTHLY_DATE"->"Même date du mois";case "FIRST_WEEKDAY"->"Premier jour choisi du mois";case "LAST_WEEKDAY"->"Dernier jour choisi du mois";default->value.asText();});
            text.append('\n');
        });return text.toString();
    }
}
