package com.missanye.desktop.admin;

import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import com.missanye.desktop.admin.ParishModules.Module;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.desktop.service.OperationErrors;
import com.missanye.desktop.view.*;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.*;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.concurrent.Task;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static com.missanye.desktop.admin.ParishModules.*;

/** Rubriques de la paroisse : une liste, puis la fiche choisie. Rien n'est affiché sans permission ni enregistré sans confirmation du service. */
public final class AdministrationPane extends BorderPane implements AutoCloseable {
    private static final ObjectMapper JSON=new ObjectMapper();
    /** Rubriques qui portent leur propre liste, avec un brouillon possible sans connexion. */
    private static final Set<String> DOMAINS=Set.of("pastoral","collections","liturgy");
    private final ParishAdministration service;
    private final WorkbenchView view;
    private final Runnable changed,passwordChanged;
    private final BooleanSupplier active;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"parish-administration");t.setDaemon(true);return t;});
    private final ComboBox<Module> modules=new ComboBox<>();
    private final TableView<JsonNode> table=new TableView<>();
    private final TextField search=new TextField();
    private final ObservableList<JsonNode> rows=FXCollections.observableArrayList();
    private final Label hint=Ui.text("","muted"),editorTitle=Ui.text("","section-title"),message=Ui.text(""),dateLabel=Ui.text("","field-label");
    private final Map<Module,ToggleButton> sectionTabs=new LinkedHashMap<>();
    private final VBox form=new VBox(16),summary=new VBox(12),editor=new VBox(18),listing=new VBox(12);
    private final FlowPane extras=new FlowPane(8,8),figures=new FlowPane(36,12);
    private final VBox drawers=new VBox(18);
    private final HBox dateBar=new HBox(12),actions=new HBox(16);
    private final ListDetail page;
    private final Button save=new Button("Enregistrer"),fresh=new Button("Ajouter"),remove=new Button("Supprimer"),refresh=new Button("Actualiser");
    private final DatePicker date=new DatePicker(LocalDate.now(ZoneId.of("Africa/Lome")));
    private final Map<String,CheckBox> dayBoxes=new LinkedHashMap<>();
    private final Map<String,Supplier<JsonNode>> values=new LinkedHashMap<>();
    private JsonNode selected,data=JSON.nullNode(),types=JSON.createArrayNode(),daySlots=JSON.createArrayNode();
    private boolean filling,internal,dirty,busy,closed,changingDate,loaded,creating;
    private LocalDate loadedDate;
    private long generation;
    private String restoreSelection,afterLoad;
    private final com.missanye.desktop.service.DataRevision revisions=new com.missanye.desktop.service.DataRevision();
    private final javafx.animation.Timeline live=new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(10),e->pollChanges()));
    private boolean polling;
    private void pollChanges(){
        if(closed||busy||polling||!loaded||!service.online()||!active.getAsBoolean())return;
        polling=true;var task=new Task<com.missanye.desktop.service.DataRevision.Check>(){protected com.missanye.desktop.service.DataRevision.Check call()throws Exception{return service.revision(revisions);}};
        task.setOnSucceeded(e->{polling=false;if(closed||!active.getAsBoolean()||busy)return;var check=task.getValue();if(!check.changed())return;if(dirty){message.setText("Des données ont changé entre-temps. Enregistrez votre saisie, ou cliquez sur Actualiser.");return;}
            // Une fiche ouverte sans liste (vie pastorale, quêtes…) n'est pas refermée pendant sa lecture.
            if(reading()){message.setText("De nouvelles informations sont disponibles. Cliquez sur Actualiser.");return;}
            restoreSelection=selected==null?null:id(selected);boolean adding=creating;revisions.acknowledge(check);if(!adding)load();});
        task.setOnFailed(e->{polling=false;if(!closed&&!busy)message.setText("La mise à jour automatique est interrompue. "+OperationErrors.message(task.getException()));});worker.submit(task);
    }

    public AdministrationPane(ParishAdministration service,WorkbenchView view,BooleanSupplier active,Runnable changed,Runnable passwordChanged){this(service,view,active,changed,passwordChanged,List.of(),null);}
    /** @param section rubriques réunies par une entrée du menu ; vide, toutes les rubriques autorisées sont proposées. */
    public AdministrationPane(ParishAdministration service,WorkbenchView view,BooleanSupplier active,Runnable changed,Runnable passwordChanged,List<String> section,LocalDate day){
        this.service=service;this.view=view;this.active=active;this.changed=changed;this.passwordChanged=passwordChanged;if(day!=null)date.setValue(day);loadedDate=date.getValue();
        setId("parishAdministration");setMinSize(0,0);getStyleClass().add("administration-workspace");save.getStyleClass().add("primary-button");fresh.getStyleClass().add("secondary-button");remove.getStyleClass().addAll("link-button","danger-link");refresh.getStyleClass().add("link-button");table.getStyleClass().add("row-table");table.setId("administrationTable");
        for(var button:List.of(save,fresh,remove,refresh))button.setMinWidth(Region.USE_PREF_SIZE);
        modules.getItems().setAll(service.modules().stream().filter(m->section.isEmpty()||section.contains(m.id())).sorted(Comparator.comparingInt(m->section.indexOf(m.id()))).toList());modules.setId("administrationModule");
        var guide=new VBox(12,hint,dateBar);Region chooser=guide;
        if(section.isEmpty())chooser=modules;
        else if(modules.getItems().size()>1){
            var tabs=new FlowPane(8,8);for(var m:modules.getItems()){var tab=new ToggleButton(m.toString());tab.getStyleClass().addAll("pill","section-tab");tab.setOnAction(e->{modules.setValue(m);showSection();});sectionTabs.put(m,tab);tabs.getChildren().add(tab);}
            tabs.disableProperty().bind(modules.disableProperty());chooser=tabs;
        }
        chooser.setMinWidth(0);chooser.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(chooser,Priority.ALWAYS);var line=new HBox(16,chooser);if(section.isEmpty())line.getChildren().add(refresh);
        dateBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);dateLabel.setMinWidth(Region.USE_PREF_SIZE);dateBar.getChildren().addAll(dateLabel,date);date.setId("administrationDate");date.setEditable(false);date.setConverter(new javafx.util.StringConverter<>(){@Override public String toString(LocalDate day){return day==null?"":module()!=null&&DOMAINS.contains(module().id())?ScreenFormats.month(YearMonth.from(day)):ScreenFormats.longDay(day);}@Override public LocalDate fromString(String text){return date.getValue();}});date.setPrefWidth(280);date.valueProperty().addListener((o,a,b)->changeDate());
        var top=new VBox(12,line);if(chooser!=guide)top.getChildren().add(guide);if(chooser==guide)guide.visibleProperty().addListener((o,a,b)->Ui.show(top,b));setTop(top);BorderPane.setMargin(top,new javafx.geometry.Insets(0,0,14,0));
        var filtered=new FilteredList<>(rows);var sorted=new SortedList<>(filtered);sorted.comparatorProperty().bind(table.comparatorProperty());table.setItems(sorted);table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);table.setMinHeight(100);
        search.setPromptText("Chercher dans la liste");search.setId("administrationSearch");search.textProperty().addListener((o,a,b)->filtered.setPredicate(row->searchable(row).contains(b.strip().toLowerCase(Locale.FRANCE))));HBox.setHgrow(search,Priority.ALWAYS);
        message.setId("administrationMessage");save.setId("administrationSave");fresh.setId("administrationNew");remove.setId("administrationDelete");refresh.setId("administrationRefresh");
        // Une information efface l’erreur précédente ; problem() ajoute le style après le texte.
        message.textProperty().addListener((o,a,b)->{message.getStyleClass().remove("error-message");Ui.show(message,!b.isBlank());});Ui.show(message,false);setBottom(message);
        listing.getChildren().addAll(drawers,figures,new HBox(12,search,fresh),table);listing.setMinSize(0,0);VBox.setVgrow(table,Priority.ALWAYS);HBox.setHgrow(listing,Priority.ALWAYS);listing.getStyleClass().add("administration-list");
        editor.getStyleClass().add("administration-editor");editor.setMinWidth(0);form.setMaxWidth(560);editor.getChildren().addAll(editorTitle,summary,form,extras);
        var scroll=new ScrollPane(editor);scroll.setId("administrationFormScroll");scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);scroll.setMinSize(0,0);scroll.getStyleClass().add("plain-scroll");VBox.setVgrow(scroll,Priority.ALWAYS);
        actions.getStyleClass().add("administration-actions");actions.setAlignment(javafx.geometry.Pos.CENTER_LEFT);actions.getChildren().addAll(save,remove);
        var back=new Button("Retour à la liste");back.setId("administrationBack");back.getStyleClass().add("back-button");
        var detail=new VBox(8,back,scroll,actions);detail.setId("administrationDetail");detail.setMinHeight(0);var holder=new HBox(28,listing,detail);holder.setMinHeight(0);page=new ListDetail(holder,listing,detail,back,this::leaveForm);setCenter(holder);
        modules.valueProperty().addListener((o,old,value)->{if(internal)return;if(dirty&&!discard()){internal=true;modules.setValue(old);internal=false;showSection();return;}dirty=false;showSection();load();});
        table.getSelectionModel().selectedItemProperty().addListener((o,old,value)->{if(internal||value==null||value==selected)return;if(dirty&&!discard()){internal=true;if(old==null)table.getSelectionModel().clearSelection();else table.getSelectionModel().select(old);internal=false;return;}selected=value;creating=false;showForm();});
        refresh.setOnAction(e->{if(!dirty||discard()){dirty=false;load();}});fresh.setOnAction(e->{if(!dirty||discard()){selected=null;creating=true;unselect();showForm();}});
        save.setOnAction(e->save());remove.setOnAction(e->{if(selected!=null&&confirm("Supprimer « "+name(selected)+" » ?","Cette suppression est définitive.","Supprimer",true))execute(()->{service.remove(module(),selected);return JSON.nullNode();},r->{changed.run();dirty=false;afterLoad="C’est supprimé.";load();});});
        if(!modules.getItems().isEmpty())modules.setValue(modules.getItems().get(0));else message.setText("Votre compte ne donne pas accès à cette page.");buttons();live.setCycleCount(javafx.animation.Animation.INDEFINITE);live.play();
    }
    /** Placé dans l'en-tête de la page par la fenêtre principale. */
    public Button refreshButton(){return refresh;}
    /** Jour affiché dans « Intentions à lire », pour imprimer la même feuille ; sinon rien. */
    public LocalDate day(){return module()!=null&&module().id().equals("celebrations")?date.getValue():null;}
    private Module module(){return modules.getValue();}
    private static boolean alone(Module m){return m.singleton()||m.id().equals("programme")||DOMAINS.contains(m.id());}
    private boolean reading(){return module()!=null&&DOMAINS.contains(module().id())&&extras.getChildren().stream().anyMatch(n->n instanceof OfflineDomainPane domain&&domain.editing());}
    private static String id(JsonNode row){return row.path("publicId").asText(row.path("demandeDatePublicId").asText(""));}
    private String searchable(JsonNode row){var text=new StringBuilder();row.fields().forEachRemaining(e->{if(e.getValue().isValueNode()&&!e.getKey().toLowerCase().contains("password"))text.append(e.getValue().asText()).append(' ');});return text.toString().toLowerCase(Locale.FRANCE);}
    private void showSection(){sectionTabs.forEach((m,tab)->tab.setSelected(m==modules.getValue()));}
    private void unselect(){internal=true;table.getSelectionModel().clearSelection();internal=false;}
    private void leaveForm(){if(dirty&&!discard())return;dirty=false;selected=null;creating=false;unselect();showForm();}
    private void problem(String text){message.setText(text);if(!message.getStyleClass().contains("error-message"))message.getStyleClass().add("error-message");}
    private static String person(JsonNode row){return (row.path("prenom").asText("")+" "+row.path("nom").asText("")).strip();}
    private String name(JsonNode row){
        return switch(module().id()){
            case "schedules"->occasion(row)+", "+ScreenFormats.hour(row.path("heureCelebration").asText());case "team"->person(row);case "prices"->row.path("nomForfait").asText();case "invoices"->"Facture "+row.path("refFacture").asText();
            case "archives","payments"->ScreenFormats.faithful(row);case "cash","celebrations"->row.path("fidele").asText("Un(e) chrétien(ne)");case "transfers"->"Virement du "+ScreenFormats.date(row.path("createdAt").asText());default->row.path("libelle").asText(row.path("nom").asText("cette fiche"));};
    }
    private static String occasion(JsonNode row){String specific=row.path("dateSpecifique").asText("");return !specific.isBlank()?ScreenFormats.longDay(specific):row.path("jourSemaine").asText("").isBlank()?"Tous les jours":label(row.path("jourSemaine").asText());}
    private boolean confirm(String title,String text,String action,boolean danger){
        var accept=new ButtonType(action,ButtonBar.ButtonData.OK_DONE);var cancel=new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=view.decorate(new Alert(Alert.AlertType.CONFIRMATION,text,accept,cancel));dialog.setTitle("Confirmer");dialog.setHeaderText(title);
        var button=(Button)dialog.getDialogPane().lookupButton(accept);button.setMinWidth(Region.USE_PREF_SIZE);if(danger){button.getStyleClass().add("danger-button");button.setDefaultButton(false);((Button)dialog.getDialogPane().lookupButton(cancel)).setDefaultButton(true);}
        return dialog.showAndWait().orElse(cancel)==accept;
    }
    private boolean discard(){return confirm("Abandonner votre saisie ?","Ce que vous avez modifié sur cette page n’est pas enregistré.","Abandonner",true);}
    public boolean mayClose(){if(busy&&dirty){message.setText("Attendez la fin de l’enregistrement avant de quitter cette page.");return false;}if(dirty&&!discard())return false;dirty=false;return true;}
    private <T> void execute(Callable<T> action,Consumer<T> success){
        if(closed||busy||!active.getAsBoolean())return;busy=true;buttons();message.setText("Un instant…");long token=++generation;
        var task=new Task<T>(){protected T call()throws Exception{return action.call();}};
        task.setOnSucceeded(e->{if(closed||token!=generation||!active.getAsBoolean())return;busy=false;message.setText(service.online()||DOMAINS.contains(module().id())?"":"Sans connexion, vous pouvez consulter mais pas modifier.");success.accept(task.getValue());buttons();});
        task.setOnFailed(e->{if(closed||token!=generation||!active.getAsBoolean())return;busy=false;revisions.reset();problem(OperationErrors.message(task.getException()));buttons();});worker.submit(task);
    }
    private void load(){
        if(module()==null||busy)return;var chosen=module();LocalDate selectedDate=date.getValue();if(selectedDate==null){message.setText("Choisissez une date.");return;}
        loaded=false;selected=null;creating=false;data=JSON.nullNode();rows.clear();clearForm();figures.getChildren().clear();drawers.getChildren().clear();Ui.show(drawers,false);page.setAlone(alone(chosen));page.setOpen(false);
        hint.setText(switch(chosen.id()){case "collections"->"Comptez ici, même sans connexion. Le contrôle et la clôture du mois se font sur le site.";case "liturgy"->"Préparez ici les équipes. La publication se fait sur le site.";case "pastoral"->"Préparez ici vos fiches. La publication se fait sur le site.";case "programme"->"Changez les messes d’un seul jour, sans toucher aux horaires habituels.";case "account"->"Ce que les fidèles ont payé en ligne, à verser sur le compte de la paroisse.";case "parish"->"Ces informations figurent sur vos reçus.";case "archives"->"Demandes supprimées par l’équipe.";default->"";});Ui.show(hint,!hint.getText().isEmpty());
        String when=switch(chosen.id()){case "celebrations","programme"->"Jour";case "collections","liturgy","pastoral"->"Mois";default->"";};dateLabel.setText(when);date.getEditor().setText(date.getConverter().toString(selectedDate));Ui.show(dateBar,!when.isEmpty());Ui.show(dateBar.getParent(),hint.isVisible()||dateBar.isVisible());
        record Loaded(JsonNode data,JsonNode types,JsonNode slots){}
        execute(()->new Loaded(service.load(chosen,selectedDate),chosen.id().equals("prices")?service.types():JSON.createArrayNode(),chosen.id().equals("celebrations")?service.daySlots(selectedDate):JSON.createArrayNode()),loaded->{this.loaded=true;loadedDate=selectedDate;data=loaded.data();types=loaded.types();daySlots=loaded.slots();selected=null;rows.clear();
            if(data.isArray())data.forEach(rows::add);else if(chosen.id().equals("cash")&&data.path("encaissements").isArray())data.path("encaissements").forEach(rows::add);
            else if(data.path("content").isArray())data.path("content").forEach(rows::add);else if(!chosen.singleton()&&data.isObject())rows.add(data);
            columns(chosen);figures(chosen);CashDrawers.fill(drawers,data.path("caisse"),service,this::closeDrawer);if(!drawers.getChildren().isEmpty()){drawers.getChildren().add(Ui.text("Tous les paiements en espèces","section-title"));Ui.show(drawers,true);}if(chosen.singleton())selected=data;
            else if(restoreSelection!=null)for(var row:rows)if(!restoreSelection.isBlank()&&restoreSelection.equals(id(row))){selected=row;internal=true;table.getSelectionModel().select(row);internal=false;break;}
            restoreSelection=null;showForm();if(afterLoad!=null){message.setText(afterLoad);afterLoad=null;}
        });
    }
    /** L'argent encaissé sans connexion doit être transmis avant : sinon le total attendu serait faux. */
    private void closeDrawer(JsonNode drawer){
        try{
            int waiting=service.unsentCash(drawer);
            if(waiting>0){problem((waiting>1?waiting+" paiements en espèces ne sont pas encore envoyés.":"Un paiement en espèces n’est pas encore envoyé.")+" Ouvrez « Brouillons et envois », envoyez, puis revenez clôturer la caisse.");return;}
            var closed=CashDrawers.count(view,service,drawer,service.refusedCash(drawer));
            closed.ifPresent(done->{afterLoad="Caisse clôturée : "+ScreenFormats.money(done.path("compte"))+" à remettre au comptable.";changed.run();});load();
        }catch(Exception failure){problem(OperationErrors.message(failure));}
    }
    private void figures(Module chosen){
        if(chosen.id().equals("cash"))for(String key:List.of("totalDuJour","totalDuMois","total"))figure(key);
        Ui.show(figures,!figures.getChildren().isEmpty());
    }
    private void figure(String key){if(data.has(key))figures.getChildren().add(new VBox(2,Ui.text(fieldLabel(key),"muted"),Ui.text(ScreenFormats.money(data.path(key)),"amount")));}
    private void column(String title,double width,Function<JsonNode,String> text,javafx.util.Callback<TableColumn<JsonNode,String>,TableCell<JsonNode,String>> cell){
        var column=new TableColumn<JsonNode,String>(title);column.setCellValueFactory(c->new ReadOnlyStringWrapper(text.apply(c.getValue())));column.setCellFactory(cell);column.setPrefWidth(width);column.setMinWidth(Math.min(width,130));if(width<200)column.setMaxWidth(width+30);table.getColumns().add(column);
    }
    private void people(String title,Function<JsonNode,String> name,Function<JsonNode,String> detail){column(title,300,name,Ui.twoLines(detail));}
    private void state(String title,Function<JsonNode,String> text){column(title,130,text,Ui.status(value->Set.of("Masquée","Non proposé","Accès fermé","À payer","À accepter","Échouée").contains(value)));}
    private static String proposed(JsonNode row,String off){return row.path("isActive").asBoolean(true)?"":off;}
    /** Deux ou trois colonnes au plus : le reste se lit dans la fiche. */
    private void columns(Module chosen){
        table.getColumns().clear();table.getSortOrder().clear();
        table.setPlaceholder(Ui.text(switch(chosen.id()){case "celebrations"->"Aucune intention ce jour-là.";case "schedules"->"Aucun horaire. Ajoutez la première messe.";case "archives"->"Aucune demande archivée.";case "transfers"->service.allowed(chosen.write())?"Aucun virement demandé.":"Aucun virement demandé. Le comptable de la paroisse les demande.";case "cash","payments"->"Aucun paiement pour le moment.";case "invoices"->"Aucune facture pour le moment.";default->"La liste est vide pour le moment.";},"muted"));
        switch(chosen.id()){
            case "schedules"->{people("Messe",this::name,r->r.path("libelle").asText(""));state("",r->proposed(r,"Masquée"));}
            case "types"->{people("Demande",r->r.path("libelle").asText(),r->r.path("description").asText(""));state("",r->proposed(r,"Non proposé"));}
            case "prices"->{people("Tarif",r->r.path("nomForfait").asText(),r->label(r.path("natureForfait").asText(""))+(r.path("nombreCelebration").asInt(1)>1?", "+r.path("nombreCelebration").asInt()+" messes":"")+(r.path("isActive").asBoolean(true)?"":", non proposé"));money();}
            case "team"->{people("Nom",AdministrationPane::person,r->label(r.path("role").asText("")));state("",r->proposed(r,"Accès fermé"));}
            case "choirs"->{people("Chorale",r->r.path("nom").asText(),r->r.path("description").asText(""));state("",r->r.path("linkedAt").asText("").isBlank()||r.path("linkedAt").isNull()?"":"Reliée");}
            case "transfers"->{people("Demandé le",r->ScreenFormats.date(r.path("createdAt").asText()),r->r.path("motif").asText(""));money();state("État",r->label(r.path("statut").asText("")));}
            case "cash"->{people("Fidèle",r->r.path("fidele").asText("Un(e) chrétien(ne)"),r->ScreenFormats.date(r.path("dateEncaissement").asText()));money();}
            case "invoices"->{people("Facture",r->r.path("refFacture").asText(),r->ScreenFormats.date(r.path("dateEmission").asText()));money();state("État",r->label(r.path("statutPaiement").asText("")));}
            case "archives"->{people("Fidèle",ScreenFormats::faithful,r->r.path("codeSuivie").asText(""));column("Supprimée le",130,r->ScreenFormats.date(r.path("deletedAt").asText()),Ui.status(v->false));}
            case "payments"->{people("Fidèle",ScreenFormats::faithful,r->r.path("codeSuivie").asText(""));money();state("État",r->label(r.path("statutPaiement").asText("")));}
            case "celebrations"->{column("Heure",90,r->ScreenFormats.hour(r.path("heureCelebration").asText("")),Ui.status(v->false));people("Intention",r->r.path("intention").asText(""),r->r.path("fidele").asText("Un(e) chrétien(ne)"));state("",r->r.path("celebre").asBoolean()?"Célébrée":"");}
            default->{}
        }
        boolean large=rows.size()>8;Ui.show(search,large);if(!large)search.clear();
    }
    private void money(){
        column("Montant",130,r->ScreenFormats.money(r.has("montantForfait")?r.path("montantForfait"):r.path("montant")),Ui.status(v->false));
        table.getColumns().get(table.getColumns().size()-1).setComparator((a,b)->amount(a).compareTo(amount(b)));
    }
    private static java.math.BigInteger amount(Object text){String digits=String.valueOf(text).replaceAll("[^0-9]","");return digits.isEmpty()?java.math.BigInteger.ZERO:new java.math.BigInteger(digits);}
    private String fieldLabel(String key){return switch(key){case "createdAt","dateEmission","dateEncaissement"->"Date";case "montant"->"Montant";case "statut","statutPaiement"->"Paiement";case "codeSuivie","codeSuivieDemande"->"Code de suivi";case "encaisseurNom"->"Encaissé par";case "demandeParNom"->"Demandé par";case "referenceVirement"->"Référence du virement";case "refFacture"->"Facture";case "modePaiement","typePaiementLibelle"->"Payé par";case "soldeDisponible"->"Disponible";case "soldeEnAttente"->"En attente";case "total"->"Au total";case "totalDuJour"->"Aujourd’hui";case "totalDuMois"->"Ce mois-ci";case "telFidele"->"Téléphone";case "emailFidele"->"E-mail";case "intention"->"Intention";case "typeDemandeLibelle"->"Demande";case "forfaitNom"->"Tarif";case "statutDemande"->"État";case "statutValidation"->"Réponse";case "datePaiement"->"Payé le";case "deletedAt"->"Supprimée le";case "deletedByNom"->"Supprimée par";case "motif"->"Motif";case "montantCharge"->"Payé par le fidèle";case "montantFrais"->"Frais";case "montantFraisAgregateur"->"Frais de paiement";case "montantFraisPlateforme"->"Frais de service";case "montantNet"->"Reçu par la paroisse";case "provider"->"Service de paiement";case "idTransaction"->"Transaction";case "numeroPayeur"->"Numéro du payeur";default->"Information";};}
    private String format(String key,JsonNode value){if(value.isNull()||value.isMissingNode())return "";if(value.isBoolean())return value.asBoolean()?"Oui":"Non";if(key.toLowerCase().contains("montant")||key.startsWith("solde")||key.startsWith("total"))return ScreenFormats.money(value);String text=value.asText();if(key.startsWith("heure"))return ScreenFormats.hour(text);if(key.contains("At")||key.startsWith("date"))return ScreenFormats.date(text);return text.matches("[A-Z_]+")?label(text):text;}
    private void clearForm(){values.clear();dayBoxes.clear();form.getChildren().clear();summary.getChildren().clear();extras.getChildren().clear();}
    private void facts(JsonNode source,String... keys){var grid=new GridPane();for(String key:keys)if(source.hasNonNull(key))Ui.fact(grid,fieldLabel(key),format(key,source.get(key)));if(!grid.getChildren().isEmpty())summary.getChildren().add(grid);}
    private static VBox labelled(String name,Node node){var label=Ui.text(name.replace(") (",", "),"field-label");label.setLabelFor(node);if(node instanceof Region region)region.setMaxWidth(Double.MAX_VALUE);return new VBox(6,label,node);}
    private void showForm(){
        filling=true;dirty=false;clearForm();var chosen=module();JsonNode initial=selected==null?JSON.createObjectNode():selected;String kind=chosen.id();
        page.setOpen(alone(chosen)||selected!=null||creating);if(selected==null&&!creating&&!alone(chosen)){filling=false;buttons();return;}
        editorTitle.setText(alone(chosen)?"":selected!=null?name(selected):switch(kind){case "schedules"->"Nouvelle messe";case "types"->"Nouvelle demande proposée";case "prices"->"Nouveau tarif";case "choirs"->"Nouvelle chorale";case "team"->"Nouveau membre";case "transfers"->"Demander un virement";default->"Ajouter";});Ui.show(editorTitle,!editorTitle.getText().isEmpty());
        if(kind.equals("profile"))summary.getChildren().add(Ui.text(data.path("username").asText("")+(data.path("role").asText("").isBlank()?"":", "+label(data.path("role").asText(""))),"muted"));
        if(kind.equals("parish"))summary.getChildren().add(new VBox(2,Ui.text(data.path("nom").asText(""),"section-title"),Ui.text(data.path("adresse").asText(""),"muted")));
        if(kind.equals("account"))for(String key:List.of("soldeDisponible","soldeEnAttente"))if(data.has(key))summary.getChildren().add(new VBox(2,Ui.text(fieldLabel(key),"muted"),Ui.text(ScreenFormats.money(data.path(key)),"amount")));
        boolean member=kind.equals("team")&&selected!=null;
        if(member){var grid=new GridPane();for(var field:chosen.fields())if(List.of("username","email","telephone").contains(field.key()))Ui.fact(grid,field.label(),initial.path(field.key()).asText(""));summary.getChildren().add(grid);}
        for(var field:chosen.fields()){
            JsonNode value=initial.path(field.key());
            // La personne modifie elle-même son identité et son mot de passe dans « Mon profil ».
            if(member&&List.of("password","roleParoisse").contains(field.key())){values.put(field.key(),()->field.key().equals("roleParoisse")?JSON.getNodeFactory().textNode(value.asText("SECRETAIRE")):JSON.nullNode());continue;}
            if(member&&List.of("nom","prenom","username","email","telephone").contains(field.key())){values.put(field.key(),()->value);continue;}
            if(List.of("profile","parish").contains(kind)&&field.key().equals("email")){values.put("email",()->value.isMissingNode()?JSON.nullNode():value);form.getChildren().add(emailRow(kind,field.label(),initial));continue;}
            var node=control(field,value);node.setId("admin-"+field.key());
            form.getChildren().add(field.kind()==Kind.BOOLEAN?node:labelled(field.label()+(field.required()||node.isDisabled()||kind.equals("schedules")&&field.key().equals("jourSemaine")?"":" (facultatif)"),node));
        }
        if(kind.equals("prices")){
            var typeChoice=(ComboBox<?>)form.lookup("#admin-typeDemandePublicId");Runnable limitDays=()->{String typeId=values.get("typeDemandePublicId").get().asText("");var allowed=new LinkedHashSet<String>();for(var type:types)if(typeId.equals(type.path("publicId").asText()))type.path("joursCelebrationAutorises").forEach(day->allowed.add(day.asText()));dayBoxes.forEach((day,box)->{box.setDisable(!allowed.contains(day));if(!allowed.contains(day))box.setSelected(false);});if(dayBoxes.values().stream().noneMatch(CheckBox::isSelected))dayBoxes.forEach((day,box)->box.setSelected(allowed.contains(day)));};typeChoice.valueProperty().addListener((o,a,b)->limitDays.run());limitDays.run();
        }
        if(kind.equals("schedules")){
            // La messe unique et le tarif imposé ne concernent qu'une date précise.
            var once=(DatePicker)form.lookup("#admin-dateSpecifique");Runnable precise=()->{for(String key:List.of("uniqueSurParoisse","natureHonoraire")){var node=form.lookup("#admin-"+key);Ui.show(node instanceof CheckBox?node:node.getParent(),once.getValue()!=null);}};once.valueProperty().addListener((o,a,b)->precise.run());precise.run();
        }
        if(chosen.fields().isEmpty()&&selected!=null&&!alone(chosen)&&!kind.equals("celebrations"))facts(selected,"montant","statutPaiement","statutDemande","intention","typeDemandeLibelle","forfaitNom","telFidele","emailFidele","typePaiementLibelle","modePaiement","encaisseurNom","codeSuivie","codeSuivieDemande","refFacture","dateEmission","datePaiement","dateEncaissement","createdAt","deletedAt","deletedByNom");
        if(kind.equals("transfers")&&selected!=null){form.getChildren().clear();facts(selected,"montant","statut","demandeParNom","referenceVirement","motif","createdAt");}
        if(selected!=null&&selected.path("reglement").isObject()){summary.getChildren().add(Ui.text("Règlement","field-label"));facts(selected.path("reglement"),"datePaiement","statut","montantCharge","montantFrais","montantFraisAgregateur","montantFraisPlateforme","montantNet","provider","idTransaction","numeroPayeur");}
        if(DOMAINS.contains(kind)){
            try{
                var nativeWorkspace=service.pastoralWorkspace();var snapshot=nativeWorkspace.cached(kind,loadedDate);
                var nativePane=new OfflineDomainPane(nativeWorkspace,kind,snapshot,()->{dirty=true;},(action,success)->execute(action,result->{success.accept(result);if("PENDING".equals(result.path("state").asText())){dirty=false;changed.run();message.setText("C’est enregistré. L’envoi est automatique.");}}),()->{if(dirty&&!discard())return false;dirty=false;return true;});
                nativePane.setMinWidth(0);nativePane.prefWidthProperty().bind(javafx.beans.binding.Bindings.max(0,extras.widthProperty().subtract(4)));extras.setMinWidth(0);extras.getChildren().add(nativePane);
            }catch(Exception ex){extras.getChildren().add(Ui.text(OperationErrors.message(ex)));}
        }
        if(kind.equals("programme"))programme();
        if(kind.equals("celebrations")&&selected!=null){
            summary.getChildren().add(Ui.text(selected.path("intention").asText("")));facts(selected,"codeSuivie","telFidele");
            extra("Marquer comme célébrée",!selected.path("celebre").asBoolean()&&service.allowed("celebration:manage"),()->{if(confirm("Cette intention a été célébrée ?","Le fidèle le verra dans le suivi de sa demande.","Oui, célébrée",false))execute(()->service.markCelebrated(selected),r->{changed.run();afterLoad="C’est noté.";load();});},"primary-button");
            if(selected.path("celebre").asBoolean())summary.getChildren().add(Ui.text("Déjà célébrée.","muted"));
            if(selected.path("modifiable").asBoolean()&&service.allowed("celebration-schedule:manage")&&!daySlots.isEmpty()){
                record Slot(String id,String label){@Override public String toString(){return label;}}
                var choices=new ComboBox<Slot>();for(var slot:daySlots)choices.getItems().add(new Slot(slot.path("horairePublicId").asText(),ScreenFormats.hour(slot.path("heureCelebration").asText())+(slot.path("libelle").asText("").isBlank()?"":", "+slot.path("libelle").asText())));
                choices.getSelectionModel().selectFirst();form.getChildren().add(labelled("La lire à une autre messe",choices));
                var move=new Button("Changer de messe");move.getStyleClass().add("secondary-button");move.setDisable(!service.online());move.setOnAction(e->{if(choices.getValue()!=null&&confirm("Lire cette intention à "+choices.getValue().label()+" ?","La feuille d’intentions sera mise à jour.","Changer de messe",false))execute(()->service.moveCelebration(selected,choices.getValue().id()),r->{changed.run();afterLoad="L’intention a changé de messe.";load();});});form.getChildren().add(move);
            }
        }
        if(kind.equals("parish")){
            extra("Choisir le logo",service.allowed("parish-settings:manage"),()->{var chooser=new FileChooser();chooser.setTitle("Logo de la paroisse");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images PNG ou JPEG","*.png","*.jpg","*.jpeg"));var image=chooser.showOpenDialog(getScene().getWindow());if(image!=null)execute(()->service.logo(image.toPath()),r->{changed.run();afterLoad="Le logo est enregistré.";load();});},"secondary-button");
            extra("Voir un reçu modèle",service.allowed("parish:read"),()->{var chooser=new FileChooser();chooser.setTitle("Où garder le reçu modèle ?");chooser.setInitialFileName("recu-modele.pdf");var file=chooser.showSaveDialog(getScene().getWindow());if(file!=null)execute(()->{com.missanye.desktop.service.ReceiptExporter.write(file.toPath(),service.sampleReceipt());return true;},r->message.setText("Le reçu modèle est enregistré."));},"secondary-button");
            extra("Retirer le logo",service.allowed("parish-settings:manage"),()->{if(confirm("Retirer le logo ?","Vos reçus n’auront plus d’image.","Retirer le logo",true))execute(()->service.logo(null),r->{changed.run();afterLoad="Le logo est retiré.";load();});},"link-button");
        }
        if(kind.equals("choirs"))extra("Relier à Chorale Management",selected!=null&&service.allowed("choir:invite"),()->execute(()->service.invite(selected),this::invitation),"secondary-button");
        filling=false;buttons();
    }
    private VBox emailRow(String kind,String title,JsonNode source){
        String email=source.path("email").asText("");boolean own=!email.isBlank()&&!email.endsWith("@missanye.com"),sure=source.path("emailVerified").asBoolean();
        var change=new Button(!own?"Ajouter une adresse":sure?"Changer d’adresse":"Confirmer ou changer");change.setId("changeEmail");change.getStyleClass().add("link-button");change.setDisable(!service.online());
        change.setOnAction(e->{if(!dirty||discard())EmailDialog.show(view,service,kind,own&&!sure?email:"").ifPresent(saved->{dirty=false;changed.run();afterLoad="Votre adresse est confirmée.";load();});});
        var line=new HBox(16,Ui.text(own?email+(sure?"":", pas encore confirmée"):"Aucune adresse"),change);line.setAlignment(javafx.geometry.Pos.CENTER_LEFT);return new VBox(2,Ui.text(title,"field-label"),line);
    }
    private void invitation(JsonNode answer){
        String token=answer.path("token").asText("");var dialog=view.decorate(new Dialog<Void>(),520);dialog.setTitle("Invitation de la chorale");dialog.setHeaderText("Invitation à transmettre");dialog.getDialogPane().getButtonTypes().add(new ButtonType("Fermer",ButtonBar.ButtonData.CANCEL_CLOSE));
        var text=new TextField(token);text.setEditable(false);var copy=new Button("Copier l’invitation");copy.getStyleClass().add("primary-button");copy.setOnAction(e->{var content=new javafx.scene.input.ClipboardContent();content.putString(token);javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);copy.setText("Copiée");});
        dialog.getDialogPane().setContent(new VBox(12,Ui.text("Envoyez ce code au responsable de la chorale. Il l’écrit dans Chorale Management, page « Informations de la chorale ». Le code est valable jusqu’au "+ScreenFormats.date(answer.path("expiresAt").asText(""))+"."),text,copy));dialog.showAndWait();
    }
    private void extra(String title,boolean allowed,Runnable action,String style){if(!allowed)return;var button=new Button(title);button.getStyleClass().add(style);button.setDisable(!service.online());button.setOnAction(e->action.run());extras.getChildren().add(button);}
    private Node control(Field field,JsonNode initial){
        switch(field.kind()){
            case BANK->{var bank=new ComboBox<String>();bank.setEditable(true);bank.setMaxWidth(Double.MAX_VALUE);bank.getItems().addAll(field.options());bank.setValue(initial.asText(""));bank.getEditor().textProperty().addListener((o,a,b)->changedField());values.put(field.key(),()->JSON.getNodeFactory().textNode(bank.getEditor().getText().strip()));return bank;}
            case BOOLEAN->{var box=new CheckBox(field.label());box.setWrapText(true);box.setSelected(initial.isMissingNode()?field.key().equals("isActive"):initial.asBoolean());box.selectedProperty().addListener((o,a,b)->changedField());values.put(field.key(),()->JSON.getNodeFactory().booleanNode(box.isSelected()));return box;}
            case DATE->{var picker=new DatePicker();if(!initial.asText("").isBlank())try{picker.setValue(LocalDate.parse(initial.asText()));}catch(Exception ignored){}picker.valueProperty().addListener((o,a,b)->changedField());picker.getEditor().textProperty().addListener((o,a,b)->changedField());values.put(field.key(),()->{String text=picker.getEditor().getText();if(text==null||text.isBlank())return JSON.nullNode();try{return JSON.getNodeFactory().textNode(picker.getConverter().fromString(text).toString());}catch(Exception invalid){throw new IllegalArgumentException("Vérifiez la date : "+field.label());}});return picker;}
            case DAYS->{var pane=new FlowPane(8,8);var boxes=new LinkedHashMap<String,CheckBox>();for(String day:DAYS){var box=new CheckBox(label(day));for(var d:initial)if(day.equals(d.asText()))box.setSelected(true);box.selectedProperty().addListener((o,a,b)->changedField());boxes.put(day,box);dayBoxes.put(day,box);pane.getChildren().add(box);}values.put(field.key(),()->{var result=JSON.createArrayNode();boxes.forEach((day,box)->{if(box.isSelected())result.add(day);});return result;});return pane;}
            case CHOICE,TYPE->{record Choice(String id,String label){@Override public String toString(){return label;}}var combo=new ComboBox<Choice>();combo.setMaxWidth(Double.MAX_VALUE);if(!field.required())combo.getItems().add(new Choice("","—"));if(field.kind()==Kind.TYPE){for(var type:types)combo.getItems().add(new Choice(type.path("publicId").asText(),type.path("libelle").asText()));}else for(String option:field.options())combo.getItems().add(new Choice(option,label(option)));for(var choice:combo.getItems())if(choice.id().equals(initial.asText("")))combo.setValue(choice);if(combo.getValue()==null&&!combo.getItems().isEmpty())combo.getSelectionModel().selectFirst();combo.valueProperty().addListener((o,a,b)->changedField());values.put(field.key(),()->combo.getValue()==null||combo.getValue().id().isBlank()?JSON.nullNode():JSON.getNodeFactory().textNode(combo.getValue().id()));return combo;}
            default->{TextInputControl input=field.kind()==Kind.MULTILINE?new TextArea():field.kind()==Kind.PASSWORD?new PasswordField():new TextField();if(input instanceof TextArea area){area.setPrefRowCount(3);area.setWrapText(true);}input.setText(field.kind()==Kind.PASSWORD?"":field.kind()==Kind.TIME?ScreenFormats.time(initial.asText("")):initial.asText(""));if(field.kind()==Kind.TIME)input.setPromptText("06:30");if(initial.isMissingNode()&&field.key().equals("delaiMinimumHeures"))input.setText("24");if(initial.isMissingNode()&&field.key().equals("nombreCelebration"))input.setText("1");input.textProperty().addListener((o,a,b)->changedField());values.put(field.key(),()->parse(field,input.getText()));return input;}
        }
    }
    private JsonNode parse(Field field,String raw){String text=raw.strip();if(text.isBlank()){if(field.required())throw new IllegalArgumentException("Renseignez : "+field.label());return JSON.nullNode();}try{return switch(field.kind()){case INTEGER->JSON.getNodeFactory().numberNode(Integer.parseInt(text));case MONEY->JSON.getNodeFactory().numberNode(new java.math.BigDecimal(text.replace(',','.')));case TIME->JSON.getNodeFactory().textNode(LocalTime.parse(text).toString());default->JSON.getNodeFactory().textNode(text);};}catch(Exception invalid){throw new IllegalArgumentException("À vérifier : "+field.label());}}
    private void changedField(){if(!filling)dirty=true;}
    private void save(){
        try{var body=JSON.createObjectNode();values.forEach((key,get)->body.set(key,get.get()));for(var field:module().fields())if(field.required()&&(body.path(field.key()).isNull()||(body.path(field.key()).isArray()&&body.path(field.key()).isEmpty())))throw new IllegalArgumentException("Renseignez : "+field.label());var chosen=module();var target=selected;
            if(chosen.id().equals("transfers")&&!confirm("Demander un virement de "+ScreenFormats.money(body.path("montant"))+" ?","Il sera versé sur le compte bancaire de la paroisse.","Demander le virement",false))return;
            execute(()->service.save(chosen,body,target),r->{dirty=false;changed.run();if(chosen.id().equals("password")){clearForm();showForm();message.setText("C’est enregistré.");passwordChanged.run();}else{afterLoad="C’est enregistré.";load();}});
        }catch(Exception invalid){problem(invalid.getMessage());}
    }
    private void buttons(){
        var m=module();boolean allowed=m!=null&&m.write()!=null&&service.allowed(m.write()),write=allowed&&service.online(),known=m!=null&&(m.singleton()||selected!=null);
        Ui.show(save,m!=null&&allowed&&!m.fields().isEmpty()&&!(selected!=null&&!m.singleton()&&m.updatePath()==null));save.setDisable(busy||!loaded||!write||!(known||creating));
        save.setText(m!=null&&m.id().equals("transfers")?"Demander le virement":m!=null&&m.id().equals("password")?"Changer le mot de passe":"Enregistrer");
        fresh.setText(m!=null&&m.id().equals("transfers")?"Demander un virement":"Ajouter");Ui.show(fresh,m!=null&&allowed&&!m.singleton()&&m.createPath()!=null);fresh.setDisable(busy||!loaded||!write);Ui.show(remove,m!=null&&allowed&&m.removable()&&selected!=null);remove.setDisable(busy||!write||selected==null);
        Ui.show(actions,save.isVisible()||remove.isVisible());modules.setDisable(busy);refresh.setDisable(busy);date.setDisable(busy);form.setDisable(busy||!loaded||!write);extras.setDisable(busy);summary.setDisable(busy);
    }
    private void changeDate(){
        if(changingDate||date.getValue()==null&&loadedDate==null||Objects.equals(date.getValue(),loadedDate))return;
        if(busy||date.getValue()==null||(dirty&&!discard())){changingDate=true;date.setValue(loadedDate);changingDate=false;return;}
        dirty=false;load();
    }
    private void programme(){
        JsonNode day=data.isArray()?data.path(0):data;var slots=new VBox(10);var inputs=new ArrayList<Supplier<ObjectNode>>();boolean manage=service.allowed("schedule:manage");summary.getChildren().add(Ui.text(ScreenFormats.longDay(date.getValue()),"section-title"));
        Consumer<JsonNode> add=row->{
            var hour=new TextField(ScreenFormats.time(row.path("heureCelebration").asText("06:30")));hour.setPromptText("06:30");hour.setPrefWidth(90);hour.setMinWidth(90);var label=new TextField(row.path("libelle").asText(""));label.setPromptText("Nom de la messe");HBox.setHgrow(label,Priority.ALWAYS);
            var nature=new ComboBox<String>();nature.getItems().addAll("NORMALE","DOMINICALE","SPECIALE");nature.setMinWidth(150);nature.setConverter(new javafx.util.StringConverter<>(){@Override public String toString(String value){return value==null?"":ParishModules.label(value);}@Override public String fromString(String value){return value;}});nature.setValue(row.path("natureHonoraire").asText(date.getValue().getDayOfWeek()==DayOfWeek.SUNDAY?"DOMINICALE":"NORMALE"));
            var line=new HBox(10,hour,label,nature);line.setAlignment(javafx.geometry.Pos.CENTER_LEFT);line.setMaxWidth(700);
            Supplier<ObjectNode> value=()->JSON.createObjectNode().put("heureCelebration",LocalTime.parse(hour.getText()).toString()).put("libelle",label.getText()).put("natureHonoraire",nature.getValue()).put("horairePublicId",row.path("horairePublicId").isTextual()?row.path("horairePublicId").asText():null);
            var delete=Ui.link("Retirer",()->{slots.getChildren().remove(line);inputs.remove(value);dirty=true;});delete.setMinWidth(Region.USE_PREF_SIZE);if(manage)line.getChildren().add(delete);line.setDisable(!manage);
            inputs.add(value);slots.getChildren().add(line);hour.textProperty().addListener((o,a,b)->changedField());label.textProperty().addListener((o,a,b)->changedField());nature.valueProperty().addListener((o,a,b)->changedField());};
        for(var slot:day.path("creneaux"))add.accept(slot);summary.getChildren().add(slots);if(inputs.isEmpty())summary.getChildren().add(Ui.text("Aucune messe ce jour-là.","muted"));
        extra("Enregistrer cette journée",manage,()->{try{var body=JSON.createArrayNode();inputs.forEach(i->body.add(i.get()));if(body.isEmpty())throw new IllegalArgumentException();execute(()->service.programme(date.getValue(),body,false),r->{dirty=false;changed.run();afterLoad="Les messes de ce jour sont enregistrées.";load();});}catch(Exception invalid){problem("Vérifiez les heures (par exemple 06:30) et prévoyez au moins une messe.");}},"primary-button");
        extra("Ajouter une messe",manage,()->{if(inputs.size()<20){add.accept(JSON.createObjectNode());dirty=true;}},"secondary-button");
        extra("Revenir aux horaires habituels",manage,()->{if(confirm("Revenir aux horaires habituels ?","Les messes particulières de ce jour seront supprimées.","Revenir aux horaires habituels",true))execute(()->service.programme(date.getValue(),JSON.createArrayNode(),true),r->{dirty=false;changed.run();afterLoad="Ce jour suit de nouveau les horaires habituels.";load();});},"link-button");
    }
    @Override public void close(){closed=true;live.stop();generation++;worker.shutdownNow();}
}
