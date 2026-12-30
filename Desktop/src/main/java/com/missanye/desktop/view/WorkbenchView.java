package com.missanye.desktop.view;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.missanye.desktop.model.CelebrationPlanner;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.desktop.model.WorkspaceModels.*;
import com.missanye.desktop.service.IntentionSheet;
import java.io.IOException;
import java.time.*;
import java.util.*;
import java.util.function.*;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.*;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.fxml.FXMLLoader;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;

/** Charge les écrans et gère leur présentation. Les actions métier sont branchées par WorkbenchController. */
public final class WorkbenchView {
    static{Ui.loadFonts();}
    /** Ordre des pages dans la fenêtre principale. */
    public static final int REQUEST=0,DEMANDS=1,ACTIVITY=2,HOME=3,SECTION=4;
    public static final String TO_DO="À traiter",UPCOMING="À venir",ALL="Toutes",ALL_SENDS="Tout",DRAFTS="Brouillons",WAITING="En attente",TO_FIX="À corriger";
    private static final Map<String,List<String>> GROUPS=new LinkedHashMap<>();
    static{
        GROUPS.put("groupAccounts",List.of("navTreasury","navCollections","navInvoices"));GROUPS.put("groupLife",List.of("navLiturgy","navPastoral","navChoirs"));
        GROUPS.put("groupSettings",List.of("navCalendar","navCatalog","navReceipt","navTeam","navArchives","settings"));
    }
    /** Débuts de phrase proposés aussi sur le site. */
    private static final String[][] IDEAS={{"Repos de l’âme","Pour le repos de l’âme de "},{"Action de grâce","Action de grâce pour "},{"Guérison","Pour la guérison de "},{"Protection","Pour la protection de "},{"Anniversaire","Action de grâce pour l’anniversaire de "}};
    private static final ZoneId PLACE=ZoneId.of("Africa/Lome");

    public final BorderPane root;
    public final TextArea intention;
    public final TextField demandSearch, username, surname, firstname, phone, email, courier, customTime;
    public final PasswordField password, localPassword;
    public final Button settings,printIntention,forgotPassword;
    public final MenuButton copyActions;
    public final MenuItem copyCode,copyPhone,copyDetails;
    public final Button finalizeRequest, configureServer, returnToDraft, retry, login, offline, lock, configureSlots, save, fresh, edit, queue, archive, sync, refresh, cash, receipt, checkout, reconcile, correct, validate, remove;
    public final Label serverEnvironment, loginStatus, offlineAvailability, session, status, slotsSummary, price, detail, queueDetail;
    public final ComboBox<Choice> parish, type, plan, schedule, payment;
    public final DatePicker date, additionalDate;
    public final MonthPicker calendar;
    public final ListView<LocalDate> extraDates;
    public final Button addDate,removeDate;
    public final CheckBox auto;
    public final TitledPane offlinePane;
    public final TableView<Row> demands, outbox;
    public final PillBar demandFilter,queueFilter;
    public final ObservableList<Row> demandRows=FXCollections.observableArrayList(), activityRows=FXCollections.observableArrayList();
    public final ProgressIndicator busyIndicator;
    public final TabPane tabs;
    public final VBox workspace;
    private final Map<String,Object> namespace=new HashMap<>();
    private final Region connection,workspaceContainer,sidebarContainer;
    private final StackPane lockedPane=new StackPane();
    private final CelebrationPlanner planner=new CelebrationPlanner();
    private final Set<String> refused=new HashSet<>();
    private ListDetail demandPage,activityPage;
    private JsonNode catalogue=JsonNodeFactory.instance.objectNode();
    private String section="",kept="";
    private LocalDate massDay=LocalDate.now(PLACE);
    private BooleanSupplier leave=()->true;
    private Consumer<LocalDate> massAction=day->{};
    private boolean workspaceOpen;
    private final javafx.beans.property.ReadOnlyBooleanWrapper opened=new javafx.beans.property.ReadOnlyBooleanWrapper(false);
    public javafx.beans.property.ReadOnlyBooleanProperty workspaceOpenProperty(){return opened.getReadOnlyProperty();}
    private int openDialogs;
    public boolean hasOpenDialog(){return openDialogs>0;}

    public WorkbenchView() {
        try {
            root=(BorderPane)load("workbench.fxml");workspaceContainer=(Region)root.getCenter();sidebarContainer=(Region)root.getLeft();
            var form=(Region)load("login-form.fxml");var holder=new StackPane(form);holder.getStyleClass().add("login-surface");
            var scroll=new ScrollPane(holder);scroll.setFitToWidth(true);scroll.setFitToHeight(true);scroll.getStyleClass().add("plain-scroll");connection=scroll;lockedPane.getStyleClass().add("login-surface");
            tabs=ref("tabs",TabPane.class);var pages=List.of("request-form.fxml","demands.fxml","outbox.fxml","overview.fxml");
            for(int i=0;i<pages.size();i++)tabs.getTabs().get(i).setContent(load(pages.get(i)));
            settings=button("settings");forgotPassword=button("forgotPassword");printIntention=button("printIntention");
            copyActions=ref("copyActions",MenuButton.class);copyCode=ref("copyCode",MenuItem.class);copyPhone=ref("copyPhone",MenuItem.class);copyDetails=ref("copyDetails",MenuItem.class);
            demandSearch=field("demandSearch");username=field("username");surname=field("surname");firstname=field("firstname");phone=field("phone");email=field("email");courier=field("courier");customTime=field("customTime");
            extraDates=ref("extraDates",ListView.class);additionalDate=ref("additionalDate",DatePicker.class);addDate=button("addDate");removeDate=button("removeDate");
            password=ref("password",PasswordField.class);localPassword=ref("localPassword",PasswordField.class);
            login=button("login");offline=button("offline");lock=button("lock");configureSlots=button("configureSlots");save=button("save");fresh=button("fresh");edit=button("edit");queue=button("queue");archive=button("archive");retry=button("retry");returnToDraft=button("returnToDraft");
            sync=button("sync");refresh=button("refresh");cash=button("cash");receipt=button("receipt");checkout=button("checkout");reconcile=button("reconcile");correct=button("correct");validate=button("validate");remove=button("remove");
            finalizeRequest=button("finalizeRequest");configureServer=button("configureServer");offlinePane=ref("offlinePane",TitledPane.class);offlineAvailability=label("offlineAvailability");
            session=label("session");status=label("status");slotsSummary=label("slotsSummary");price=label("price");detail=label("detail");queueDetail=label("queueDetail");
            parish=choices("parish");type=choices("type");plan=choices("plan");schedule=choices("schedule");payment=choices("payment");
            date=ref("date",DatePicker.class);auto=ref("auto",CheckBox.class);demands=ref("demands",TableView.class);outbox=ref("outbox",TableView.class);workspace=ref("workspace",VBox.class);
            demandFilter=ref("demandFilter",PillBar.class);queueFilter=ref("queueFilter",PillBar.class);intention=ref("intention",TextArea.class);busyIndicator=ref("busyIndicator",ProgressIndicator.class);
            // Le jour se choisit dans le calendrier ouvert ; ce champ, non affiché, garde aussi le texte des anciens brouillons.
            date.valueProperty().addListener((o,a,b)->date.getEditor().setText(b==null?"":date.getConverter().toString(b)));date.setValue(LocalDate.now().plusDays(2));additionalDate.setValue(date.getValue().plusDays(1));
            calendar=new MonthPicker(date.valueProperty());ref("calendarHolder",VBox.class).getChildren().add(calendar);
            extraDates.setCellFactory(list->new ListCell<>(){@Override protected void updateItem(LocalDate day,boolean empty){super.updateItem(day,empty);setText(empty||day==null?null:ScreenFormats.longDay(day));}});
            configureTables();configureNavigation();configureHome();configureForm();configureShortcuts();
            loginStatus=label("loginStatus");serverEnvironment=label("serverEnvironment");loginStatus.textProperty().bind(status.textProperty());
            root.setLeft(null);lockedPane.getChildren().add(connection);root.setCenter(lockedPane);
        } catch(IOException e) {
            throw new IllegalStateException("Impossible de charger les écrans de l'application.",e);
        }
    }
    public void showPreparation(String parish){
        try{var loader=new FXMLLoader(getClass().getResource("preparation.fxml"));Parent content=loader.load();((Label)loader.getNamespace().get("preparationParish")).setText(parish);lockedPane.getChildren().setAll(content);}
        catch(IOException e){throw new IllegalStateException("Impossible d'afficher la préparation du poste.",e);}
    }
    public void showLogin(){if(!workspaceOpen)lockedPane.getChildren().setAll(connection);}
    public void setWorkspaceOpen(boolean open) {
        if(open==workspaceOpen)return;
        workspaceOpen=open;
        if(open) {
            lockedPane.getChildren().clear();root.setCenter(workspaceContainer);root.setLeft(sidebarContainer);massDay=LocalDate.now(PLACE);demandFilter.setValue(TO_DO);tabs.getSelectionModel().select(HOME);refreshHome();
        } else {
            root.setLeft(null);root.setCenter(lockedPane);lockedPane.getChildren().setAll(connection);
        }
        opened.set(open);
    }

    // ----- Messages -----
    public void error(String message){
        status.setText(message==null?"Cette action n’a pas pu être terminée.":message);for(var label:List.of(status,loginStatus))if(!label.getStyleClass().contains("error-message"))label.getStyleClass().add("error-message");
        boolean form=workspaceOpen&&tabs.getSelectionModel().getSelectedIndex()==REQUEST;label("formError").setText(status.getText());showAction("formError",form);clearProblems();if(form)focusProblem(message);
    }
    public void clearError(){status.getStyleClass().remove("error-message");loginStatus.getStyleClass().remove("error-message");showAction("formError",false);}
    /** Une seule paroisse par poste : son nom reste sous le logo. */
    public void parishIdentity(String name){label("headerParish").setText(name);showAction("toolbar",false);}

    // ----- Menu et pages -----
    /** Vérifie, avant de quitter une rubrique, qu'aucune saisie ne sera perdue. */
    public void onLeave(BooleanSupplier check){leave=check;}
    public void onMass(Consumer<LocalDate> action){massAction=action;}
    public void navigate(int page){if(tabs.getSelectionModel().getSelectedIndex()!=page&&leave.getAsBoolean())tabs.getSelectionModel().select(page);}
    /** Ouvre une rubrique de la paroisse à la place de la page courante. */
    public void showSection(Node content,String title,String button,Button refreshing){
        var tools=ref("sectionTools",HBox.class);tools.getChildren().setAll(refreshing);GROUPS.forEach((group,items)->openGroup(group,items.contains(button)));navigation(button).requestFocus();
        section=button;tabs.getTabs().get(SECTION).setText(title);tabs.getTabs().get(SECTION).setContent(content);tabs.getSelectionModel().select(SECTION);showPage();
    }
    public String section(){return tabs.getSelectionModel().getSelectedIndex()==SECTION?section:"";}
    public void clearSection(){section="";ref("sectionTools",HBox.class).getChildren().clear();tabs.getTabs().get(SECTION).setContent(null);if(tabs.getSelectionModel().getSelectedIndex()==SECTION)tabs.getSelectionModel().select(HOME);}
    public Button navigation(String id){return button(id);}
    public boolean actionVisible(String id){return ref(id,Node.class).isVisible();}
    public void showAction(String id,boolean visible){Ui.show(ref(id,Node.class),visible);}
    /** Un bouton du menu ou de l'en-tête n'existe que pour les personnes qui en ont le droit. */
    public void permit(String id,boolean allowed){if(allowed)refused.remove(id);else refused.add(id);}
    public void refreshNavigation(){
        for(String id:List.of("navCelebrations","navPayments","navProfile"))showAction(id,!refused.contains(id));
        GROUPS.forEach((group,items)->{items.forEach(id->showAction(id,!refused.contains(id)));boolean any=items.stream().anyMatch(id->!refused.contains(id));showAction(group,any);if(!any)openGroup(group,false);});showPage();
    }
    private void openGroup(String group,boolean open){showAction(group+"Items",open);button(group).getGraphic().setRotate(open?90:0);}
    /** Un seul groupe ouvert à la fois : le menu tient dans la fenêtre. */
    private void toggle(String chosen){boolean open=!actionVisible(chosen+"Items");GROUPS.keySet().forEach(group->openGroup(group,open&&group.equals(chosen)));}
    private void showPage(){
        int page=tabs.getSelectionModel().getSelectedIndex();if(page<0)return;
        label("pageTitle").setText(page==HOME?ScreenFormats.today(LocalDate.now(PLACE)):tabs.getTabs().get(page).getText());
        showAction("homeRequest",(page==HOME||page==DEMANDS)&&!refused.contains("homeRequest"));showAction("printIntention",(page==HOME||page==SECTION&&section.equals("navCelebrations"))&&!refused.contains("printIntention"));showAction("refresh",page==DEMANDS||page==ACTIVITY);showAction("sectionTools",page==SECTION);
        String active=switch(page){case HOME->"navHome";case ACTIVITY->"navActivity";case SECTION->section;default->"navDemands";};
        for(var id:namespace.keySet())if(id.startsWith("nav")&&namespace.get(id) instanceof Button item){item.getStyleClass().remove("nav-active");if(id.equals(active))item.getStyleClass().add("nav-active");}
    }
    public void setUpdateAvailable(boolean available){
        settings.setText(available?"Mise à jour disponible":"Cet ordinateur");settings.getStyleClass().remove("update-available");if(available){settings.getStyleClass().add("update-available");openGroup("groupSettings",true);}
    }
    private void configureNavigation(){
        sidebarContainer.disableProperty().bind(workspace.disableProperty());
        parish.valueProperty().addListener((o,a,b)->{if(b!=null)label("headerParish").setText(b.label());});
        button("navHome").setOnAction(e->navigate(HOME));button("navDemands").setOnAction(e->navigate(DEMANDS));button("navActivity").setOnAction(e->navigate(ACTIVITY));button("homeRequest").setOnAction(e->navigate(REQUEST));
        GROUPS.keySet().forEach(group->{var title=button(group);title.setGraphic(Ui.chevron(0));title.setGraphicTextGap(8);title.setOnAction(e->toggle(group));});
        status.visibleProperty().bind(label("formError").visibleProperty().not());
        tabs.getSelectionModel().selectedIndexProperty().addListener((o,a,b)->{if(!workspace.isDisabled()){status.setText("");clearError();}showPage();});
        root.heightProperty().addListener((o,a,b)->{root.getStyleClass().remove("compact-height");if(b.doubleValue()<800)root.getStyleClass().add("compact-height");});showPage();
    }
    private void configureShortcuts(){
        root.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(!workspaceOpen||workspace.isDisabled())return;Runnable action=null;
            if(e.getCode()==KeyCode.F5)action=()->{if(tabs.getSelectionModel().getSelectedIndex()==SECTION){if(root.lookup("#administrationRefresh") instanceof Button again)press(again);}else if(!refresh.isDisabled())refresh.fire();};
            else if(e.isShortcutDown()&&!e.isAltDown())action=switch(e.getCode()){
                case N->()->{if(!refused.contains("homeRequest"))navigate(REQUEST);};
                case F->()->{navigate(DEMANDS);if(tabs.getSelectionModel().getSelectedIndex()==DEMANDS){demandSearch.requestFocus();demandSearch.selectAll();}};
                case S->tabs.getSelectionModel().getSelectedIndex()==REQUEST?()->press(save):null;
                default->null;};
            if(action!=null){e.consume();action.run();}
        });
        button("homeRequest").setTooltip(new Tooltip("Ctrl+N"));save.setTooltip(new Tooltip("Ctrl+S"));refresh.setTooltip(new Tooltip("F5"));
    }
    private static void press(Button button){if(button.isVisible()&&!button.isDisabled())button.fire();}

    // ----- Aujourd'hui -----
    public void catalogue(JsonNode value){catalogue=value;demands.refresh();refreshHome();}
    private void configureHome(){
        Runnable find=()->{String text=field("homeSearch").getText().strip();if(text.isEmpty()){field("homeSearch").requestFocus();return;}demandSearch.setText(text);field("homeSearch").clear();navigate(DEMANDS);if(demands.getItems().size()==1)demands.getSelectionModel().selectFirst();};
        button("homeFind").setOnAction(e->find.run());field("homeSearch").setOnAction(e->find.run());
        button("massDay").setOnAction(e->{var today=LocalDate.now(PLACE);massDay=massDay.equals(today)?today.plusDays(1):today;refreshHome();});
        demandRows.addListener((ListChangeListener<Row>)c->refreshHome());activityRows.addListener((ListChangeListener<Row>)c->refreshHome());refreshHome();
    }
    private void open(PillBar filter,String choice,int page){filter.setValue(choice);navigate(page);}
    private static String many(long count,String one,String several){return count+" "+(count==1?one:several);}
    public void refreshHome(){
        var todo=ref("homeTodo",VBox.class).getChildren();todo.clear();var rows=demandRows.stream().map(Row::data).toList();
        long fix=activityRows.stream().filter(r->Set.of("REJECTED","BLOCKED").contains(state(r))).count(),drafts=activityRows.stream().filter(r->state(r).equals("DRAFT")).count();
        if(fix>0)todo.add(Ui.row(null,"Corriger "+many(fix,"envoi","envois"),"Un enregistrement n’a pas pu être envoyé",null,true,()->open(queueFilter,TO_FIX,ACTIVITY)));
        var answers=rows.stream().filter(ScreenFormats::toAnswer).toList();
        if(!answers.isEmpty()&&!refused.contains("validate"))todo.add(Ui.row(null,answers.size()==1?"Répondre à "+ScreenFormats.faithful(answers.get(0)):"Répondre à "+answers.size()+" demandes","À accepter ou à refuser",null,false,()->{if(answers.size()==1)showDemand(answers.get(0));else{demandSearch.clear();open(demandFilter,TO_DO,DEMANDS);}}));
        var unpaid=refused.contains("cash")?List.<JsonNode>of():rows.stream().filter(ScreenFormats::toCollect).sorted(Comparator.comparing(d->ScreenFormats.days(d).stream().findFirst().orElse(LocalDate.MAX))).toList();
        int shown=unpaid.size()>5?4:unpaid.size();
        for(var demand:unpaid.subList(0,shown))todo.add(Ui.row(null,"Encaisser "+ScreenFormats.money(demand.path("montant")),ScreenFormats.faithful(demand)+", messe : "+ScreenFormats.lower(ScreenFormats.mass(demand,catalogue,false)),null,false,()->showDemand(demand)));
        if(unpaid.size()>shown)todo.add(Ui.row(null,"Voir les "+(unpaid.size()-shown)+" autres paiements à recevoir",null,null,false,()->{demandSearch.clear();open(demandFilter,TO_DO,DEMANDS);}));
        if(drafts>0)todo.add(Ui.row(null,"Finir "+many(drafts,"brouillon","brouillons"),"La saisie n’est pas terminée",null,false,()->open(queueFilter,DRAFTS,ACTIVITY)));
        if(todo.isEmpty())todo.add(empty("Rien à faire pour le moment."));
        boolean today=massDay.equals(LocalDate.now(PLACE));label("massTitle").setText(today?"Messes du jour":"Messes de demain");button("massDay").setText(today?"Voir les messes de demain":"Revenir à aujourd’hui");
        var masses=ref("homeMasses",VBox.class).getChildren();masses.clear();record Mass(String label,int count){}var hours=new TreeMap<LocalTime,Mass>();
        for(var slot:planner.programme(catalogue.path("horaires"),massDay))try{hours.put(LocalTime.parse(slot.path("heureCelebration").asText()),new Mass(slot.path("libelle").asText(""),0));}catch(Exception incomplete){/* Horaire sans heure : rien à annoncer. */}
        for(var group:IntentionSheet.groups(JsonNodeFactory.instance.arrayNode().addAll(rows),catalogue,massDay,false,List.of()))if(group.time()!=null)hours.merge(group.time(),new Mass("",group.intentions().size()),(planned,found)->new Mass(planned.label(),found.count()));
        var chosen=massDay;hours.forEach((hour,mass)->masses.add(Ui.row(ScreenFormats.hour(hour),mass.label().isBlank()?"Messe":mass.label(),null,mass.count()==0?"Aucune intention":many(mass.count(),"intention","intentions"),false,()->massAction.accept(chosen))));
        if(masses.isEmpty())masses.add(empty(today?"Aucune messe aujourd’hui.":"Aucune messe demain."));
        demandFilter.count(TO_DO,rows.stream().filter(ScreenFormats::toDo).count());queueFilter.count(TO_FIX,fix);queueFilter.count(DRAFTS,drafts);showPage();
    }
    private static Label empty(String text){var label=Ui.text(text,"muted");label.setStyle("-fx-padding: 10 0;");return label;}
    private static String state(Row row){return row.data().path("state").asText();}

    // ----- Demandes et envois -----
    /** La fiche ouverte reste affichée quand elle vient d'être traitée : on peut encore imprimer son reçu. */
    public void keepDemand(String id){kept=id;}
    public void resetDemandFilters(){demandSearch.clear();demandFilter.setValue(ALL);}
    /** Ouvre la fiche d'une demande, même si le filtre en cours la masquait. */
    public void showDemand(JsonNode demand){
        navigate(DEMANDS);if(tabs.getSelectionModel().getSelectedIndex()!=DEMANDS)return;demandSearch.clear();String id=demand.path("publicId").asText();
        for(int attempt=0;attempt<2;attempt++){for(var row:demands.getItems())if(id.equals(row.data().path("publicId").asText())){demands.getSelectionModel().select(row);demands.scrollTo(row);return;}demandFilter.setValue(ALL);}
    }
    /** Fiche : le nom et l'intention d'abord, les informations utiles ensuite. */
    public void demandCard(JsonNode demand){
        showAction("demandActions",demand!=null);demandPage.setOpen(demand!=null);detail.setText(demand==null?"":demand.path("intention").asText("—"));if(demand==null)return;
        label("detailName").setText(ScreenFormats.faithful(demand));var facts=ref("demandFacts",GridPane.class);facts.getChildren().clear();var days=ScreenFormats.days(demand);
        Ui.fact(facts,"Messe",ScreenFormats.mass(demand,catalogue,true));if(days.size()>1)Ui.fact(facts,"Jours",String.join(", ",days.stream().map(ScreenFormats::day).toList()));
        Ui.fact(facts,"Demande",demand.path("typeDemandeLibelle").asText(name("types",demand.path("typeDemandePublicId").asText())));Ui.fact(facts,"Téléphone",demand.path("telFidele").asText(""));Ui.fact(facts,"E-mail",demand.path("emailFidele").asText(""));Ui.fact(facts,"Déposée par",demand.path("nomCoursier").asText(""));
        Ui.fact(facts,"État",ScreenFormats.step(demand));Ui.fact(facts,"Code de suivi",ScreenFormats.reference(demand));Ui.fact(facts,"Enregistrée le",ScreenFormats.date(demand.path("createdAt").asText(demand.path("localRecordedAt").asText(demand.path("recordedAt").asText("")))));String recorder=demand.path("enregistreParNom").asText(""),cashier=demand.path("encaisseurNom").asText("");if(!cashier.isBlank()&&cashier.equals(recorder))Ui.fact(facts,"Enregistrée et encaissée par",cashier);else{Ui.fact(facts,"Enregistrée par",recorder);if(!cashier.isBlank())Ui.fact(facts,"Encaissée par",cashier);}
    }
    private String name(String list,String id){for(var item:catalogue.path(list))if(!id.isBlank()&&id.equals(item.path("publicId").asText()))return item.path("libelle").asText("");return "";}
    /** Le cadre de la fiche : où en est la demande, le montant et l'unique geste suivant. */
    public void nextStep(String title,JsonNode amount,String hint){label("nextTitle").setText(title);label("nextAmount").setText(ScreenFormats.money(amount));actionHint(hint);}
    public void actionHint(String message){label("actionHint").setText(message==null?"":message);showAction("actionHint",message!=null);}
    public void activityCard(JsonNode entry,String message){
        showAction("activityActions",entry!=null);activityPage.setOpen(entry!=null);queueDetail.setText(message);if(entry==null)return;var payload=entry.path("payload");var result=entry.path("result");
        label("activityTitle").setText(ScreenFormats.kind(entry.path("kind").asText()));var facts=ref("activityFacts",GridPane.class);facts.getChildren().clear();
        if(entry.path("kind").asText().equals("CREATE_DEMANDE"))Ui.fact(facts,"Fidèle",ScreenFormats.faithful(payload));Ui.fact(facts,"Intention",payload.path("intention").asText(result.path("intention").asText("")));
        String code=ScreenFormats.reference(entry);if(!code.startsWith("En cours"))Ui.fact(facts,"Code de suivi",code);Ui.fact(facts,"Enregistré le",ScreenFormats.date(entry.path("createdAt").asText()));Ui.fact(facts,"Saisi par",entry.path("createdByFullName").asText(entry.path("createdByName").asText("")));
    }
    private void configureTables() {
        demandFilter.setOptions(TO_DO,UPCOMING,ALL);queueFilter.setOptions(ALL_SENDS,DRAFTS,WAITING,TO_FIX);
        var visibleDemands=new FilteredList<>(demandRows);var sortedDemands=new SortedList<>(visibleDemands);sortedDemands.comparatorProperty().bind(demands.comparatorProperty());demands.setItems(sortedDemands);
        Runnable filter=()->{String choice=demandFilter.getValue();visibleDemands.setPredicate(row->ScreenFormats.matchesDemand(row.data(),demandSearch.getText())&&switch(choice){case TO_DO->ScreenFormats.toDo(row.data())||!kept.isBlank()&&kept.equals(row.data().path("publicId").asText());case UPCOMING->ScreenFormats.upcoming(row.data(),LocalDate.now(PLACE));default->true;});};
        Runnable result=()->{
            boolean searching=!demandSearch.getText().isBlank();showAction("demandReset",searching);int shown=visibleDemands.size(),total=demandRows.size();
            label("demandResult").setText(searching?many(shown,"trouvée","trouvées")+" sur "+total:shown==0?"":many(shown,"demande","demandes"));
            boolean rest=total>0;label("demandEmptyTitle").setText(searching?"Aucune demande trouvée":!rest?"Aucune demande pour le moment":demandFilter.getValue().equals(TO_DO)?"Tout est à jour":"Aucune messe à venir");
            label("demandEmptyHint").setText(searching?"Vérifiez l’orthographe, ou essayez avec le téléphone.":!rest?"Les demandes de la paroisse apparaîtront ici.":"Choisissez « Toutes » pour revoir les autres demandes.");
        };
        // Une recherche porte toujours sur toutes les demandes, quel que soit le filtre affiché.
        demandSearch.textProperty().addListener((o,a,b)->{if(!b.isBlank())demandFilter.setValue(ALL);filter.run();result.run();});demandFilter.valueProperty().addListener((o,a,b)->{kept="";filter.run();result.run();});
        demandRows.addListener((ListChangeListener<Row>)c->result.run());button("demandReset").setOnAction(e->resetDemandFilters());filter.run();result.run();
        demandPage=new ListDetail((HBox)tabs.getTabs().get(DEMANDS).getContent(),ref("demandList",Region.class),ref("demandDetail",Region.class),button("demandBack"),()->demands.getSelectionModel().clearSelection());
        activityPage=new ListDetail((HBox)tabs.getTabs().get(ACTIVITY).getContent(),ref("activityList",Region.class),ref("activityDetail",Region.class),button("activityBack"),()->outbox.getSelectionModel().clearSelection());
        demandCard(null);activityCard(null,"");
        var menu=new ContextMenu();for(var source:List.of(copyCode,copyPhone,copyDetails)){var item=new MenuItem("Copier : "+source.getText().toLowerCase(Locale.FRANCE));item.setOnAction(e->source.fire());menu.getItems().add(item);}demands.setContextMenu(menu);
        demands.setRowFactory(table->{var row=new TableRow<Row>();row.setOnContextMenuRequested(e->{if(!row.isEmpty())table.getSelectionModel().select(row.getIndex());});return row;});
        demands.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.isShortcutDown()&&e.getCode()==KeyCode.C){copyCode.fire();e.consume();}});
        var visibleActivity=new FilteredList<>(activityRows);var sortedActivity=new SortedList<>(visibleActivity);sortedActivity.comparatorProperty().bind(outbox.comparatorProperty());outbox.setItems(sortedActivity);
        queueFilter.valueProperty().addListener((o,a,b)->visibleActivity.setPredicate(row->switch(b){case DRAFTS->state(row).equals("DRAFT");case WAITING->state(row).equals("PENDING");case TO_FIX->Set.of("REJECTED","BLOCKED").contains(state(row));default->true;}));
        column(demands,"demandFaithful",ScreenFormats::faithful).setCellFactory(Ui.twoLines(row->row.data().path("intention").asText("")));
        column(demands,"demandDate",d->ScreenFormats.mass(d,catalogue,false));
        sorted(ref("demandDate",TableColumn.class),d->ScreenFormats.days(d).stream().findFirst().orElse(LocalDate.MIN).toString());
        column(demands,"demandStep",ScreenFormats::step).setCellFactory(Ui.status(text->text.startsWith("À ")));
        column(outbox,"activityKind",d->ScreenFormats.kind(d.path("kind").asText())).setCellFactory(Ui.twoLines(row->{var d=row.data();String words=d.path("payload").path("intention").asText(d.path("result").path("intention").asText(""));String code=ScreenFormats.reference(d);return words.isBlank()?code.startsWith("En cours")?"":code:words;}));
        column(outbox,"activityDate",d->ScreenFormats.date(d.path("createdAt").asText()));sorted(ref("activityDate",TableColumn.class),d->d.path("createdAt").asText());
        column(outbox,"activityState",d->ScreenFormats.state(d.path("state").asText())).setCellFactory(Ui.status(text->Set.of("À corriger","Envoi bloqué","Brouillon").contains(text)));
        for(String id:List.of("demandDate","demandStep"))ref(id,TableColumn.class).setMaxWidth(175);
        for(var table:List.of(demands,outbox))table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
    }
    @SuppressWarnings("unchecked")
    private TableColumn<Row,String> column(TableView<Row> table,String id,Function<JsonNode,String> text){
        TableColumn<Row,String> column=ref(id,TableColumn.class);column.setCellValueFactory(cell->new ReadOnlyStringWrapper(text.apply(cell.getValue().data())));return column;
    }
    /** Les dates s'affichent en toutes lettres mais se classent dans l'ordre du calendrier. */
    private void sorted(TableColumn<?,?> raw,Function<JsonNode,String> key){
        @SuppressWarnings("unchecked") var column=(TableColumn<Row,String>)raw;var table=column.getTableView();
        column.setComparator((a,b)->{var keys=new HashMap<String,String>();for(var row:table==demands?demandRows:activityRows)keys.put(String.valueOf(column.getCellData(row)),key.apply(row.data()));return keys.getOrDefault(a,"").compareTo(keys.getOrDefault(b,""));});
    }

    // ----- Nouvelle demande -----
    public void planNotice(String message){label("planNotice").setText(message==null?"":message);showAction("planNotice",message!=null);}
    /** Les autres jours et leurs heures ne concernent que les demandes de plusieurs messes. */
    public void severalDates(boolean several){for(String id:List.of("extraDatesBox","configureSlots"))showAction(id,several);label("dayQuestion").setText(several?"Quel premier jour ?":"Quel jour ?");chosenDay();}
    private void chosenDay(){label("chosenDay").setText(date.getValue()==null?"Choisissez un jour":ScreenFormats.longDay(date.getValue()));}
    public void customTime(boolean allowed){showAction("customTimeBox",allowed);customTime.setVisible(allowed);customTime.setManaged(allowed);customTime.setDisable(!allowed);if(!allowed)customTime.clear();}
    public void offer(String summary,boolean mailNeeded){label("offerSummary").setText(summary);label("emailLabel").setText(mailNeeded?"E-mail du fidèle":"E-mail du fidèle (facultatif)");if(mailNeeded)openMore(true);}
    public void openOffer(boolean open){showAction("offerBox",open);button("offerToggle").setText(open?"Fermer ce choix":"Autre demande : neuvaine, messe spéciale…");}
    public void openMore(boolean open){showAction("moreBox",open);showAction("moreToggle",!open);}
    private void hours(){
        var pane=ref("hours",FlowPane.class);pane.getChildren().clear();
        for(var choice:schedule.getItems()){
            String hour=choice.data().path("heureCelebration").asText("");var time=new Label(hour.isBlank()?choice.label():ScreenFormats.hour(hour));time.getStyleClass().add("hour-time");var words=new VBox(time);words.setAlignment(javafx.geometry.Pos.CENTER);
            String name=choice.data().path("libelle").asText("");if(!hour.isBlank()&&!name.isBlank()){var under=new Label(name);under.setMaxWidth(170);words.getChildren().add(under);}
            var pill=new ToggleButton();pill.setGraphic(words);pill.getStyleClass().add("hour");pill.setAccessibleText(choice.label());pill.setSelected(choice.equals(schedule.getValue()));
            pill.setOnAction(e->{schedule.setValue(choice);hours();});pane.getChildren().add(pill);
        }
    }
    /** Place le curseur sur ce qu'il faut corriger et l'entoure jusqu'à sa modification. */
    public void focusProblem(String message){
        if(message==null)return;String text=message.toLowerCase(Locale.FRANCE);
        Node field=text.contains("intention")?intention:text.contains("téléphone")?phone:text.contains("e-mail")?email:text.contains("forfait exige")?additionalDate:text.contains("heure")&&customTime.isVisible()?customTime:text.contains("horaire")||text.contains("heure")||text.contains("créneau")?ref("hours",FlowPane.class):text.contains("date")||text.contains("jour")?calendar:text.contains("type de demande")?type:text.contains("forfait")||text.contains("tarif")?plan:text.contains("paiement")?payment:null;
        if(field==null)return;if(field==email)openMore(true);if(field==type||field==plan)openOffer(true);
        if(!field.getStyleClass().contains("field-invalid"))field.getStyleClass().add("field-invalid");field.requestFocus();reveal(field);javafx.application.Platform.runLater(()->reveal(field));
    }
    private void reveal(Node field){
        if(tabs.getTabs().get(REQUEST).getContent() instanceof BorderPane page&&page.getCenter() instanceof ScrollPane scroll){
            scroll.layout();double height=scroll.getContent().getLayoutBounds().getHeight(),visible=scroll.getViewportBounds().getHeight();
            double top=scroll.getContent().sceneToLocal(field.localToScene(field.getBoundsInLocal())).getMinY();
            if(height>visible)scroll.setVvalue(Math.max(0,Math.min(1,(top-60)/(height-visible))));
        }
    }
    public void clearProblems(){for(Node field:List.of(intention,phone,email,additionalDate,customTime,ref("hours",FlowPane.class),calendar,type,plan,payment))field.getStyleClass().remove("field-invalid");}
    private void configureForm(){
        var count=label("intentionCount");Runnable update=()->{int length=intention.getText()==null?0:intention.getText().trim().length();count.setText(length==0?"Ce que le prêtre lira pendant la messe.":length<10?"Encore "+(10-length)+" caractères au minimum.":length>500?"Trop long de "+(length-500)+" caractères.":"");Ui.show(count,!count.getText().isEmpty());};
        intention.textProperty().addListener((o,a,b)->update.run());update.run();
        for(var idea:IDEAS){
            var pill=new Button(idea[0]);pill.getStyleClass().add("pill");
            pill.setOnAction(e->{String text=intention.getText().strip();if(text.isEmpty()||Arrays.stream(IDEAS).anyMatch(other->other[1].strip().equals(text)))intention.setText(idea[1]);else if(Arrays.stream(IDEAS).noneMatch(other->text.startsWith(other[1])))intention.setText(idea[1]+text);else for(var other:IDEAS)if(text.startsWith(other[1])){intention.setText(idea[1]+text.substring(other[1].length()));break;}intention.requestFocus();intention.positionCaret(intention.getLength());});
            ref("intentionIdeas",FlowPane.class).getChildren().add(pill);
        }
        for(TextInputControl field:List.of(intention,phone,email,customTime))field.textProperty().addListener((o,a,b)->field.getStyleClass().remove("field-invalid"));
        for(ComboBoxBase<?> field:List.of(additionalDate,type,plan,payment))field.valueProperty().addListener((o,a,b)->field.getStyleClass().remove("field-invalid"));
        date.valueProperty().addListener((o,a,b)->{calendar.getStyleClass().remove("field-invalid");chosenDay();});
        schedule.valueProperty().addListener((o,a,b)->{ref("hours",FlowPane.class).getStyleClass().remove("field-invalid");hours();});schedule.getItems().addListener((ListChangeListener<Choice>)c->hours());
        payment.getItems().addListener((ListChangeListener<Choice>)c->showAction("paymentBox",workspaceOpen&&payment.getItems().size()!=1));
        button("offerToggle").setOnAction(e->openOffer(!actionVisible("offerBox")));button("moreToggle").setOnAction(e->{openMore(true);email.requestFocus();});
        severalDates(false);customTime(false);slotsSummary.managedProperty().bind(slotsSummary.textProperty().isNotEmpty());
        // Tab quitte le texte de l'intention au lieu d'y insérer une tabulation.
        intention.addEventFilter(KeyEvent.KEY_PRESSED,e->{if(e.getCode()==KeyCode.TAB&&!e.isControlDown()&&!e.isShiftDown()){firstname.requestFocus();e.consume();}});
        var columns=ref("requestColumns",GridPane.class);var left=ref("requestLeft",VBox.class);var right=ref("requestRight",VBox.class);
        Consumer<Boolean> arrange=wide->{columns.getColumnConstraints().clear();for(int i=0;i<(wide?2:1);i++){var column=new ColumnConstraints();column.setPercentWidth(wide?50:100);column.setMinWidth(0);columns.getColumnConstraints().add(column);}GridPane.setConstraints(left,0,0);GridPane.setConstraints(right,wide?1:0,wide?0:1);};
        columns.widthProperty().addListener((o,a,b)->{boolean wide=b.doubleValue()>=640;if(wide!=(columns.getColumnConstraints().size()==2))arrange.accept(wide);});arrange.accept(true);
    }

    // ----- Fenêtres de message -----
    public <T> Dialog<T> decorate(Dialog<T> dialog) {return decorate(dialog,660);}
    public <T> Dialog<T> decorateWorkspace(Dialog<T> dialog,double preferredWidth) {
        dialog.getDialogPane().getStyleClass().add("workspace-dialog");return decorate(dialog,preferredWidth);
    }
    public <T> Dialog<T> decorate(Dialog<T> dialog,double preferredWidth) {
        if(root.getScene()!=null)dialog.initOwner(root.getScene().getWindow());
        var pane=Ui.style(dialog).getDialogPane();dialog.setResizable(true);
        dialog.setOnShowing(e->{
            openDialogs++;
            for(var type:pane.getButtonTypes())if(pane.lookupButton(type) instanceof Button button){ButtonBar.setButtonUniformSize(button,false);button.setMinWidth(Region.USE_PREF_SIZE);if(type==ButtonType.CANCEL)button.setText("Annuler");else if(type==ButtonType.OK)button.setText("Confirmer");
                if(type.getButtonData()==ButtonBar.ButtonData.OK_DONE&&!button.getStyleClass().contains("danger-button")&&!button.getStyleClass().contains("primary-button"))button.getStyleClass().add("primary-button");}

            var screen=javafx.stage.Screen.getPrimary();var owner=dialog.getOwner();
            if(owner!=null){var screens=javafx.stage.Screen.getScreensForRectangle(owner.getX(),owner.getY(),owner.getWidth(),owner.getHeight());if(!screens.isEmpty())screen=screens.get(0);}
            var bounds=screen.getVisualBounds();double maxWidth=Math.max(280,bounds.getWidth()-48),maxHeight=Math.max(240,bounds.getHeight()-48);
            double width=Math.min(preferredWidth,maxWidth);pane.setPrefWidth(width);pane.setMaxWidth(maxWidth);pane.setMaxHeight(maxHeight);
            var content=pane.getContent();
            if(content!=null&&pane.getStyleClass().contains("workspace-dialog")){
                if(content instanceof Region region){region.setMinSize(0,0);region.setMaxSize(Double.MAX_VALUE,Double.MAX_VALUE);}
                pane.setPrefHeight(Math.min(780,maxHeight));
            }else if(content!=null){
                wrapDialogLabels(content);
                ScrollPane scroll;
                if(content instanceof ScrollPane existing)scroll=existing;
                else {scroll=new ScrollPane(content);pane.setContent(scroll);}
                scroll.setFitToWidth(true);scroll.getStyleClass().add("dialog-scroll");scroll.setMinHeight(0);
                var inner=scroll.getContent();
                if(inner instanceof Region region){region.setMinWidth(0);region.setMaxWidth(Double.MAX_VALUE);}
                inner.applyCss();double natural=(inner instanceof Region region?region.prefHeight(Math.max(200,width-65)):inner.getLayoutBounds().getHeight());
                scroll.setPrefViewportHeight(Math.min(Math.max(100,natural),Math.max(120,maxHeight-170)));

            }
        });
        dialog.setOnShown(e->{
            pane.applyCss();pane.layout();
            // Message simple : Entrée agit sur le bouton mis en avant, jamais sur une suppression.
            if(pane.getContent()==null)pane.getButtonTypes().stream().map(pane::lookupButton).filter(b->b instanceof Button button&&button.isDefaultButton()).findFirst().ifPresent(javafx.scene.Node::requestFocus);
            var window=pane.getScene().getWindow();var screens=javafx.stage.Screen.getScreensForRectangle(window.getX(),window.getY(),window.getWidth(),window.getHeight());
            var bounds=(screens.isEmpty()?javafx.stage.Screen.getPrimary():screens.get(0)).getVisualBounds();double limit=Math.max(240,bounds.getHeight()-48);
            if(pane.getContent() instanceof ScrollPane scroll){
                var inner=scroll.getContent();double width=Math.max(200,pane.getPrefWidth()-65);
                double natural=inner instanceof Region region?region.prefHeight(width):inner.getLayoutBounds().getHeight();
                scroll.setPrefViewportHeight(Math.min(Math.max(100,natural),Math.max(120,limit-170)));
            }
            if(window instanceof javafx.stage.Stage stage){stage.setMinWidth(Math.min(420,bounds.getWidth()-48));stage.setMinHeight(Math.min(250,limit));stage.setMaxWidth(bounds.getWidth()-48);stage.setMaxHeight(limit);}
            window.sizeToScene();window.setX(Math.max(bounds.getMinX(),Math.min(window.getX(),bounds.getMaxX()-window.getWidth())));window.setY(Math.max(bounds.getMinY(),Math.min(window.getY(),bounds.getMaxY()-window.getHeight())));
        });
        dialog.setOnHidden(e->openDialogs=Math.max(0,openDialogs-1));return dialog;
    }
    private void wrapDialogLabels(javafx.scene.Node node){
        if(node instanceof Label label){label.setWrapText(true);label.setMinHeight(Region.USE_PREF_SIZE);label.setMaxWidth(Double.MAX_VALUE);}
        if(node instanceof Parent parent)for(var child:parent.getChildrenUnmodifiable())wrapDialogLabels(child);
    }
    private Parent load(String filename) throws IOException {
        var location=Objects.requireNonNull(WorkbenchView.class.getResource(filename),"Ressource FXML absente : "+filename);
        var loader=new FXMLLoader(location);
        Parent view=loader.load();
        namespace.putAll(loader.getNamespace());
        return view;
    }
    private Button button(String id){return ref(id,Button.class);}
    private Label label(String id){return ref(id,Label.class);}
    private TextField field(String id){return ref(id,TextField.class);}
    @SuppressWarnings("unchecked") private ComboBox<Choice> choices(String id){return ref(id,ComboBox.class);}
    @SuppressWarnings("unchecked")
    private <T> T ref(String id,Class<T> type) {
        Object value=namespace.get(id);
        if(!type.isInstance(value))throw new IllegalStateException("Composant FXML manquant ou incompatible : "+id);
        return (T)value;
    }
}
