package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.desktop.view.*;
import java.time.*;
import java.util.*;
import java.util.function.*;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Vie pastorale, quêtes et équipes : une liste, puis une fiche. Seuls des brouillons partent d'ici ; le service garde le dernier mot. */
public final class OfflineDomainPane extends VBox {
    private static final ObjectMapper JSON=new ObjectMapper();
    private record Choice(String id,String label){public String toString(){return label;}}
    public interface Runner{void run(java.util.concurrent.Callable<JsonNode> action,Consumer<JsonNode> success);}
    private final PastoralWorkspace service;private final JsonNode snapshot;private final String domain;private final Runnable dirty;private final Runner runner;private final BooleanSupplier leave;
    private final VBox fields=new VBox(16),lineBox=new VBox(16),more=new VBox(16),records=new VBox(),journal=new VBox(8),list=new VBox(18),editor=new VBox(18);private Pane target=fields;private final Map<String,Supplier<JsonNode>> values=new LinkedHashMap<>();
    private final PillBar type=new PillBar();private final Map<String,String> kinds=new LinkedHashMap<>();private final Label notice=Ui.text("","notice"),title=Ui.text("","section-title");private final Button moreToggle=Ui.link("Plus d’options",()->openMore(true));
    private boolean building,queued,writable;private final Button submit=new Button("Enregistrer");private JsonNode selected;private String rejectedId;private final List<Supplier<ObjectNode>> lines=new ArrayList<>();
    public OfflineDomainPane(PastoralWorkspace service,String domain,JsonNode snapshot,Runnable dirty,Runner runner){this(service,domain,snapshot,dirty,runner,()->true);}
    /** @param leave demande s'il faut abandonner la saisie avant de revenir à la liste. */
    public OfflineDomainPane(PastoralWorkspace service,String domain,JsonNode snapshot,Runnable dirty,Runner runner,BooleanSupplier leave){
        super(16);this.service=service;this.snapshot=snapshot;this.domain=domain;this.dirty=dirty;this.runner=runner;this.leave=leave;
        try{writable=service.writable(domain);}catch(Exception refused){writable=false;}
        if(domain.equals("pastoral")){kinds.put("Activités","ACTIVITY");kinds.put("Personnes","PERSON");kinds.put("Groupes","STRUCTURE");kinds.put("Mandats","MANDATE");kinds.put("Années","YEAR");}else kinds.put(domain,domain);
        type.setOptions(kinds.keySet().toArray(String[]::new));Ui.show(type,kinds.size()>1);type.valueProperty().addListener((o,a,b)->loadRecords());
        var fresh=new Button(domain.equals("collections")?"Nouveau comptage":"Nouvelle fiche");fresh.setId("pastoralNew");fresh.getStyleClass().add("primary-button");fresh.setMinWidth(Region.USE_PREF_SIZE);fresh.setOnAction(e->open(null));Ui.show(fresh,writable&&!domain.equals("liturgy")&&!snapshot.path("closed").asBoolean());
        HBox.setHgrow(type,Priority.ALWAYS);var top=new HBox(12,type,fresh);
        var tools=new FlowPane(20,4,Ui.link("Garder la liste dans un tableur",this::exportCsv));if(domain.equals("pastoral")&&writable){var word=Ui.link("Reprendre un document Word",this::wordPreview);word.setDisable(!service.online());tools.getChildren().add(word);}
        list.getChildren().addAll(top,records,journal,tools);
        if(snapshot.hasNonNull("cachedAt")&&!service.online())list.getChildren().add(Ui.text("Informations du "+ScreenFormats.date(snapshot.path("cachedAt").asText())+".","muted"));
        var back=new Button("Retour à la liste");back.setId("pastoralBack");back.getStyleClass().add("back-button");back.setGraphic(Ui.chevron(180));back.setOnAction(e->{if(leave.getAsBoolean())showList();});
        submit.setId("pastoralQueue");submit.getStyleClass().add("primary-button");submit.setOnAction(e->queue());editor.setMaxWidth(600);editor.getChildren().addAll(back,title,fields,submit);
        notice.textProperty().addListener((o,a,b)->Ui.show(notice,!b.isBlank()));Ui.show(notice,false);getChildren().addAll(list,editor,notice);showList();loadRecords();pending();
    }
    /** Vrai pendant la lecture ou la saisie d'une fiche. */
    public boolean editing(){return editor.isVisible();}
    private void showList(){selected=null;rejectedId=null;Ui.show(list,true);Ui.show(editor,false);notice.setText("");}
    private void open(JsonNode row){notice.setText("");selected=row;rejectedId=null;render(row);}
    private void openMore(boolean open){Ui.show(more,open);Ui.show(moreToggle,!open&&!more.getChildren().isEmpty());}
    private void changed(){if(!building)dirty.run();}
    private String kind(){return kinds.get(type.getValue());}
    private JsonNode rows(){return snapshot.path(switch(kind()){case "PERSON"->"people";case "STRUCTURE"->"structures";case "MANDATE"->"mandates";case "YEAR"->"years";case "ACTIVITY"->"activities";case "collections"->"entries";default->"events";});}
    private String title(JsonNode r){var v=r.has("values")?r.path("values"):r;String text=v.path("name").asText(v.path("title").asText(v.path("responsibility").asText("Fiche")));return text;}
    private void loadRecords(){
        records.getChildren().clear();for(var r:rows())records.getChildren().add(Ui.row(null,title(r),about(r),status(r),status(r).equals("Brouillon"),()->open(r)));
        if(records.getChildren().isEmpty())records.getChildren().add(Ui.text(switch(kind()){case "liturgy"->"Aucune messe à préparer ce mois-ci.";case "collections"->"Aucun comptage ce mois-ci.";case "ACTIVITY"->"Aucune activité ce mois-ci.";default->"Aucune fiche pour le moment.";},"muted"));
    }
    /** Précision affichée sous le nom, dans la liste. */
    private String about(JsonNode row){
        var v=row.has("values")?row.path("values"):row;String start=v.path("startsOn").asText(""),end=v.path("endsOn").asText("");
        return switch(kind()){
            case "ACTIVITY"->(start.isBlank()?"Date à fixer":ScreenFormats.longDay(start))+(v.path("time").asText("").isBlank()?"":", "+ScreenFormats.hour(v.path("time").asText()))+(v.path("place").asText("").isBlank()?"":", "+v.path("place").asText());
            case "MANDATE"->reference("participantId",v.path("participantId"))+", "+reference("structureId",v.path("structureId"));case "YEAR"->"Du "+ScreenFormats.date(start)+" au "+ScreenFormats.date(end);
            case "PERSON"->switch(v.path("kind").asText()){case "PRIEST"->"Prêtre";case "GROUP"->"Groupe";default->"";};case "STRUCTURE"->v.path("active").asBoolean(true)?"":"N’est plus actif";
            case "collections"->ScreenFormats.date(v.path("collectedOn").asText())+(v.path("computedTotal").isNumber()?", "+ScreenFormats.money(v.path("computedTotal")):"");
            default->{var team=v.path("assignments").size();yield ScreenFormats.moment(v.path("startsAt").asText())+(v.path("place").asText("").isBlank()?"":", "+v.path("place").asText())+(team==0?", équipe à prévoir":", "+team+(team>1?" personnes":" personne"));}};
    }
    private String status(JsonNode row){
        var projected=domain.equals("collections")?CollectionSnapshot.rows(snapshot):domain.equals("liturgy")?LiturgySnapshot.rows(snapshot):JSON.createArrayNode();
        for(var r:projected)if(r.path("publicId").asText().equals(row.path("id").asText()))return r.path(domain.equals("collections")?"publication":"status").asText();
        return switch(row.path("values").path("state").asText("")){case "DRAFT"->"Brouillon";case "CONFIRMED"->"Confirmé";case "PUBLISHED"->"Publié";case "CANCELLED"->"Annulé";default->"";};
    }
    private boolean editable(JsonNode row){
        if(!writable)return false;if(row==null)return true;
        return switch(kind()){case "ACTIVITY"->Set.of("","DRAFT").contains(row.path("values").path("state").asText(""));case "collections"->!snapshot.path("closed").asBoolean()&&"DRAFT".equals(row.path("status").asText())&&!row.hasNonNull("reversalOf");case "liturgy"->"DRAFT".equals(row.path("status").asText())&&!"REMOVED".equals(row.path("sourceState").asText());default->true;};
    }
    private JsonNode node(Object value){return value==null?JSON.nullNode():JSON.valueToTree(value);}
    private static VBox named(String label,Node input,boolean required){var name=Ui.text((label+(required?"":" (facultatif)")).replace(") (",", "),"field-label");name.setLabelFor(input);if(input instanceof Region region)region.setMaxWidth(Double.MAX_VALUE);return new VBox(6,name,input);}
    private void text(String key,String label,JsonNode initial,boolean required){var input=new TextField(initial.path(key).asText(""));input.setId("pastoral-"+key);input.setMaxWidth(Double.MAX_VALUE);input.textProperty().addListener((o,a,b)->dirty.run());target.getChildren().add(named(label,input,required));values.put(key,()->{String v=input.getText().trim();if(required&&v.isBlank())throw new IllegalArgumentException("Complétez "+label+".");return v.isBlank()?JSON.nullNode():node(v);});}
    private void date(String key,String label,JsonNode initial,boolean required){var input=new DatePicker(initial.path(key).asText("").isBlank()?null:LocalDate.parse(initial.path(key).asText()));input.setMaxWidth(Double.MAX_VALUE);input.valueProperty().addListener((o,a,b)->dirty.run());target.getChildren().add(named(label,input,required));values.put(key,()->{if(required&&input.getValue()==null)throw new IllegalArgumentException("Complétez "+label+".");return node(input.getValue()==null?null:input.getValue().toString());});}
    private void choice(String key,String label,JsonNode initial,List<Choice> options,boolean required){var input=new ComboBox<Choice>();input.setId("pastoral-"+key);input.getItems().addAll(options);input.setMaxWidth(Double.MAX_VALUE);input.setPromptText("Choisir");for(var c:options)if(c.id().equals(initial.path(key).asText()))input.setValue(c);input.valueProperty().addListener((o,a,b)->dirty.run());target.getChildren().add(named(label,input,required));values.put(key,()->{if(required&&input.getValue()==null)throw new IllegalArgumentException("Choisissez "+label+".");return node(input.getValue()==null?null:input.getValue().id());});}
    /** Un code vide n’est pas proposé : le site seul crée ces types, le bureau les garde tels quels. */
    private List<Choice> options(String... pairs){var rows=new ArrayList<Choice>();for(int i=0;i<pairs.length;i+=2)if(!pairs[i].isEmpty())rows.add(new Choice(pairs[i],pairs[i+1]));return rows;}
    private List<Choice> refs(String field){var rows=new ArrayList<Choice>();for(var r:snapshot.path(field))rows.add(new Choice(r.path("id").asText(),title(r)));return rows;}
    private void render(JsonNode row){
        building=true;queued=false;fields.setDisable(false);submit.setDisable(!writable);values.clear();lines.clear();fields.getChildren().clear();lineBox.getChildren().clear();more.getChildren().clear();target=fields;openMore(false);
        Ui.show(list,false);Ui.show(editor,true);var initial=row==null?JSON.createObjectNode():row.has("values")?row.path("values"):row;title.setText(selected==null?domain.equals("collections")?"Nouveau comptage":"Nouvelle fiche":title(selected));boolean edits=selected==null?writable:editable(selected);Ui.show(submit,edits);
        if(!edits){fields.getChildren().addAll(Ui.text(readable(initial)),Ui.text(writable?"Cette fiche ne se modifie plus ici. Utilisez le site.":"Consultation seulement.","muted"));building=false;return;}
        switch(kind()){
            case "STRUCTURE"->{text("name","Nom du groupe",initial,true);choice("kind","Type",initial,options("CPP","CPP","CPAE","CPAE","COMMISSION","Commission","ASSOCIATION","Association","CHOIR","Chorale","MOVEMENT","Mouvement","FEDERATION","Fédération",initial.path("kind").asText().equals("PRAYER_GROUP")?"PRAYER_GROUP":"","Groupe de prière","OTHER","Autre"),true);var active=new CheckBox("Toujours actif");active.setSelected(!initial.has("active")||initial.path("active").asBoolean());active.setOnAction(e->dirty.run());fields.getChildren().add(active);values.put("active",()->node(active.isSelected()));choice("choirId","Si c’est une chorale, laquelle ?",initial,refs("choirs"),false);}
            case "PERSON"->{text("name","Nom complet",initial,true);choice("kind","Type",initial,options("PERSON","Personne","PRIEST","Prêtre","GROUP","Groupe"),true);values.put("email",JSON::nullNode);values.put("phone",JSON::nullNode);values.put("updateContacts",()->node(false));fields.getChildren().add(Ui.text("Le téléphone et l’e-mail se gèrent sur le site.","muted"));}
            case "MANDATE"->{choice("participantId","Personne ou groupe",initial,refs("people"),true);choice("structureId","Groupe",initial,refs("structures"),true);text("responsibility","Responsabilité",initial,true);date("startsOn","Début du mandat",initial,true);date("endsOn","Fin du mandat",initial,false);}
            case "YEAR"->{text("name","Nom de l’année pastorale",initial,true);date("startsOn","Début",initial,true);date("endsOn","Fin",initial,true);target=more;text("zone","Fuseau horaire",initial.has("zone")?initial:JSON.createObjectNode().put("zone","Africa/Lome"),true);}
            case "ACTIVITY"->{
                text("title","Titre",initial,true);date("startsOn","Jour",initial,false);text("time","Heure, par exemple 18:30",initial,false);text("place","Lieu",initial,true);choice("yearId","Année pastorale",initial,refs("years"),true);
                choice("frequency","Répétition",initial.has("frequency")?initial:JSON.createObjectNode().put("frequency","ONCE"),options("ONCE","Une seule fois","WEEKLY","Chaque semaine","MONTHLY_DATE","Même date chaque mois","FIRST_WEEKDAY","Premier jour choisi du mois","LAST_WEEKDAY","Dernier jour choisi du mois",initial.path("frequency").asText().equals("SECOND_WEEKDAY")?"SECOND_WEEKDAY":"","Deuxième jour choisi du mois",initial.path("frequency").asText().equals("THIRD_WEEKDAY")?"THIRD_WEEKDAY":"","Troisième jour choisi du mois"),true);
                var repeat=new VBox(16);fields.getChildren().add(repeat);target=repeat;choice("weekday","Jour de la semaine",initial,options("MONDAY","Lundi","TUESDAY","Mardi","WEDNESDAY","Mercredi","THURSDAY","Jeudi","FRIDAY","Vendredi","SATURDAY","Samedi","SUNDAY","Dimanche"),false);date("endsOn","Jusqu’au",initial,false);
                var frequency=(ComboBox<?>)fields.lookup("#pastoral-frequency");Runnable shown=()->Ui.show(repeat,frequency.getValue() instanceof Choice c&&!c.id().equals("ONCE")||initial.hasNonNull("endsOn"));frequency.valueProperty().addListener((o,a,b)->shown.run());shown.run();
                target=more;choice("structureId","Groupe organisateur",initial,refs("structures"),false);text("durationMinutes","Durée en minutes",initial.has("durationMinutes")?initial:JSON.createObjectNode().put("durationMinutes",60),true);values.put("state",()->node("DRAFT"));
                var celebrations=new ArrayList<Choice>();for(var c:snapshot.path("celebrations"))celebrations.add(new Choice(c.path("id").asText(),ScreenFormats.moment(c.path("startsAt").asText())+", "+c.path("title").asText()));choice("afterCelebrationId","Juste après une messe (sans heure fixe)",initial,celebrations,false);
            }
            case "collections"->{date("collectedOn","Date",initial,true);text("title","Nom, par exemple Quête du dimanche",initial,true);text("declaredTotal","Total compté en main (F CFA)",initial,false);fields.getChildren().add(lineBox);for(var line:initial.path("lines"))collectionLine(line);if(lines.isEmpty())collectionLine(JSON.createObjectNode());var add=new Button("Ajouter un montant");add.setOnAction(e->{collectionLine(JSON.createObjectNode());changed();});fields.getChildren().add(add);}
            default->{fields.getChildren().add(lineBox);for(var a:initial.path("assignments"))assignment(a);var add=new Button("Ajouter une personne");add.setOnAction(e->{assignment(JSON.createObjectNode());changed();});fields.getChildren().add(add);text("reason","Pourquoi ce changement ?",JSON.createObjectNode(),true);}
        }
        target=fields;if(!more.getChildren().isEmpty()){fields.getChildren().addAll(moreToggle,more);openMore(false);}building=false;
    }
    private void collectionLine(JsonNode initial){
        var category=new ComboBox<Choice>();for(var c:snapshot.path("categories"))if(c.path("active").asBoolean(true)||c.path("code").asText().equals(initial.path("categoryCode").asText()))category.getItems().add(new Choice(c.path("code").asText(),c.path("label").asText()));for(var c:category.getItems())if(c.id().equals(initial.path("categoryCode").asText()))category.setValue(c);
        var amount=new TextField(initial.path("amount").asText(""));var place=new TextField(initial.path("place").asText(""));var time=new TextField(initial.path("celebrationTime").asText(""));
        var remove=new Button("Retirer ce montant");remove.getStyleClass().addAll("link-button","danger-link");var box=new VBox(12,pair(named("Quête ou recette",category,true),named("Montant (F CFA)",amount,false)),pair(named("Lieu",place,true),named("Heure de la messe",time,false)),remove);box.getStyleClass().add("line-box");
        Supplier<ObjectNode> read=()->{if(category.getValue()==null||place.getText().isBlank())throw new IllegalArgumentException("Choisissez la quête et le lieu de chaque montant.");var v=JSON.createObjectNode().put("categoryCode",category.getValue().id()).put("place",place.getText().trim());v.set("amount",amount.getText().isBlank()?JSON.nullNode():node(whole(amount.getText())));v.set("celebrationTime",time.getText().isBlank()?JSON.nullNode():node(LocalTime.parse(time.getText()).toString()));v.set("eventId",initial.path("eventId").isMissingNode()?JSON.nullNode():initial.path("eventId"));return v;};
        lines.add(read);lineBox.getChildren().add(box);remove.setOnAction(e->{lines.remove(read);lineBox.getChildren().remove(box);changed();});for(var input:List.of(amount,place,time))input.textProperty().addListener((o,a,b)->dirty.run());category.valueProperty().addListener((o,a,b)->dirty.run());
    }
    private void assignment(JsonNode initial){
        var role=new ComboBox<Choice>();for(var r:snapshot.path("roles"))role.getItems().add(new Choice(r.path("code").asText(),r.path("label").asText()));var person=new ComboBox<Choice>();
        Runnable filter=()->{person.getItems().clear();if(role.getValue()==null)return;for(var p:snapshot.path("participants"))if(p.path("active").asBoolean()){boolean qualified=false;for(var code:p.path("serviceCodes"))if(code.asText().equals(role.getValue().id()))qualified=true;if(qualified)person.getItems().add(new Choice(p.path("id").asText(),p.path("name").asText()));}};
        role.setOnAction(e->{filter.run();changed();});for(var r:role.getItems())if(r.id().equals(initial.path("roleCode").asText()))role.setValue(r);filter.run();for(var p:person.getItems())if(p.id().equals(initial.path("participantId").asText()))person.setValue(p);person.setOnAction(e->dirty.run());
        var remove=new Button("Retirer cette personne");remove.getStyleClass().addAll("link-button","danger-link");var box=new VBox(12,pair(named("Service",role,true),named("Personne",person,true)),remove);box.getStyleClass().add("line-box");
        Supplier<ObjectNode> read=()->{if(role.getValue()==null||person.getValue()==null)throw new IllegalArgumentException("Choisissez le service et la personne de chaque ligne.");return JSON.createObjectNode().put("roleCode",role.getValue().id()).put("participantId",person.getValue().id());};lines.add(read);lineBox.getChildren().add(box);remove.setOnAction(e->{lines.remove(read);lineBox.getChildren().remove(box);changed();});
    }
    private static HBox pair(Region first,Region second){for(var part:List.of(first,second)){part.setMinWidth(0);part.setPrefWidth(200);HBox.setHgrow(part,Priority.ALWAYS);}return new HBox(12,first,second);}
    private long whole(String value){if(!value.matches("[0-9]{1,13}"))throw new IllegalArgumentException("Saisissez un montant entier positif ou nul.");long n=Long.parseLong(value);if(n>1_000_000_000_000L)throw new IllegalArgumentException("Montant trop élevé.");return n;}
    private void queue(){
        if(queued)return;
        try{var body=JSON.createObjectNode();for(var field:values.entrySet())body.set(field.getKey(),field.getValue().get());
            String id=selected==null?(domain.equals("pastoral")?UUID.randomUUID().toString():null):selected.path("id").asText();long version=selected==null?0:selected.path("version").asLong();
            if(domain.equals("pastoral")){
                if(selected==null&&Set.of("PERSON","STRUCTURE").contains(kind()))for(var row:rows())if(row.path("values").path("name").asText().strip().equalsIgnoreCase(body.path("name").asText().strip())){
                    var duplicate=new Alert(Alert.AlertType.CONFIRMATION,"Continuez seulement s’il s’agit d’une autre personne ou d’un autre groupe.",new ButtonType("Créer quand même",ButtonBar.ButtonData.OK_DONE),new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE));Ui.style(duplicate).setTitle("Nom déjà utilisé");duplicate.setHeaderText("Une fiche porte déjà ce nom");if(duplicate.showAndWait().map(ButtonType::getButtonData).orElse(ButtonBar.ButtonData.CANCEL_CLOSE)!=ButtonBar.ButtonData.OK_DONE)return;break;
                }
                if(kind().equals("ACTIVITY")){body.put("durationMinutes",Integer.parseInt(body.path("durationMinutes").asText()));if(body.path("time").isTextual())LocalTime.parse(body.path("time").asText());}
                var command=JSON.createObjectNode().put("kind",kind());command.set("values",body);body=command;
                if(selected!=null&&kind().equals("ACTIVITY")&&!"DRAFT".equals(selected.path("values").path("state").asText()))throw new IllegalArgumentException("Repassez d’abord cette activité en brouillon sur le site.");
            }else if(domain.equals("collections")){
                if(snapshot.path("closed").asBoolean()||(selected!=null&&(!"DRAFT".equals(selected.path("status").asText())||selected.hasNonNull("reversalOf"))))throw new IllegalArgumentException("Ce comptage ne se modifie plus ici. Utilisez le site.");
                body.set("declaredTotal",body.path("declaredTotal").isNull()?JSON.nullNode():node(whole(body.path("declaredTotal").asText())));var items=body.putArray("lines");for(var line:lines)items.add(line.get());if(items.isEmpty()||items.size()>100)throw new IllegalArgumentException("Ajoutez entre 1 et 100 montants.");
            }else{
                if(selected==null||!"DRAFT".equals(selected.path("status").asText())||"REMOVED".equals(selected.path("sourceState").asText()))throw new IllegalArgumentException("Cette équipe ne se modifie plus ici. Utilisez le site.");var items=body.putArray("assignments");for(var line:lines)items.add(line.get());
            }
            String target=id;long expected=version;String rejected=rejectedId;var payload=body;
            runner.run(()->service.queue(domain,target,expected,payload,rejected),result->{queued=true;submit.setDisable(true);fields.setDisable(true);showList();pending();notice.setText("C’est enregistré. L’envoi est automatique.");changed();});
        }catch(java.time.format.DateTimeParseException invalid){notice.setText("Vérifiez l’heure, par exemple 18:30.");}catch(NumberFormatException invalid){openMore(true);notice.setText("Vérifiez la durée, en minutes.");}catch(Exception ex){if(!more.getChildren().isEmpty()&&ex.getMessage()!=null&&(ex.getMessage().contains("Durée")||ex.getMessage().contains("Fuseau")))openMore(true);notice.setText(ex.getMessage()==null?"Vérifiez votre saisie.":ex.getMessage());}
    }
    private void pending(){
        try{journal.getChildren().clear();var entries=service.pending(domain);if(entries.isEmpty())return;journal.getChildren().add(Ui.text("En attente d’envoi","field-label"));
            for(var e:entries){
                String state=e.path("state").asText(),error=e.path("error").asText("");var line=Ui.text("Enregistré le "+ScreenFormats.date(e.path("createdAt").asText())+" : "+(switch(state){case "REJECTED"->"à corriger.";case "BLOCKED"->"envoi bloqué, droits à vérifier.";default->"l’envoi est automatique.";})+(error.isBlank()?"":" "+error));if(!state.equals("PENDING"))line.getStyleClass().add("attention");journal.getChildren().add(line);
                if(state.equals("REJECTED"))journal.getChildren().add(Ui.link("Comparer et corriger",()->compare(e)));
            }
        }catch(Exception ex){notice.setText(ex.getMessage());}
    }
    private void compare(JsonNode entry){
        var local=entry.path("payload");if(domain.equals("pastoral")){String k=local.path("values").path("kind").asText();kinds.forEach((name,code)->{if(code.equals(k))type.setValue(name);});}
        JsonNode server=null;for(var r:rows())if(r.path("id").asText().equals(local.path("entityId").asText()))server=r;
        if(server==null){notice.setText("Cette fiche n’est pas dans ce mois. Changez de mois, puis réessayez.");return;}
        var localValues=domain.equals("pastoral")?local.path("values").path("values"):local.path("values");var serverValues=server.has("values")?server.path("values"):server;
        var dialog=Ui.style(new Dialog<ButtonType>());dialog.setTitle("Deux versions");dialog.setResizable(true);dialog.getDialogPane().setPrefWidth(620);var content=new VBox(10,Ui.text("Cette fiche a été modifiée ailleurs entre-temps. Rien n’est envoyé avant votre prochain enregistrement."));
        var a=new TextArea(readable(localValues));var b=new TextArea(readable(serverValues));a.setEditable(false);b.setEditable(false);a.setWrapText(true);b.setWrapText(true);a.setPrefRowCount(7);b.setPrefRowCount(7);content.getChildren().addAll(Ui.text("Votre saisie","field-label"),a,Ui.text("Version déjà enregistrée","field-label"),b);dialog.getDialogPane().setContent(content);var resume=new ButtonType("Reprendre ma saisie",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(resume,new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE));dialog.setHeaderText("Reprendre votre saisie ?");
        if(dialog.showAndWait().orElse(null)==resume){selected=server;rejectedId=entry.path("id").asText();var reviewed=(ObjectNode)server.deepCopy();if(domain.equals("pastoral"))reviewed.set("values",localValues.deepCopy());else{reviewed=(ObjectNode)localValues.deepCopy();reviewed.set("id",server.path("id"));reviewed.set("version",server.path("version"));reviewed.set("status",server.path("status"));}render(reviewed);changed();}
    }
    private void wordPreview(){
        if(!Set.of("PERSON","STRUCTURE","ACTIVITY").contains(kind())){notice.setText("Choisissez d’abord Activités, Personnes ou Groupes.");return;}
        var chooser=new javafx.stage.FileChooser();chooser.setTitle("Choisir un document Word");chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Document Word","*.docx"));var file=chooser.showOpenDialog(getScene().getWindow());if(file==null)return;
        runner.run(()->service.preview(file.toPath()),rows->{
            var dialog=Ui.style(new Dialog<ButtonType>());dialog.setTitle("Reprendre un document Word");dialog.setHeaderText("Quel texte reprendre ?");dialog.setResizable(true);var list=new ListView<Choice>();
            for(var row:rows)for(var cell:row.path("cells"))if(!cell.asText().isBlank())list.getItems().add(new Choice(cell.asText(),cell.asText()));
            list.setPrefSize(640,380);dialog.getDialogPane().setContent(new VBox(10,Ui.text("Il remplira le nom d’une nouvelle fiche, que vous compléterez."),list));var take=new ButtonType("Reprendre ce texte",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(take,new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE));
            if(dialog.showAndWait().orElse(null)==take&&list.getSelectionModel().getSelectedItem()!=null){var proposed=JSON.createObjectNode();proposed.putObject("values").put(kind().equals("ACTIVITY")?"title":"name",list.getSelectionModel().getSelectedItem().id());selected=null;rejectedId=null;render(proposed);changed();notice.setText("Texte repris. Complétez la fiche avant de l’enregistrer.");}
        });
    }
    private void exportCsv(){
        var chooser=new javafx.stage.FileChooser();chooser.setTitle("Où garder la liste ?");chooser.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter("Tableur CSV","*.csv"));chooser.setInitialFileName("pastorale-"+domain+".csv");var file=chooser.showSaveDialog(getScene().getWindow());if(file==null)return;
        try{var output=new StringBuilder("\uFEFFNom;Début ou date;Fin;État;Lieu;Montant calculé XOF;Total physique XOF;Détail\r\n");
            for(var r:rows()){
                var v=r.has("values")?r.path("values"):r;var detail=new ArrayList<String>();
                if(domain.equals("collections"))for(var line:v.path("lines")){String category="Recette";for(var c:snapshot.path("categories"))if(c.path("code").equals(line.path("categoryCode")))category=c.path("label").asText();detail.add(category+" · "+line.path("place").asText()+" : "+(line.path("amount").isNumber()?line.path("amount").asText():"Non renseigné"));}
                if(domain.equals("liturgy"))for(var link:v.path("assignments")){String person="Intervenant",role="Service";for(var p:snapshot.path("participants"))if(p.path("id").equals(link.path("participantId")))person=p.path("name").asText();for(var p:snapshot.path("roles"))if(p.path("code").equals(link.path("roleCode")))role=p.path("label").asText();detail.add(role+" : "+person);}
                String state=switch(v.path("state").asText(v.path("status").asText(""))){case "DRAFT"->"Brouillon";case "CONFIRMED"->"Confirmé";case "PUBLISHED"->"Publié";case "SUBMITTED"->"À valider";case "VALIDATED"->"Validé";case "CANCELLED"->"Annulé";default->"";};
                var cells=List.of(title(r),v.path("startsOn").asText(v.path("collectedOn").asText(v.path("startsAt").asText(""))),v.path("endsOn").asText(v.path("endsAt").asText("")),state,v.path("place").asText(""),v.path("computedTotal").asText(""),v.path("declaredTotal").asText(""),String.join(" | ",detail));
                output.append(String.join(";",cells.stream().map(OfflineDomainPane::csv).toList())).append("\r\n");
            }
            java.nio.file.Files.writeString(file.toPath(),output.toString(),java.nio.charset.StandardCharsets.UTF_8);notice.setText("La liste est enregistrée, sans téléphone ni e-mail.");
        }catch(Exception ex){notice.setText("Impossible d’enregistrer cette liste ici. Choisissez un autre dossier.");}
    }
    static String csv(String text){String safe=text.matches("(?s)^\\s*[=+@-].*")?"'"+text:text;return "\""+safe.replace("\"","\"\"")+"\"";}
    private String reference(String field,JsonNode id){
        if(id.isNull()||id.isMissingNode()||id.asText().isBlank())return "Non renseigné";
        var pools=switch(field){case "participantId"->List.of("people","participants");case "structureId"->List.of("structures");case "yearId"->List.of("years");case "afterCelebrationId","eventId"->List.of("celebrations","events");default->List.<String>of();};
        for(var pool:pools)for(var row:snapshot.path(pool))if(row.path("id").asText().equals(id.asText()))return title(row);
        return "à vérifier";
    }
    private String readable(JsonNode object){
        var text=new StringBuilder();
        object.fields().forEachRemaining(e->{
            String key=e.getKey();var value=e.getValue();
            if(Set.of("operationId","entityId","id","version","createdBy","preparedBy","submittedBy","validatedBy","sourceHoraireId","sourceDate","sourceState","reversalOf","complete").contains(key))return;
            String label=switch(key){case "name"->"Nom";case "title"->"Titre";case "responsibility"->"Responsabilité";case "startsOn","collectedOn","startsAt"->"Début / date";case "endsOn","endsAt"->"Fin";case "place"->"Lieu";case "time"->"Heure";case "durationMinutes"->"Durée en minutes";case "frequency"->"Récurrence";case "declaredTotal"->"Total compté en main";case "computedTotal"->"Total";case "lines"->"Montants";case "assignments"->"Équipe";case "participantId"->"Personne";case "structureId"->"Groupe";case "yearId"->"Année pastorale";case "afterCelebrationId"->"Messe liée";case "reason"->"Motif";case "state","status"->"État";case "kind"->"Type";case "weekday"->"Jour de semaine";case "active"->"Actif";default->null;};
            if(label==null||value.isNull()||value.asText("x").isBlank())return;text.append(label).append(" : ");
            if(Set.of("participantId","structureId","yearId","afterCelebrationId").contains(key))text.append(reference(key,value));
            else if(key.equals("assignments"))for(var link:value){String role="Service";for(var r:snapshot.path("roles"))if(r.path("code").equals(link.path("roleCode")))role=r.path("label").asText();text.append("\n  ").append(role).append(" : ").append(reference("participantId",link.path("participantId")));}
            else if(key.equals("lines"))for(var line:value){String category="Recette";for(var c:snapshot.path("categories"))if(c.path("code").equals(line.path("categoryCode")))category=c.path("label").asText();text.append("\n  ").append(category).append(" · ").append(line.path("place").asText()).append(" : ").append(line.path("amount").isNumber()?line.path("amount").asText()+" F CFA":"Non renseigné");}
            else if(value.isNull())text.append("Non renseigné");
            else if(Set.of("startsAt","endsAt").contains(key))text.append(ScreenFormats.moment(value.asText()));
            else if(Set.of("startsOn","endsOn","collectedOn").contains(key))text.append(ScreenFormats.date(value.asText()));
            else if(value.isNumber()&&key.endsWith("Total"))text.append(ScreenFormats.money(value));
            else if(value.isBoolean())text.append(value.asBoolean()?"Oui":"Non");
            else text.append(switch(value.asText()){case "DRAFT"->"Brouillon";case "CONFIRMED"->"Confirmé";case "CANCELLED"->"Annulé";case "PUBLISHED"->"Publié";case "SUBMITTED"->"À valider";case "VALIDATED"->"Validé";case "ONCE"->"Une seule fois";case "WEEKLY"->"Chaque semaine";case "MONTHLY_DATE"->"Même date du mois";case "FIRST_WEEKDAY"->"Premier jour choisi du mois";case "LAST_WEEKDAY"->"Dernier jour choisi du mois";case "SECOND_WEEKDAY"->"Deuxième jour choisi du mois";case "THIRD_WEEKDAY"->"Troisième jour choisi du mois";case "PRAYER_GROUP"->"Groupe de prière";default->value.asText();});
            text.append('\n');
        });return text.toString();
    }
}
