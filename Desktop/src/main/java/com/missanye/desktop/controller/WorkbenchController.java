package com.missanye.desktop.controller;

import com.missanye.desktop.api.ApiClient;
import com.missanye.desktop.config.DesktopConfiguration;
import com.missanye.desktop.config.ServerSettings;
import com.missanye.desktop.config.ParishDeployment;
import com.missanye.desktop.service.DeviceCredentials;
import com.missanye.desktop.service.ParishLoginService;
import com.missanye.desktop.view.ParishDeploymentDialog;
import com.missanye.desktop.view.ServerSettingsDialog;
import com.missanye.desktop.model.ScreenFormats;
import com.missanye.desktop.model.RequestValidation;
import com.missanye.desktop.service.ReceiptExporter;
import com.missanye.desktop.service.LocalRequestService;
import com.missanye.desktop.service.WorkspaceBootstrap;
import com.missanye.desktop.service.OperationErrors;
import com.missanye.desktop.view.FirstConnectionDialog;
import com.missanye.desktop.repository.LocalStore;
import com.missanye.desktop.service.SyncService;
import com.missanye.desktop.view.WorkbenchView;
import com.missanye.desktop.model.WorkspaceModels.*;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.node.*;
import javafx.application.*;
import javafx.concurrent.Task;
import javafx.scene.control.*;
import javafx.stage.FileChooser;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

public final class WorkbenchController implements AutoCloseable {
    private final WorkbenchView v;
    private final Path file;
    private String apiBaseUrl;
    private boolean parishMode;
    private ParishDeployment deployment;
    private DeviceCredentials deviceCredentials;
    private final HostServices host;
    private final ObjectMapper json=new ObjectMapper();
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"desktop-io");t.setDaemon(true);return t;});
    private final ScheduledExecutorService timer=Executors.newSingleThreadScheduledExecutor(r->{var t=new Thread(r,"desktop-sync-timer");t.setDaemon(true);return t;});
    private LocalStore store;
    private ApiClient api;
    private char[] reconnectPassword;
    private String reconnectUsername;
    private boolean reconnecting,synchronizing,scheduling,checkingUpdates;
    private boolean settingsRefreshing;
    private final Label dataMessage=new Label("Les informations se mettent à jour toutes seules.");
    private long nextUpdateCheckAt;
    private String offeredUpdateVersion;
    private java.nio.file.Path pendingInstaller;
    private com.missanye.desktop.service.UpdateService.Release latestRelease;
    private com.missanye.desktop.admin.AdministrationPane administration;
    private com.missanye.desktop.admin.ParishAdministration administrationService;
    private boolean administrationChanged;
    private final Label updateMessage=new Label("");
    private final javafx.scene.control.Hyperlink updateDownload=new javafx.scene.control.Hyperlink("Installer la mise à jour");
    private final ExecutorService updater=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"desktop-updates");t.setDaemon(true);return t;});
    private final com.missanye.desktop.model.CelebrationPlanner planner=new com.missanye.desktop.model.CelebrationPlanner();
    private Task<?> syncTask;
    private volatile long authEpoch;
    private Task<?> reconnectTask;
    private final ExecutorService reconnector=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"desktop-reconnect");t.setDaemon(true);return t;});
    private JsonNode session,catalog;
    private String editing,correcting;
    private Choice currentParish;
    private ObjectNode cleanForm;
    private volatile boolean closed;
    private long taskGeneration;
    private boolean offlineReady;
    private boolean serverSettingsValid=true;
    private final javafx.animation.PauseTransition readinessDelay=new javafx.animation.PauseTransition(javafx.util.Duration.millis(220));
    private ArrayNode configuredSlots;
    private boolean busy,loading;
    private int transientFailures;
    private long automaticRetryAfter;
    public WorkbenchController(WorkbenchView view,Path file,HostServices host){
        this(view,file,host,DesktopConfiguration.load().apiBaseUrl());
        try{apiBaseUrl=ServerSettings.load(file,apiBaseUrl);}catch(Exception invalid){
            serverSettingsValid=false;v.status.setText("Les réglages de ce poste sont illisibles. Activez-le de nouveau pour vous connecter.");
        }
        parishMode=true;deviceCredentials=DeviceCredentials.windows(file);
        try{deployment=ServerSettings.deployment(file).orElse(null);if(deployment!=null)apiBaseUrl=deployment.apiUrl();}catch(Exception invalid){serverSettingsValid=false;}
        v.serverEnvironment.setText(deployment==null?"Ce poste n’est encore rattaché à aucune paroisse.":deployment.parishName());
        v.status.setText(deployment==null?"Activez ce poste pour choisir votre paroisse.":"Connectez-vous pour ouvrir votre paroisse.");controls();
    }
    public WorkbenchController(WorkbenchView view,Path file,HostServices host,ParishDeployment selected,DeviceCredentials credentials){
        this(view,file,host,selected.apiUrl());parishMode=true;deployment=selected;deviceCredentials=credentials;v.serverEnvironment.setText(selected.parishName());controls();
    }
    /** Legacy workspace harness retained for migration regression tests; the application loads a parish deployment. */
    public WorkbenchController(WorkbenchView view,Path file,HostServices host,String configuredApiUrl){
        apiBaseUrl=new DesktopConfiguration(configuredApiUrl).apiBaseUrl();
        v=view;this.file=file;this.host=host;
        v.serverEnvironment.setText("Serveur : "+apiBaseUrl);
        v.settings.setOnAction(e->settings());
        for(var entry:com.missanye.desktop.admin.ParishModules.MENU)v.navigation(entry.button()).setOnAction(e->openSection(entry,null));
        v.onLeave(()->administration==null||administration.mayClose());
        v.onMass(day->{if(hasPermission("dashboard:view"))openSection(com.missanye.desktop.admin.ParishModules.menu("celebrations"),day);else if(hasPermission("demand:read"))printIntention(day);});
        // Quitter une rubrique arrête ses échanges et met les autres pages à jour si quelque chose a été enregistré.
        v.tabs.getSelectionModel().selectedIndexProperty().addListener((o,a,b)->{if(b.intValue()!=WorkbenchView.SECTION)closeSection();});
        v.configureServer.setOnAction(e->configureServer());v.forgotPassword.setOnAction(e->recoverPassword());
        v.login.setOnAction(e->unlock(true));v.offline.setOnAction(e->unlock(false));v.lock.setOnAction(e->protectForm(this::lock));
        v.parish.valueProperty().addListener((o,a,b)->{if(!closed&&!loading&&!busy)changeParish();});
        v.addDate.setOnAction(e->addDate());v.removeDate.setOnAction(e->{var chosen=v.extraDates.getSelectionModel().getSelectedItem();if(chosen!=null)v.extraDates.getItems().remove(chosen);});
        v.calendar.setAllowed(this::dayAvailable);
        v.configureSlots.setOnAction(e->configureSlots());
        v.type.setOnAction(e->{if(!loading){manualPlanChoice=false;loading=true;try{fillPlans();}finally{loading=false;}calendarChanged(true);}});v.plan.setOnAction(e->{if(!loading&&!scheduling){manualPlanChoice=true;price();adaptDateToPlan();calendarChanged(true);}});v.date.valueProperty().addListener((o,a,b)->{if(!loading&&!scheduling)manualPlanChoice=false;calendarChanged(true);});
        v.extraDates.getItems().addListener((javafx.collections.ListChangeListener<LocalDate>)change->severalDates());
        v.showAction("formError",false);
        v.finalizeRequest.setOnAction(e->finalizeForm());v.fresh.setOnAction(e->protectForm(this::reset));v.save.setOnAction(e->save());v.queue.setOnAction(e->queue());v.edit.setOnAction(e->edit());v.archive.setOnAction(e->archive());v.retry.setOnAction(e->retry());v.returnToDraft.setOnAction(e->returnToDraft());
        v.correct.setOnAction(e->mutate("UPDATE_INTENTION"));v.validate.setOnAction(e->mutate("VALIDATE_DEMANDE"));v.remove.setOnAction(e->mutate("DELETE_DEMANDE"));
        v.refresh.setOnAction(e->refresh());v.sync.setOnAction(e->synchronize());v.cash.setOnAction(e->cash());v.receipt.setOnAction(e->receipt());v.printIntention.setOnAction(e->printIntention(administration!=null&&administration.day()!=null?administration.day():null));v.copyCode.setOnAction(e->copyDemand("code"));v.copyPhone.setOnAction(e->copyDemand("phone"));v.copyDetails.setOnAction(e->copyDemand("details"));v.checkout.setOnAction(e->checkout());v.reconcile.setOnAction(e->reconcile());
        v.demands.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{v.demandCard(b==null?null:b.data());updateActions();});
        v.outbox.getSelectionModel().selectedItemProperty().addListener((o,a,b)->{v.activityCard(b==null?null:b.data(),b==null?"":b.data().path("error").asText("").isBlank()?progress(b.data()):b.data().path("error").asText());updateActions();});
        cleanForm=formData();
        readinessDelay.setOnFinished(e->inspectOfflineReadiness());v.username.textProperty().addListener((o,a,b)->{offlineReady=false;controls();readinessDelay.playFromStart();});
        controls();
        Platform.runLater(()->checkUpdates(false));
        timer.scheduleWithFixedDelay(()->Platform.runLater(()->{if(!closed){checkUpdates(false);installDownloadedUpdate();offerUpdate();}if(!closed && !busy && store!=null && ((api!=null)||(api==null&&reconnectPassword!=null)) && !v.hasOpenDialog() && System.currentTimeMillis()>=automaticRetryAfter){if(api==null)reconnect();else{synchronize(false);}}}),10,10,TimeUnit.SECONDS);
    }
    private <T> void run(Callable<T> action,Consumer<T> success){
        if(busy||closed)return;v.clearError();busy=true;long generation=++taskGeneration;controls();
        var task=new Task<T>(){@Override protected T call()throws Exception{try{return action.call();}finally{if(closed&&store!=null)store.close();}}};
        task.setOnSucceeded(e->{if(closed)return;busy=false;controls();try{success.accept(task.getValue());}catch(Exception x){v.error("L’écran n’a pas pu être actualisé. Votre travail est conservé.");}});
        task.setOnFailed(e->{if(closed)return;busy=false;
            if(task.getException() instanceof ApiClient.ApiException a && (a.status()==401)){if(api!=null)api.clear();api=null;clearReconnect();v.session.setText("Votre session a expiré ou vos droits ont changé. Déconnectez-vous puis reconnectez-vous pour envoyer votre travail.");}
            Throwable x=task.getException();if(x instanceof SyncService.SessionMismatchException||x instanceof ParishLoginService.ReauthenticationRequired){if(api!=null)api.clear();api=null;clearReconnect();}
            if(store==null){v.showLogin();clearReconnect();}controls();
            if(x instanceof java.io.IOException || (x instanceof ApiClient.ApiException a && (a.status()==429 || a.status()>=500))) {transientFailures=Math.min(transientFailures+1,6);automaticRetryAfter=System.currentTimeMillis()+Math.min(3600000L,60000L*(1L<<transientFailures));}
            v.error(OperationErrors.message(x));
            reloadView(generation);
            if(x instanceof ParishLoginService.LegacyMigrationRequired migration)migrateLegacy(migration);
        });worker.submit(task);
    }
    private static String identity(JsonNode session){String role=ScreenFormats.role(session.path("user").path("role").asText(""));return session.path("user").path("username").asText()+(role.isBlank()?"":" · "+role);}
    private void controls(){
        boolean opened=store!=null;v.setWorkspaceOpen(opened);v.workspace.setDisable(busy||!opened);v.lock.setDisable(busy||!opened);
        v.busyIndicator.setVisible(busy);v.busyIndicator.setManaged(busy);
        for(var n:List.of(v.username,v.password,v.localPassword,v.login,v.offline))n.setDisable(busy||opened);
        v.login.setDisable(busy||opened||!serverSettingsValid||(parishMode&&deployment==null));
        if(parishMode){v.parish.setDisable(true);if(deployment!=null)v.parishIdentity(deployment.parishName());}
        v.configureServer.setDisable(busy||opened);
        // Avant activation, c'est la seule action possible : elle devient le bouton principal.
        boolean activation=parishMode&&deployment==null;v.configureServer.setText(!parishMode?"Configurer le serveur":activation?"Activer ce poste":"Changer la paroisse de ce poste");
        v.configureServer.getStyleClass().removeAll("primary-button","link-button");v.configureServer.getStyleClass().add(activation?"primary-button":"link-button");
        v.offlinePane.setDisable(busy||opened||!offlineReady||!serverSettingsValid);v.offline.setDisable(busy||opened||!offlineReady||!serverSettingsValid);
        v.refresh.setDisable((api==null&&reconnectPassword==null)||reconnecting||synchronizing||busy||!opened);v.sync.setDisable((api==null&&reconnectPassword==null)||reconnecting||synchronizing);if(administrationService!=null)administrationService.connection(api);updateActions();
    }
    private void configureServer(){
        if(busy||store!=null)return;
        if(parishMode){
            try{ParishDeploymentDialog.show(v,file,apiBaseUrl).ifPresent(selected->{deployment=selected;apiBaseUrl=selected.apiUrl();serverSettingsValid=true;v.serverEnvironment.setText(selected.parishName());v.password.clear();v.localPassword.clear();offlineReady=false;v.status.setText("Poste configuré pour "+selected.parishName()+". Connectez-vous avec votre compte habituel.");controls();});}
            catch(Exception failure){v.status.setText("Le rattachement du poste n'a pas pu être effectué.");}return;
        }
        try{ServerSettingsDialog.show(v,file,apiBaseUrl).ifPresent(address->{
            readinessDelay.stop();apiBaseUrl=address;v.serverEnvironment.setText("Serveur : "+apiBaseUrl);serverSettingsValid=true;v.password.clear();v.localPassword.clear();offlineReady=false;transientFailures=0;automaticRetryAfter=0;
            v.status.setText("Serveur enregistré. Connectez-vous avec votre compte de cet environnement.");controls();inspectOfflineReadiness();
        });}catch(Exception failure){v.status.setText("Impossible d'ouvrir la configuration du serveur. Contactez votre administrateur.");}
    }
    private String parish(){if(v.parish.getValue()==null)throw new IllegalArgumentException("Sélectionnez une paroisse.");return v.parish.getValue().id();}
    private void inspectOfflineReadiness(){
        if(closed||store!=null)return;String username=v.username.getText().trim();
        if(username.isBlank()){offlineReady=false;v.offlineAvailability.setText("");controls();return;}
        String inspectedServer=apiBaseUrl;
        worker.submit(()->{
            LocalStore.ProfileStatus status;
            try{status=LocalStore.inspect(file,inspectedServer,username);}catch(Exception e){status=LocalStore.ProfileStatus.NEEDS_ONLINE;}
            final var result=status;Platform.runLater(()->{if(closed||store!=null||!inspectedServer.equals(apiBaseUrl)||!username.equals(v.username.getText().trim()))return;offlineReady=result==LocalStore.ProfileStatus.READY;
                v.offlineAvailability.setText(offlineReady?"Ce compte peut aussi être ouvert sans connexion.":result==LocalStore.ProfileStatus.ABSENT?"Première utilisation : une connexion Internet est nécessaire.":"Connectez-vous une fois avec Internet pour terminer la préparation.");controls();});
        });
    }
    private record Authenticated(ApiClient api,JsonNode session,JsonNode parishes,boolean firstProfile,String username){}
    private record Opened(ApiClient api,LocalStore store,JsonNode session,JsonNode parishes,String selected,boolean preparedNow){}
    private SyncService syncService(){return new SyncService(store,api,parishMode&&deployment!=null?deployment.parishId():null);}
    private void migrateLegacy(ParishLoginService.LegacyMigrationRequired migration){
        var dialog=v.decorate(new Dialog<char[]>());dialog.setTitle("Retrouver vos brouillons existants");dialog.setHeaderText("Mise à jour de la protection de ce poste");
        var secret=new PasswordField();secret.setPromptText("Ancien mot de passe local du poste");var content=new javafx.scene.layout.VBox(12,new Label("Une seule fois, saisissez l'ancien mot de passe local pour conserver votre travail. Les prochaines connexions utiliseront uniquement vos identifiants habituels."),secret);dialog.getDialogPane().setContent(content);
        var apply=new ButtonType("Conserver mon travail",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE),apply);dialog.setResultConverter(button->button==apply?secret.getText().toCharArray():null);
        var selected=dialog.showAndWait();secret.clear();selected.ifPresent(password->run(()->{ParishLoginService.migrate(file,deployment,deviceCredentials,migration,password);return true;},done->v.status.setText("Vos brouillons sont conservés. Connectez-vous avec votre mot de passe habituel.")));
    }
    private void normalLogin(){
        if(deployment==null||busy||!serverSettingsValid)return;String username=v.username.getText().strip();char[] password=v.password.getText().toCharArray();v.password.clear();
        if(username.isBlank()||password.length==0){Arrays.fill(password,'\0');v.status.setText("Saisissez votre identifiant et votre mot de passe.");return;}
        clearReconnect();reconnectUsername=username;reconnectPassword=password.clone();
        v.status.setText("Connexion à l'espace de "+deployment.parishName()+"…");v.showPreparation(deployment.parishName());
        run(()->ParishLoginService.login(file,deployment,deviceCredentials,username,password),result->{
            if(result.api()!=null)clearReconnect();
            finishOpen(new Opened(result.api(),result.store(),result.session(),result.parishes(),result.parish(),true));
            v.session.setText(identity(result.session()));
            v.status.setText("Bienvenue. Les informations de votre paroisse sont prêtes.");
        });
    }
    private void unlock(boolean online){
        if(parishMode){normalLogin();return;}
        String username=v.username.getText().trim(),password=v.password.getText();
        if(username.isBlank()||(online&&password.isEmpty())){v.status.setText("Saisissez votre identifiant et votre mot de passe.");return;}
        readinessDelay.stop();String providedLocal=v.localPassword.getText();v.password.clear();v.localPassword.clear();
        if(!online){
            if(providedLocal.isEmpty()){v.status.setText("Saisissez votre mot de passe local pour ouvrir votre espace hors connexion.");return;}
            char[] local=providedLocal.toCharArray();
            run(()->{LocalStore opened=null;try{
                opened=LocalStore.unlock(file,apiBaseUrl,username,local,null);var info=opened.get("session");
                if(!opened.owner().equals(info.path("user").path("id").asText()))throw new IllegalArgumentException("Une connexion en ligne est nécessaire pour terminer la préparation de cet espace.");
                var ready=json.createArrayNode();for(var parish:WorkspaceBootstrap.eligible(opened.get("parishes")))if(opened.workspaceReady(WorkspaceBootstrap.parishId(parish)))ready.add(parish);
                if(ready.isEmpty())throw new IllegalArgumentException("Connectez-vous en ligne pour préparer les données de votre paroisse sur ce poste.");
                String selected=opened.get("selected-parish").asText(WorkspaceBootstrap.parishId(ready.get(0)));if(!WorkspaceBootstrap.allows(ready,selected))selected=WorkspaceBootstrap.parishId(ready.get(0));
                return new Opened(null,opened,info,ready,selected,false);
            }catch(Exception e){if(opened!=null)opened.close();throw e;}finally{Arrays.fill(local,'\0');}},this::finishOpen);
            return;
        }
        v.status.setText("Connexion au service et vérification de vos accès… Le premier démarrage du serveur peut prendre jusqu’à deux minutes.");
        run(()->{
            var client=new ApiClient(apiBaseUrl);try{
                var info=client.login(username,password);if(info.path("user").path("id").asText().isBlank())throw new IllegalStateException("Session sans propriétaire");
                var parishes=WorkspaceBootstrap.eligible(info.path("user").path("isGlobal").asBoolean()?client.get("paroisses"):info.path("paroisses"));
                if(parishes.isEmpty()&&!info.path("user").path("isGlobal").asBoolean())throw new IllegalArgumentException("Aucune paroisse active n'est accessible avec ce compte. Contactez votre administrateur.");
                return new Authenticated(client,info,parishes,LocalStore.inspect(file,apiBaseUrl,username)==LocalStore.ProfileStatus.ABSENT,username);
            }catch(Exception e){client.clear();throw e;}
        },authenticated->{
            try{
                if(authenticated.parishes().isEmpty()){
                    authenticated.api().clear();v.status.setText("Connexion réussie : compte administrateur vérifié. Aucune paroisse active n'est encore disponible sur ce serveur.");
                    var notice=v.decorate(new Alert(Alert.AlertType.INFORMATION,"Votre compte administrateur est reconnu par le serveur. Créez ou activez une paroisse depuis l'interface web de cet environnement, puis reconnectez-vous pour préparer ce poste.",new ButtonType("Compris",ButtonBar.ButtonData.OK_DONE)));
                    notice.setTitle("Compte administrateur connecté");notice.setHeaderText("Connexion réussie — aucune paroisse à préparer");notice.showAndWait();inspectOfflineReadiness();return;
                }
                FirstConnectionDialog.Selection selection;
                if(!authenticated.firstProfile()&&!providedLocal.isEmpty())selection=new FirstConnectionDialog.Selection(null,providedLocal.toCharArray());
                else {var chosen=FirstConnectionDialog.show(v,authenticated.session().path("user"),authenticated.parishes(),authenticated.firstProfile());if(chosen.isEmpty()){authenticated.api().clear();v.status.setText("Connexion annulée. Votre espace local n'a pas été modifié.");inspectOfflineReadiness();return;}selection=chosen.get();}
                prepareOnline(authenticated,selection);
            }catch(Exception e){authenticated.api().clear();v.status.setText("Impossible de préparer la connexion. Votre travail précédent est conservé.");inspectOfflineReadiness();}
        });
    }
    private void prepareOnline(Authenticated authenticated,FirstConnectionDialog.Selection selection){
        String display=selection.parish()==null?"Votre paroisse":selection.parish().label();v.showPreparation(display);v.status.setText("Préparation de votre espace : patientez jusqu'à la fin du chargement.");
        run(()->{
            LocalStore opened=null;char[] secret=selection.password();try{
                String selected;boolean preparedNow=false;
                if(authenticated.firstProfile()){
                    selected=selection.parish().id();var prepared=WorkspaceBootstrap.fetch(authenticated.api(),authenticated.session(),selected);
                    opened=LocalStore.unlock(file,apiBaseUrl,authenticated.username(),secret,authenticated.session().path("user").path("id").asText());
                    opened.installWorkspace(prepared.session(),authenticated.parishes(),selected,prepared);preparedNow=true;
                }else{
                    opened=LocalStore.unlock(file,apiBaseUrl,authenticated.username(),secret,authenticated.session().path("user").path("id").asText());
                    selected=opened.get("selected-parish").asText(WorkspaceBootstrap.parishId(authenticated.parishes().get(0)));
                    if(!WorkspaceBootstrap.allows(authenticated.parishes(),selected))selected=WorkspaceBootstrap.parishId(authenticated.parishes().get(0));
                    opened.saveSession(authenticated.session(),authenticated.parishes());
                    if(!opened.workspaceReady(selected)){var prepared=WorkspaceBootstrap.fetch(authenticated.api(),authenticated.session(),selected);opened.installWorkspace(prepared.session(),authenticated.parishes(),selected,prepared);preparedNow=true;}
                }
                return new Opened(authenticated.api(),opened,opened.get("session"),authenticated.parishes(),selected,preparedNow);
            }catch(Exception e){authenticated.api().clear();if(opened!=null)opened.close();throw e;}finally{Arrays.fill(secret,'\0');}
        },this::finishOpen);
    }
    private void finishOpen(Opened opened){
        api=opened.api();store=opened.store();session=opened.session();offlineReady=true;loading=true;v.parish.getItems().clear();
        for(var p:opened.parishes())v.parish.getItems().add(new Choice(WorkspaceBootstrap.parishId(p),p.path("nom").asText(p.path("paroisseNom").asText()),p));
        for(var p:v.parish.getItems())if(p.id().equals(opened.selected())){v.parish.setValue(p);break;}
        loading=false;v.session.setText(session.path("user").path("username").asText(v.username.getText()));controls();
        v.status.setText("Bienvenue. Les informations de votre paroisse sont prêtes.");
        openParish(v.parish.getValue(),!opened.preparedNow());if(api!=null)checkUpdates(false);
    }
    private void lock(){
        v.clearSection();cancelReconnect();clearReconnect();
        var client=api;run(()->{try{if(client!=null)client.logout();}catch(Exception ignored){}finally{if(store!=null)store.close();}return true;},ignored->{store=null;api=null;session=null;catalog=null;editing=null;currentParish=null;v.parish.getItems().clear();v.demandRows.clear();v.activityRows.clear();v.resetDemandFilters();v.queueFilter.setValue(WorkbenchView.ALL_SENDS);v.catalogue(json.createObjectNode());v.type.getItems().clear();v.plan.getItems().clear();v.schedule.getItems().clear();v.payment.getItems().clear();reset();v.session.setText(parishMode?"Déconnecté":"Coffre verrouillé");v.status.setText("Vous êtes déconnecté. Votre travail reste protégé sur ce poste.");controls();inspectOfflineReadiness();});
    }
    private record Snapshot(JsonNode catalogue,JsonNode demands,List<ObjectNode> entries,JsonNode session){}
    private Snapshot snapshot(String parish)throws Exception{return new Snapshot(store.get("catalogue:"+parish),new LocalRequestService(store).overlay(parish,store.get("demands:"+parish)),store.entries(),store.get("session"));}
    private void reloadView(long generation){
        LocalStore captured=store;Choice parish=currentParish;if(captured==null||parish==null)return;
        worker.submit(()->{try{var cached=snapshot(parish.id());Platform.runLater(()->{if(!closed&&!busy&&taskGeneration==generation&&store==captured){display(cached);controls();}});}catch(Exception ignored){/* Preserve the original operation error. */}});
    }
    private void changeParish(){
        if(store==null||v.parish.getValue()==null)return;Choice requested=v.parish.getValue();
        if(currentParish!=null&&!currentParish.id().equals(requested.id())){
            loading=true;v.parish.setValue(currentParish);loading=false;protectForm(()->openParish(requested));
        }else openParish(requested);
    }
    private record ContextLoaded(Snapshot snapshot,boolean prepared){}
    private void openParish(Choice selected){openParish(selected,true);}
    private void openParish(Choice selected,boolean refreshAfter){
        v.clearSection();loading=true;v.parish.setValue(selected);loading=false;currentParish=selected;catalog=null;
        loading=true;v.type.getItems().clear();v.plan.getItems().clear();v.schedule.getItems().clear();v.payment.getItems().clear();loading=false;reset();
        v.demandRows.clear();v.activityRows.clear();
        run(()->{
            boolean prepared=false;
            if(!store.workspaceReady(selected.id())){
                if(api==null)throw new IllegalStateException("Connectez-vous à Internet pour préparer cette paroisse.");
                var data=WorkspaceBootstrap.fetch(api,session,selected.id());
                store.installWorkspace(data.session(),store.get("parishes"),selected.id(),data);prepared=true;
            }
            store.selectWorkspace(selected.id());
            return new ContextLoaded(snapshot(selected.id()),prepared);
        },s->{display(s.snapshot());if(api!=null&&refreshAfter&&!s.prepared())refresh();});
    }
    private void display(Snapshot s){
        boolean dirty=isDirty();String oldType=id(v.type),oldPlan=id(v.plan),oldSchedule=id(v.schedule),oldPayment=id(v.payment);
        if(!Objects.equals(catalog,s.catalogue())){
            catalog=s.catalogue();loading=true;
            setChoices(v.type,catalog.path("types"),"libelle");if(dirty||!oldType.isBlank())choose(v.type,oldType);
            setChoices(v.schedule,catalog.path("horaires"),"libelle");if(dirty||!oldSchedule.isBlank())choose(v.schedule,oldSchedule);
            setChoices(v.payment,com.missanye.desktop.model.DesktopPaymentPolicy.choices(catalog.path("paiements")),"libelle");v.payment.setPromptText("Espèces indisponibles : actualisez le catalogue");if(dirty||!oldPayment.isBlank())choose(v.payment,oldPayment);
            fillPlans();if(dirty||!oldPlan.isBlank())choose(v.plan,oldPlan);loading=false;price();v.catalogue(catalog);if(!dirty)firstAvailableDay();calendarChanged(!dirty);
        }
        if(s.session().path("user").path("id").asText().equals(store.owner())){session=s.session();if(parishMode)v.session.setText(identity(session));}
        if(!dirty)cleanForm=formData();
        String demandSelection=selectedKey(v.demands,"publicId"),activitySelection=selectedKey(v.outbox,"id");
        // Une demande saisie ici change d'identifiant une fois envoyée ; sa référence permet de garder la même fiche ouverte.
        String openReference=selectedKey(v.demands,"localReference");
        var demands=new ArrayList<Row>();for(var d:s.demands()){demands.add(new Row(d,description(d)));if(!openReference.isBlank()&&openReference.equals(d.path("localReference").asText()))demandSelection=d.path("publicId").asText();}
        v.keepDemand(demandSelection);v.demandRows.setAll(demands);restoreSelection(v.demands,"publicId",demandSelection);
        var activities=new ArrayList<Row>();for(var e:s.entries())if(!"ARCHIVED".equals(e.path("state").asText())) {
            JsonNode p=e.path("payload");String associated=p.path("paroissePublicId").asText(e.path("parish").asText());
            if(associated.isBlank() || associated.equals(parish()))activities.add(new Row(e,ScreenFormats.kind(e.path("kind").asText())+", "+ScreenFormats.state(e.path("state").asText())));
        }
        v.activityRows.setAll(activities);restoreSelection(v.outbox,"id",activitySelection);updateActions();
    }
    private String selectedKey(TableView<Row> table,String field){var row=table.getSelectionModel().getSelectedItem();return row==null?"":row.data().path(field).asText();}
    private void restoreSelection(TableView<Row> table,String field,String key){table.getSelectionModel().clearSelection();if(key.isBlank())return;for(var row:table.getItems())if(key.equals(row.data().path(field).asText())){table.getSelectionModel().select(row);break;}}
    private boolean hasPermission(String permission){if(session!=null)for(var p:session.path("user").path("permissions"))if(permission.equals(p.asText()))return true;return false;}
    private void updateActions(){
        if(session!=null){
            boolean edit=hasPermission("demand:edit"),work=edit||hasPermission("payment:manage")||hasPermission("demand:validate")||hasPermission("demand:delete");
            for(var node:List.of(v.finalizeRequest,v.save,v.fresh,v.edit,v.queue,v.returnToDraft))show(node,edit);for(var node:List.of(v.retry,v.archive))show(node,work);
            v.permit("homeRequest",edit);v.permit("printIntention",hasPermission("demand:read"));v.permit("validate",hasPermission("demand:validate"));v.permit("cash",hasPermission("payment:manage"));
            for(var entry:com.missanye.desktop.admin.ParishModules.MENU)v.permit(entry.button(),entry.modules().stream().anyMatch(id->hasPermission(com.missanye.desktop.admin.ParishModules.reading(id))));v.refreshNavigation();
            // L'envoi est automatique : aucun réglage à comprendre au quotidien.
            if(parishMode){show(v.sync,false);v.auto.setVisible(false);v.auto.setManaged(false);v.auto.setSelected(work);}
        }

        v.checkout.setVisible(false);v.checkout.setManaged(false);v.reconcile.setVisible(false);v.reconcile.setManaged(false);
        boolean ready=store!=null&&!busy;var demand=v.demands.getSelectionModel().getSelectedItem();var activity=v.outbox.getSelectionModel().getSelectedItem();
        boolean paid=demand!=null&&"PAYE".equals(demand.data().path("statutPaiement").asText());
        v.correct.setDisable(!ready||demand==null||demand.data().path("localPending").asBoolean()||!hasPermission("demand:edit"));
        v.validate.setDisable(!ready||demand==null||!hasPermission("demand:validate")||!demand.data().path("validationRequise").asBoolean()||demand.data().path("localDecisionRecorded").asBoolean()||demand.data().path("localReconciliationRequired").asBoolean());
        v.remove.setDisable(!ready||demand==null||paid||demand.data().path("localPending").asBoolean()||!hasPermission("demand:delete"));
        boolean waiting=demand!=null&&v.activityRows.stream().anyMatch(row->Set.of("PENDING","BLOCKED").contains(row.data().path("state").asText())&&!("VALIDATE_DEMANDE".equals(row.data().path("kind").asText())&&"VALIDEE".equals(row.data().path("payload").path("statut").asText()))&&demand.data().path("publicId").asText().equals(row.data().path("payload").path("demandePublicId").asText()));
        v.cash.setDisable(!ready||demand==null||paid||demand.data().path("localCashReceived").asBoolean()||waiting||!hasPermission("payment:manage")||(demand.data().has("paiementDisponible")&&!demand.data().path("paiementDisponible").asBoolean()));
        if(ready||demand==null)demandStep(demand==null?null:demand.data(),paid,waiting);
        v.printIntention.setDisable(!ready||!hasPermission("demand:read"));v.copyActions.setDisable(!ready||demand==null);
        v.receipt.setDisable(!ready||demand==null);v.checkout.setDisable(true);v.reconcile.setDisable(true);
        boolean financial=activity!=null&&("CASH_PAYMENT".equals(activity.data().path("kind").asText())||v.activityRows.stream().anyMatch(row->"CASH_PAYMENT".equals(row.data().path("kind").asText())&&(activity.data().path("id").asText().equals(row.data().path("localRequestId").asText())||activity.data().path("id").asText().equals(row.data().path("dependsOn").asText()))));
        String state=activity==null?"":activity.data().path("state").asText();boolean editable=activity!=null&&!financial&&"CREATE_DEMANDE".equals(activity.data().path("kind").asText())&&(state.equals("DRAFT")||state.equals("REJECTED"));
        v.queue.setDisable(!ready||!state.equals("DRAFT")||!hasPermission("demand:edit"));v.edit.setDisable(!ready||!editable);v.archive.setDisable(!ready||financial||!(state.equals("DRAFT")||state.equals("REJECTED")));v.retry.setDisable(!ready||api==null||!state.equals("BLOCKED"));v.returnToDraft.setDisable(!ready||activity==null||activity.data().has("localSnapshot")||!state.equals("PENDING")||!"CREATE_DEMANDE".equals(activity.data().path("kind").asText())||activity.data().path("attempts").asInt()!=0);
        // Seules les actions utiles à la ligne choisie sont proposées ; pendant un traitement, rien ne bouge.
        if(ready&&activity!=null){
            boolean edit=hasPermission("demand:edit"),work=edit||hasPermission("payment:manage")||hasPermission("demand:validate")||hasPermission("demand:delete");
            show(v.queue,edit&&state.equals("DRAFT"));show(v.edit,edit&&editable);show(v.returnToDraft,edit&&!v.returnToDraft.isDisabled());show(v.retry,work&&state.equals("BLOCKED"));show(v.archive,work&&!v.archive.isDisabled());
        }
    }
    /** Un seul geste mis en avant : accepter, puis encaisser, puis imprimer le reçu. */
    private void demandStep(JsonNode demand,boolean paid,boolean waiting){
        boolean prints=hasPermission("invoice:read")||hasPermission("receipt:manage"),cashier=hasPermission("payment:manage");
        boolean answer=demand!=null&&!v.validate.isDisabled()&&ScreenFormats.toAnswer(demand),collect=demand!=null&&!v.cash.isDisabled()&&ScreenFormats.toCollect(demand);
        show(v.validate,answer);show(v.cash,cashier&&collect);show(v.receipt,prints);show(v.correct,!v.correct.isDisabled());show(v.remove,!v.remove.isDisabled());
        if(demand==null)return;boolean settled=paid||demand.path("localCashReceived").asBoolean();
        v.cash.setText("Encaisser "+ScreenFormats.money(demand.path("montant")));v.receipt.getStyleClass().removeAll("primary-button","secondary-button");v.receipt.getStyleClass().add(settled?"primary-button":"secondary-button");v.receipt.setText(settled?"Imprimer le reçu":"Imprimer un justificatif");
        String title=settled?"Payée":ScreenFormats.toAnswer(demand)?"À accepter ou à refuser":ScreenFormats.toCollect(demand)?"Reste à payer":ScreenFormats.step(demand);
        String hint=settled?null:demand.path("localReconciliationRequired").asBoolean()?"Un envoi de cette demande est à corriger. Voyez « Brouillons et envois ».":!cashier?null:waiting?"Encaissement impossible pour l’instant : un enregistrement de cette demande attend d’être envoyé.":ScreenFormats.toAnswer(demand)?"Cette demande doit être acceptée avant l’encaissement.":collect?"En espèces, à votre nom. Vous imprimez ensuite le reçu.":ScreenFormats.toCollect(demand)?"Cette demande ne peut pas être encaissée pour le moment.":null;
        v.nextStep(title,demand.path("montant"),hint);
    }
    private static void show(Button button,boolean visible){button.setVisible(visible);button.setManaged(visible);}
    /** Dit en clair où en est l'opération, ou ce qu'il faut corriger. */
    private static String progress(JsonNode entry){return switch(entry.path("state").asText()){
        case "DRAFT"->"La saisie n’est pas terminée.";case "PENDING"->"Bien enregistré sur cet ordinateur. L’envoi est automatique, vous n’avez rien à faire.";case "SENT"->"Bien envoyé. Tout est à jour.";
        case "BLOCKED"->"L’envoi est bloqué. Réessayez, ou contactez votre administrateur.";case "SUPERSEDED"->"Remplacé par une version corrigée.";default->"À corriger avant un nouvel envoi.";};}
    private void mutate(String kind){try{
        requirePermission(switch(kind){case "UPDATE_INTENTION"->"demand:edit";case "VALIDATE_DEMANDE"->"demand:validate";default->"demand:delete";});
        var d=selected(v.demands);String text=null,decision=null;
        if("UPDATE_INTENTION".equals(kind)){var value=editIntention(d.path("intention").asText());if(value.isEmpty())return;text=value.get();}
        else if("VALIDATE_DEMANDE".equals(kind)){var value=decide(d);if(value.isEmpty())return;decision=value.get();}
        else if(!confirm("Supprimer cette demande ?",ScreenFormats.summary(d,catalog),"Supprimer la demande",true))return;
        if("REJETEE".equals(decision)&&!confirm("Refuser cette demande ?",ScreenFormats.summary(d,catalog),"Refuser la demande",true))return;
        if("VALIDATE_DEMANDE".equals(kind)&&d.path("publicId").asText().startsWith("local:")){
            String local=d.path("localRequestId").asText(),chosen=decision,context=parish();run(()->{new LocalRequestService(store).decide(local,chosen);return snapshot(context);},s->{display(s);v.status.setText("Votre réponse est enregistrée.");});return;
        }
        String intention=text,statut=decision,parish=parish();run(()->{store.queueMutation(kind,d,intention,statut);return snapshot(parish);},s->{display(s);v.status.setText("C’est enregistré. L’envoi est automatique.");});
    }catch(Exception e){v.error(e.getMessage());}}
    private String description(JsonNode d){return ScreenFormats.faithful(d)+", "+ScreenFormats.step(d);}
    private void setChoices(ComboBox<Choice> box,JsonNode values,String label){box.getItems().clear();for(var value:values)if(value.path("isActive").asBoolean(true) && !value.path("statusDel").asBoolean()){String text=value.path(label).asText(value.path("publicId").asText());if(label.equals("nomForfait"))text+=" · "+switch(value.path("natureForfait").asText("NORMALE")){case "DOMINICALE"->"Dominicale";case "SPECIALE"->"Spéciale";default->"Ordinaire";}+" · "+ScreenFormats.money(value.path("montantForfait"));if(value.has("heureCelebration"))text=ScreenFormats.hour(value.path("heureCelebration").asText())+(text.isBlank()?"":", "+text);box.getItems().add(new Choice(value.path("publicId").asText(),text,value));}if(!box.getItems().isEmpty())box.getSelectionModel().selectFirst();}
    private boolean manualPlanChoice;
    private final com.missanye.desktop.service.DataRevision dataRevision=new com.missanye.desktop.service.DataRevision();
    private void fillPlans(){if(catalog==null || v.type.getValue()==null){v.plan.getItems().clear();return;}setChoices(v.plan,catalog.path("forfaits").path(v.type.getValue().id()),"nomForfait");price();}
    private void adaptDateToPlan(){
        if(catalog==null||v.type.getValue()==null||v.plan.getValue()==null)return;
        scheduling=true;
        try{var type=v.type.getValue().data();var plan=v.plan.getValue().data();
            if(plan.path("nombreCelebration").asInt(1)==1&&v.date.getValue()!=null&&(planner.schedules(catalog.path("horaires"),v.date.getValue(),type,plan).isEmpty()&&!com.missanye.desktop.model.CelebrationPlanner.customAllowed(type,plan)))
                v.date.setValue(planner.nextAllowedDate(v.date.getValue(),type,plan,catalog.path("horaires")));
        }catch(IllegalArgumentException invalid){v.slotsSummary.setText(invalid.getMessage());}
        finally{scheduling=false;}
    }
    private void calendarChanged(boolean regenerate){
        if(loading||scheduling||catalog==null||v.type.getValue()==null||v.plan.getValue()==null||v.date.getValue()==null)return;
        scheduling=true;
        try{
            var type=v.type.getValue().data();var plan=v.plan.getValue().data();
            var preferred=regenerate&&!manualPlanChoice?planner.preferredPlan(catalog.path("forfaits").path(id(v.type)),plan,catalog.path("horaires"),v.date.getValue(),id(v.schedule)):plan;
            if(!preferred.path("publicId").asText().equals(id(v.plan))){choose(v.plan,preferred.path("publicId").asText());plan=preferred;price();v.planNotice("Tarif de ce jour-là : "+v.plan.getValue().label()+".");}else if(regenerate)v.planNotice(null);
            boolean custom=com.missanye.desktop.model.CelebrationPlanner.customAllowed(type,plan);v.customTime(custom);
            String selected=id(v.schedule);var options=planner.schedules(catalog.path("horaires"),v.date.getValue(),type,plan);var rows=json.createArrayNode();options.forEach(rows::add);setChoices(v.schedule,rows,"libelle");for(var choice:v.schedule.getItems())if(choice.id().equals(selected)){v.schedule.setValue(choice);break;}
            if(regenerate){
                var dates=plan.path("nombreCelebration").asInt(1)==1?List.of(v.date.getValue()):planner.dates(v.date.getValue(),type,plan);
                v.extraDates.getItems().setAll(dates.stream().skip(1).toList());var slots=json.createArrayNode();
                for(var date:dates){var slot=slots.addObject().put("date",date.toString());var available=planner.schedules(catalog.path("horaires"),date,type,plan);var chosen=available.stream().filter(h->id(v.schedule).equals(h.path("publicId").asText())).findFirst().orElse(available.isEmpty()?null:available.get(0));if(chosen!=null)slot.put("horairePublicId",chosen.path("publicId").asText());}
                configuredSlots=slots;v.slotsSummary.setText(dates.size()==1?"":dates.size()+" messes, aux heures de la paroisse. Vous pouvez choisir l’heure de chacune.");
            }
            if(options.isEmpty()&&!custom)v.slotsSummary.setText("Aucune messe possible ce jour-là. Choisissez un autre jour.");
        }catch(IllegalArgumentException invalid){v.slotsSummary.setText(invalid.getMessage());v.status.setText(invalid.getMessage());configuredSlots=null;}
        finally{scheduling=false;v.calendar.refresh();}
    }
    /** Un jour est proposé s'il a une messe compatible ; pour une messe simple, le tarif suit ensuite le jour choisi. */
    private boolean dayAvailable(LocalDate day){
        if(catalog==null||v.type.getValue()==null||v.plan.getValue()==null)return false;
        var type=v.type.getValue().data();var plan=v.plan.getValue().data();var hours=catalog.path("horaires");
        if(plan.path("nombreCelebration").asInt(1)>1)return allowed(type,plan,hours,day);
        if("SPECIALE".equals(plan.path("natureForfait").asText()))return allowed(type,plan,hours,day)&&(com.missanye.desktop.model.CelebrationPlanner.customAllowed(type,plan)||!planner.schedules(hours,day,type,plan).isEmpty());
        for(var other:v.plan.getItems()){
            var choice=other.data();if(choice.path("nombreCelebration").asInt(1)!=1||"SPECIALE".equals(choice.path("natureForfait").asText())&&planner.programme(hours,day).stream().noneMatch(h->"SPECIALE".equals(h.path("natureHonoraire").asText())))continue;
            if(allowed(type,choice,hours,day)&&!planner.schedules(hours,day,type,choice).isEmpty())return true;
        }return false;
    }
    private boolean allowed(JsonNode type,JsonNode plan,JsonNode hours,LocalDate day){try{return planner.allowedStart(type,plan,hours,day);}catch(IllegalArgumentException incompatible){return false;}}
    /** Le formulaire s'ouvre sur un jour où une messe est vraiment possible. */
    private void firstAvailableDay(){
        LocalDate start=v.date.getValue();if(start==null||dayAvailable(start))return;
        for(int i=1;i<=90;i++)if(dayAvailable(start.plusDays(i))){scheduling=true;try{v.date.setValue(start.plusDays(i));}finally{scheduling=false;}return;}
    }
    private boolean receivesCash(){return hasPermission("payment:manage")&&v.plan.getValue()!=null&&!"SPECIALE".equals(v.plan.getValue().data().path("natureForfait").asText());}
    private void requirePermission(String permission){
        if(session!=null)for(var p:session.path("user").path("permissions"))if(permission.equals(p.asText()))return;
        throw new IllegalArgumentException("Vous ne disposez pas des droits nécessaires pour cette action.");
    }
    private void severalDates(){v.severalDates(!v.extraDates.getItems().isEmpty()||(v.plan.getValue()!=null&&v.plan.getValue().data().path("nombreCelebration").asInt(1)>1));}
    private void price(){
        severalDates();var plan=v.plan.getValue();v.price.setText(plan==null?"Aucun tarif disponible":ScreenFormats.money(plan.data().path("montantForfait")));
        v.offer(plan==null?"":plan.data().path("nomForfait").asText(plan.label()),plan!=null&&"SPECIALE".equals(plan.data().path("natureForfait").asText()));v.finalizeRequest.setText(receivesCash()?"Enregistrer et encaisser":"Enregistrer la demande");
    }
    private void reset(){manualPlanChoice=false;editing=null;correcting=null;configuredSlots=null;v.slotsSummary.setText("");v.planNotice(null);v.clearProblems();v.surname.clear();v.firstname.clear();v.phone.clear();v.email.clear();v.courier.clear();v.intention.clear();v.extraDates.getItems().clear();v.customTime.clear();v.date.setValue(LocalDate.now().plusDays(2));v.date.getEditor().setText(v.date.getConverter().toString(v.date.getValue()));v.openOffer(false);v.openMore(false);if(catalog!=null&&!loading){usualOffer();firstAvailableDay();}v.additionalDate.setValue(v.date.getValue().plusDays(1));calendarChanged(true);cleanForm=formData();}
    /** Après une neuvaine ou une messe spéciale, la saisie suivante repart de la demande habituelle. */
    private void usualOffer(){if(v.type.getItems().isEmpty())return;loading=true;try{v.type.getSelectionModel().selectFirst();fillPlans();}finally{loading=false;}}
    private String required(ComboBox<Choice> box,String label){if(box.getValue()==null)throw new IllegalArgumentException(label+" obligatoire.");return box.getValue().id();}
    private String id(ComboBox<Choice> choice){return choice.getValue()==null?"":choice.getValue().id();}
    private ObjectNode formData(){
        var p=json.createObjectNode().put("paroissePublicId",currentParish==null?"":currentParish.id()).put("typeDemandePublicId",id(v.type)).put("forfaitTarifPublicId",id(v.plan)).put("typePaiementPublicId",id(v.payment)).put("horairePublicId",id(v.schedule));
        LocalDate first=null;String typedDate=v.date.getEditor().getText();
        try{if(typedDate!=null&&!typedDate.isBlank())first=v.date.getConverter().fromString(typedDate);}catch(Exception invalid){p.put("_invalidDateText",typedDate);}
        p.put("nomFidele",v.surname.getText()).put("prenomFidele",v.firstname.getText()).put("telFidele",v.phone.getText().trim()).put("emailFidele",v.email.getText().trim()).put("nomCoursier",v.courier.getText()).put("intention",v.intention.getText()).put("dateDebut",first==null?"":first.toString()).put("_customTimeText",v.customTime.getText());
        p.put("_expectedCelebrations",v.plan.getValue()==null?0:v.plan.getValue().data().path("nombreCelebration").asInt(1));
        var dates=new TreeSet<LocalDate>();if(first!=null)dates.add(first);dates.addAll(v.extraDates.getItems());var list=p.putArray("datesCelebration");dates.forEach(d->list.add(d.toString()));
        if(configuredSlots!=null){var slots=configuredSlots.deepCopy();for(var slot:slots)if(first!=null&&first.toString().equals(slot.path("date").asText())){var row=(ObjectNode)slot;row.remove(List.of("horairePublicId","heurePersonnalisee"));if(!v.customTime.getText().isBlank())row.put("heurePersonnalisee",v.customTime.getText().trim());else if(v.schedule.getValue()!=null)row.put("horairePublicId",id(v.schedule));}p.set("celebrationSlots",slots);}return p;
    }
    public boolean isDirty(){return store!=null&&cleanForm!=null&&!cleanForm.equals(formData());}
    public void requestClose(Runnable close){if(busy){v.status.setText("Une opération est en cours. Attendez sa fin avant de fermer l'application.");return;}protectForm(close);}
    private void protectForm(Runnable next){
        if(busy||closed||(administration!=null&&!administration.mayClose()))return;if(!isDirty()){next.run();return;}
        var save=new ButtonType("Garder en brouillon",ButtonBar.ButtonData.OK_DONE);var discard=new ButtonType("Tout effacer",ButtonBar.ButtonData.NO);
        var dialog=v.decorate(new Alert(Alert.AlertType.CONFIRMATION,"La demande en cours de saisie n’est pas enregistrée.",save,discard,ButtonType.CANCEL));dialog.setTitle("Conserver votre travail");dialog.setHeaderText("Garder votre saisie ?");
        var answer=dialog.showAndWait().orElse(ButtonType.CANCEL);if(answer==save)saveDraft(next);else if(answer==discard){reset();next.run();}
    }
    private LocalTime parseTime(String value){try{return LocalTime.parse(value);}catch(java.time.format.DateTimeParseException e){throw new IllegalArgumentException("Heure à corriger, par exemple 06:30.");}}
    private void addDate(){
        LocalDate selected=v.additionalDate.getValue();
        if(selected==null){v.error("Choisissez une date de célébration.");return;}
        if(selected.equals(v.date.getValue())||v.extraDates.getItems().contains(selected)){v.error("Cette date est déjà sélectionnée.");return;}
        if(v.extraDates.getItems().size()>=29){v.error("Une demande peut comporter au maximum 30 célébrations.");return;}
        v.clearError();v.extraDates.getItems().add(selected);javafx.collections.FXCollections.sort(v.extraDates.getItems());v.additionalDate.setValue(selected.plusDays(1));
    }
    private Optional<String> editIntention(String original){
        var dialog=v.decorate(new Dialog<String>());dialog.setTitle("Corriger l'intention");dialog.setHeaderText("Corriger l’intention");
        var text=new TextArea(original);text.setId("intentionEditorText");text.setWrapText(true);text.setPrefRowCount(5);var hint=new Label();hint.setId("intentionLength");
        dialog.getDialogPane().setContent(new javafx.scene.layout.VBox(12,text,hint));
        var apply=new ButtonType("Enregistrer la correction",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE),apply);
        Runnable validate=()->{int length=text.getText().trim().length();hint.setText(length<10?"Encore "+(10-length)+" caractères au minimum.":length>500?"Trop long de "+(length-500)+" caractères.":"Ce que le prêtre lira pendant la messe.");dialog.getDialogPane().lookupButton(apply).setDisable(length<10||length>500);};
        text.textProperty().addListener((o,a,b)->validate.run());validate.run();dialog.setResultConverter(button->button==apply?text.getText().trim():null);return dialog.showAndWait();
    }
    private String slotCount(){int size=configuredSlots.size();return size<=1?"":size+" messes, avec l’heure choisie pour chacune.";}
    private void configureSlots(){try{
        if(v.date.getValue()==null)throw new IllegalArgumentException("Date obligatoire");
        var dates=new TreeSet<LocalDate>();dates.add(v.date.getValue());dates.addAll(v.extraDates.getItems());
        if(dates.size()>30)throw new IllegalArgumentException("30 dates au maximum.");
        var dialog=v.decorate(new Dialog<ArrayNode>());dialog.setTitle("Heure de chaque messe");dialog.setHeaderText("L’heure de chaque messe");
        var apply=new ButtonType("Garder ces heures",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE),apply);
        var grid=new javafx.scene.layout.GridPane();grid.setHgap(12);grid.setVgap(12);
        boolean allowCustom=com.missanye.desktop.model.CelebrationPlanner.customAllowed(v.type.getValue().data(),v.plan.getValue().data());
        for(double percent:allowCustom?new double[]{34,38,28}:new double[]{40,60}){var column=new javafx.scene.layout.ColumnConstraints();column.setPercentWidth(percent);grid.getColumnConstraints().add(column);}
        grid.addRow(0,heading("Jour"),heading("Messe"));if(allowCustom)grid.add(heading("Ou une autre heure"),2,0);
        var choices=new ArrayList<ComboBox<Choice>>();var hours=new ArrayList<TextField>();int row=1;
        for(var date:dates){var box=new ComboBox<Choice>();box.setMaxWidth(Double.MAX_VALUE);box.setMinWidth(0);var available=json.createArrayNode();planner.schedules(catalog.path("horaires"),date,v.type.getValue().data(),v.plan.getValue().data()).forEach(available::add);setChoices(box,available,"libelle");var time=new TextField(v.customTime.getText());time.setId("slotTime"+(row-1));time.setMinWidth(0);time.setPromptText("Ex. 06:30");time.setDisable(!allowCustom);if(!allowCustom)time.clear();grid.addRow(row,new Label(ScreenFormats.day(date)),box);if(allowCustom)grid.add(time,2,row);row++;choices.add(box);hours.add(time);}
        var error=new Label();error.setId("slotValidation");error.getStyleClass().add("error-message");dialog.getDialogPane().setContent(new javafx.scene.layout.VBox(12,grid,error));
        ArrayNode[] prepared={null};int[] current={0};dialog.getDialogPane().lookupButton(apply).addEventFilter(javafx.event.ActionEvent.ACTION,event->{
            try{var slots=json.createArrayNode();int i=0;for(var date:dates){current[0]=i;var slot=slots.addObject().put("date",date.toString());String time=hours.get(i).getText().trim();if(!time.isBlank()){if(!com.missanye.desktop.model.CelebrationPlanner.customAllowed(v.type.getValue().data(),v.plan.getValue().data()))throw new IllegalArgumentException("Heure personnalisée réservée aux demandes spéciales autorisées.");slot.put("heurePersonnalisee",parseTime(time).toString());}else slot.put("horairePublicId",required(choices.get(i),"Horaire du "+ScreenFormats.date(date.toString())));i++;}prepared[0]=slots;}
            catch(Exception invalid){event.consume();String problem=ScreenFormats.date(new ArrayList<>(dates).get(current[0]).toString())+" : "+ScreenFormats.lower(invalid.getMessage());error.setText(problem);
                // L'en-tête reste visible même avec trente dates : l'erreur y est lisible et le champ fautif reçoit le curseur.
                dialog.setHeaderText(problem);var field=hours.get(current[0]);if(!field.isDisabled()){if(!field.getStyleClass().contains("field-invalid"))field.getStyleClass().add("field-invalid");field.requestFocus();}
                if(dialog.getDialogPane().getContent() instanceof ScrollPane scroll)scroll.setVvalue((double)current[0]/Math.max(1,dates.size()-1));}
        });dialog.setResultConverter(button->button==apply?prepared[0]:null);
        var result=dialog.showAndWait();if(result.isPresent()){configuredSlots=result.get();var first=configuredSlots.get(0);v.customTime.setText(first.path("heurePersonnalisee").asText());choose(v.schedule,first.path("horairePublicId").asText());v.slotsSummary.setText(slotCount());}
    }catch(Exception e){v.error(e.getMessage());}}
    /** Dernière relecture : tout ce que le secrétariat a saisi, dans l'ordre utile. */
    private String recap(){
        var request=RequestValidation.forSubmission(formData());String email=request.path("emailFidele").asText();
        String hours=configuredSlots!=null&&v.extraDates.getItems().size()>0?"":!v.customTime.getText().isBlank()?" à "+ScreenFormats.hour(v.customTime.getText().trim()):v.schedule.getValue()==null?"":" à "+ScreenFormats.hour(v.schedule.getValue().data().path("heureCelebration").asText());
        return request.path("intention").asText()+"\n\n"+ScreenFormats.faithful(request)+", "+request.path("telFidele").asText()+(email.isBlank()?"":", "+email)
            +"\n"+(ScreenFormats.days(request).size()==1?ScreenFormats.longDay(ScreenFormats.days(request).get(0)):ScreenFormats.mass(request,catalog,true))+hours+"\n"+v.plan.getValue().data().path("nomForfait").asText()+", "+ScreenFormats.money(v.plan.getValue().data().path("montantForfait"));
    }
    /** Une seule fenêtre : relire, puis dire si l'argent est reçu. Vide si la personne revient à la saisie. */
    private Optional<Boolean> confirmRequest(int amount){
        String sum=ScreenFormats.money(json.getNodeFactory().numberNode(amount));
        if(!receivesCash())return confirm("Enregistrer cette demande ?",recap(),"Enregistrer la demande",false)?Optional.of(false):Optional.empty();
        var received=new ButtonType("Oui, encaisser",ButtonBar.ButtonData.OK_DONE);var later=new ButtonType("Enregistrer sans encaisser",ButtonBar.ButtonData.NO);var back=new ButtonType("Revenir",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=v.decorate(new Alert(Alert.AlertType.CONFIRMATION,recap(),received,later,back));dialog.setTitle("Vérifiez la demande");dialog.setHeaderText("Avez-vous reçu "+sum+" en espèces ?");dialog.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        var answer=dialog.showAndWait().orElse(back);return answer==received?Optional.of(true):answer==later?Optional.of(false):Optional.empty();
    }
    private record Finalized(Snapshot snapshot,String requestId,boolean cashed,String cashProblem){}
    private void finalizeForm(){try{
        v.showAction("formError",false);
        requirePermission("demand:edit");var data=formData();RequestValidation.forSubmission(data);String id=editing,context=parish();
        if(correcting!=null)throw new IllegalArgumentException("Gardez d’abord cette correction en brouillon.");
        int confirmedAmount=v.plan.getValue().data().path("montantForfait").decimalValue().intValueExact();
        var answer=confirmRequest(confirmedAmount);if(answer.isEmpty())return;boolean cashNow=answer.get();
        run(()->{
            var service=new LocalRequestService(store);String request=service.finalizePayload(id,data,confirmedAmount).path("localRequestId").asText(),problem=null;
            // La demande est déjà enregistrée : un encaissement refusé ne doit pas la faire saisir une seconde fois.
            if(cashNow)try{service.receiveCash(request);}catch(Exception failure){problem=OperationErrors.message(failure);}
            return new Finalized(snapshot(context),request,cashNow&&problem==null,problem);
        },result->{
            display(result.snapshot());reset();for(var row:v.demandRows)if(result.requestId().equals(row.data().path("localRequestId").asText())){v.showDemand(row.data());break;}
            if(result.cashProblem()!=null)v.error("La demande est enregistrée, mais pas l’encaissement. "+result.cashProblem());
            else v.status.setText(result.cashed()?"Demande enregistrée et encaissée. Vous pouvez imprimer le reçu.":"Demande enregistrée.");
        });
    }catch(Exception failure){v.error(failure.getMessage());}}
    private void save(){saveDraft(null);}
    private void saveDraft(Runnable next){try{
        if(parishMode)requirePermission("demand:edit");
        parish();var data=formData();String id=editing,rejected=correcting,context=parish();
        run(()->{if(rejected!=null)store.correctDraft(rejected,data);else store.draft(id,data);return snapshot(context);},s->{display(s);reset();v.tabs.getSelectionModel().select(2);v.status.setText("Brouillon gardé. Vous pourrez le terminer plus tard.");if(next!=null)next.run();});
    }catch(Exception e){v.error(e.getMessage());}}
    private JsonNode selected(TableView<Row> list){if(list.getSelectionModel().getSelectedItem()==null)throw new IllegalArgumentException("Sélectionnez une ligne.");return list.getSelectionModel().getSelectedItem().data();}
    private boolean confirm(String text){return confirm(null,text,"Confirmer",false);}
    private boolean confirm(String title,String text,String action,boolean danger){
        var accept=new ButtonType(action,ButtonBar.ButtonData.OK_DONE);var cancel=new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=v.decorate(new Alert(Alert.AlertType.CONFIRMATION,text,cancel,accept));dialog.setTitle("Confirmer votre action");dialog.setHeaderText(title);dialog.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        var button=(Button)dialog.getDialogPane().lookupButton(accept);button.setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        if(danger){button.getStyleClass().add("danger-button");button.setDefaultButton(false);((Button)dialog.getDialogPane().lookupButton(cancel)).setDefaultButton(true);}
        return dialog.showAndWait().orElse(cancel)==accept;
    }
    /** Un bouton par décision : la demande est affichée, rien n'est présélectionné. */
    private Optional<String> decide(JsonNode demand){
        var validate=new ButtonType("Accepter la demande",ButtonBar.ButtonData.YES);var reject=new ButtonType("Refuser la demande",ButtonBar.ButtonData.NO);var cancel=new ButtonType("Annuler",ButtonBar.ButtonData.CANCEL_CLOSE);
        var dialog=v.decorate(new Alert(Alert.AlertType.CONFIRMATION,ScreenFormats.summary(demand,catalog),validate,reject,cancel));dialog.setTitle("Répondre à la demande");dialog.setHeaderText("Accepter ou refuser cette demande ?");dialog.getDialogPane().setMinHeight(javafx.scene.layout.Region.USE_PREF_SIZE);
        dialog.getDialogPane().lookupButton(validate).getStyleClass().add("primary-button");((Button)dialog.getDialogPane().lookupButton(validate)).setDefaultButton(false);dialog.getDialogPane().lookupButton(reject).getStyleClass().add("danger-button");
        for(var type:List.of(validate,reject))((Button)dialog.getDialogPane().lookupButton(type)).setMinWidth(javafx.scene.layout.Region.USE_PREF_SIZE);
        var answer=dialog.showAndWait().orElse(cancel);return answer==validate?Optional.of("VALIDEE"):answer==reject?Optional.of("REJETEE"):Optional.empty();
    }
    private void queue(){try{requirePermission("demand:edit");var selected=selected(v.outbox);RequestValidation.forSubmission(selected.path("payload"));String id=selected.path("id").asText(),parish=parish();JsonNode quote=json.missingNode();for(var candidate:catalog.path("forfaits").path(selected.path("payload").path("typeDemandePublicId").asText()))if(candidate.path("publicId").asText().equals(selected.path("payload").path("forfaitTarifPublicId").asText()))quote=candidate.path("montantForfait");if(!quote.isNumber())throw new IllegalArgumentException("Le tarif doit être actualisé avant d’enregistrer cette demande.");int confirmedAmount=quote.decimalValue().intValueExact();if(!confirm("Enregistrer cette demande ?","Montant à payer : "+ScreenFormats.money(quote),"Enregistrer la demande",false))return;run(()->{new LocalRequestService(store).finalizeDraft(id,confirmedAmount);return snapshot(parish);},s->{display(s);v.status.setText("Demande enregistrée.");});}catch(Exception e){v.error(e.getMessage());}}
    private void returnToDraft(){try{
        var entry=selected(v.outbox);String id=entry.path("id").asText(),context=parish();
        if(!confirm("Remettre cette demande en brouillon ?","Elle ne sera plus envoyée tant que vous ne l’aurez pas enregistrée de nouveau.","Remettre en brouillon",false))return;
        run(()->{store.returnToDraft(id);return snapshot(context);},s->{display(s);v.status.setText("Demande remise en brouillon. Vous pouvez la modifier.");});
    }catch(Exception e){v.error(e.getMessage());}}
    private void retry(){try{
        if(api==null)throw new IllegalArgumentException("Une connexion est nécessaire pour réessayer l’envoi.");
        var selected=selected(v.outbox);String id=selected.path("id").asText(),context=parish();
        if(!confirm("Réessayer l’envoi maintenant ?","Rien ne sera enregistré en double.","Réessayer",false))return;
        run(()->{syncService().verifySession();store.retryBlocked(id);return snapshot(context);},this::display);
    }catch(Exception e){v.error(e.getMessage());}}
    private void archive(){try{String id=selected(v.outbox).path("id").asText(),parish=parish();if(!confirm("Retirer de la liste ?","Cette saisie n’a jamais été envoyée. Elle ne sera plus affichée.","Retirer",false))return;run(()->{store.archive(id);return snapshot(parish);},this::display);}catch(Exception e){v.error(e.getMessage());}}
    private void edit(){try{
        if(parishMode)requirePermission("demand:edit");
        var e=selected(v.outbox);String state=e.path("state").asText();
        if(!"CREATE_DEMANDE".equals(e.path("kind").asText())||!("DRAFT".equals(state)||"REJECTED".equals(state)))throw new IllegalArgumentException("Seuls les brouillons et demandes rejetées sont modifiables.");
        if(!parish().equals(e.path("payload").path("paroissePublicId").asText()))throw new IllegalArgumentException("Choisissez la paroisse correspondant à ce brouillon.");
        protectForm(()->loadDraft(e));
    }catch(Exception e){v.error(e.getMessage());}}
    private void loadDraft(JsonNode e){
        String state=e.path("state").asText();var p=e.path("payload");
        manualPlanChoice=true;loading=true;editing="DRAFT".equals(state)?e.path("id").asText():null;correcting="REJECTED".equals(state)?e.path("id").asText():null;choose(v.type,p.path("typeDemandePublicId").asText());fillPlans();choose(v.plan,p.path("forfaitTarifPublicId").asText());choose(v.schedule,p.path("horairePublicId").asText());choose(v.payment,p.path("typePaiementPublicId").asText());v.surname.setText(p.path("nomFidele").asText());v.firstname.setText(p.path("prenomFidele").asText());v.phone.setText(p.path("telFidele").asText());v.email.setText(p.path("emailFidele").asText());v.courier.setText(p.path("nomCoursier").asText());v.intention.setText(p.path("intention").asText());v.date.setValue(p.path("dateDebut").asText().isBlank()?null:LocalDate.parse(p.path("dateDebut").asText()));if(p.has("_invalidDateText"))v.date.getEditor().setText(p.path("_invalidDateText").asText());v.customTime.setText(p.path("_customTimeText").asText(p.path("heurePersonnalisee").asText("")));var extra=new ArrayList<String>();for(var d:p.path("datesCelebration"))if(!d.asText().equals(p.path("dateDebut").asText()))extra.add(d.asText());v.extraDates.getItems().setAll(extra.stream().map(LocalDate::parse).toList());configuredSlots=p.path("celebrationSlots").isArray()?(ArrayNode)p.path("celebrationSlots").deepCopy():null;v.slotsSummary.setText(configuredSlots==null?"":slotCount());v.openOffer(v.plan.getSelectionModel().getSelectedIndex()>0||v.type.getSelectionModel().getSelectedIndex()>0);if(!v.email.getText().isBlank()||!v.courier.getText().isBlank())v.openMore(true);v.tabs.getSelectionModel().select(0);loading=false;price();calendarChanged(false);cleanForm=formData();
    }
    private void choose(ComboBox<Choice> box,String id){box.setValue(null);for(var c:box.getItems())if(c.id().equals(id)){box.setValue(c);break;}}
    private void refresh(){if(api==null){if(reconnectPassword!=null)reconnect();return;}try{String parish=parish();run(()->{var sync=syncService();sync.catalogue(parish);sync.refresh(parish);return snapshot(parish);},s->{display(s);v.status.setText("Tout est à jour.");});}catch(Exception e){v.error(e.getMessage());}}
    private void synchronize(){synchronize(true);}
    private void synchronize(boolean force){
        if(api==null){if(reconnectPassword!=null)reconnect();return;}
        if(closed||busy||synchronizing||store==null)return;
        LocalStore expected=store;ApiClient client=api;String context=parish();String bound=parishMode?deployment.parishId():null;long epoch=authEpoch;
        synchronizing=true;controls();
        var task=new Task<String>(){protected String call()throws Exception{
            var sync=new SyncService(expected,client,bound,()->!closed&&!isCancelled()&&epoch==authEpoch);String result=sync.synchronize();
            if(!isCancelled()&&epoch==authEpoch){var revision=dataRevision.check(client,context);if(force||revision.changed()||settingsRefreshing){sync.catalogue(context);sync.refresh(context);dataRevision.acknowledge(revision);}}return result;
        }};syncTask=task;
        task.setOnSucceeded(event->{if(closed||store!=expected||epoch!=authEpoch)return;synchronizing=false;syncTask=null;transientFailures=0;automaticRetryAfter=0;if(settingsRefreshing){settingsRefreshing=false;dataMessage.setText("Tout est à jour.");}controls();reloadView(taskGeneration);});
        task.setOnFailed(event->{
            if(closed||store!=expected||epoch!=authEpoch)return;synchronizing=false;syncTask=null;Throwable failure=task.getException();if(settingsRefreshing){settingsRefreshing=false;dataMessage.setText(OperationErrors.message(failure));}
            if(failure instanceof SyncService.SessionMismatchException||(failure instanceof ApiClient.ApiException rejected&&rejected.status()==401)){client.clear();api=null;clearReconnect();}
            transientFailures=Math.min(transientFailures+1,6);automaticRetryAfter=System.currentTimeMillis()+Math.min(300000L,30000L*(1L<<transientFailures));if(!DeviceCredentials.unavailable(failure))v.status.setText(OperationErrors.message(failure));controls();reloadView(taskGeneration);
        });reconnector.submit(task);
    }
    private void cash(){try{requirePermission("payment:manage");var demand=selected(v.demands);if("PAYE".equals(demand.path("statutPaiement").asText()))throw new IllegalArgumentException("Cette demande est déjà payée.");if(!confirm("Avez-vous reçu "+ScreenFormats.money(demand.path("montant"))+" en espèces ?",ScreenFormats.summary(demand,catalog),"Oui, encaisser",false))return;String parish=parish();run(()->{if(demand.path("publicId").asText().startsWith("local:"))new LocalRequestService(store).receiveCash(demand.path("localRequestId").asText());else store.queueCash(demand);return snapshot(parish);},s->{display(s);v.status.setText("Paiement encaissé. Vous pouvez imprimer le reçu.");});}catch(Exception e){v.error(e.getMessage());}}
    private void recoverPassword(){
        if(closed||busy)return;var dialog=v.decorate(new TextInputDialog(v.username.getText().contains("@")?v.username.getText():""));dialog.setTitle("Mot de passe oublié");dialog.setHeaderText("Recevoir un lien par e-mail");dialog.setContentText("E-mail de votre compte");var answer=dialog.showAndWait();if(answer.isEmpty())return;String email=answer.get().strip();if(!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+")){v.error("Indiquez une adresse e-mail valide.");return;}
        run(()->{var client=new ApiClient(apiBaseUrl);try{return client.post("auth/forgot-password",json.createObjectNode().put("email",email));}finally{client.clear();}},response->v.status.setText("Si un compte existe avec cet e-mail, un lien vient d’être envoyé. Regardez votre messagerie."));
    }
    private static Label heading(String text){return com.missanye.desktop.view.Ui.text(text,"field-label");}
    /** Ce qui concerne ce poste seulement ; les réglages de la paroisse sont dans le menu. */
    private void settings(){
        if(session==null||store==null||v.parish.getValue()==null)return;
        var dialog=v.decorate(new Dialog<Void>(),520);dialog.setTitle("Cet ordinateur");dialog.setHeaderText("Cet ordinateur");dialog.getDialogPane().setId("settingsDialog");dialog.getDialogPane().getButtonTypes().add(new ButtonType("Fermer",ButtonBar.ButtonData.CANCEL_CLOSE));
        var refresh=new Button("Actualiser maintenant");refresh.setDisable(api==null&&reconnectPassword==null);refresh.setOnAction(e->{settingsRefreshing=true;dataMessage.setText("Actualisation en cours…");if(api==null)reconnect();else synchronize();});
        var check=new Button("Chercher une mise à jour");check.setOnAction(e->checkUpdates(true));updateDownload.setOnAction(e->upgrade());updateDownload.setVisible(latestRelease!=null);updateDownload.setManaged(latestRelease!=null);
        for(var label:List.of(dataMessage,updateMessage)){label.setWrapText(true);if(!label.getStyleClass().contains("muted"))label.getStyleClass().add("muted");}updateMessage.managedProperty().bind(updateMessage.textProperty().isNotEmpty());
        var box=new javafx.scene.layout.VBox(24,new javafx.scene.layout.VBox(8,heading("Informations de la paroisse"),dataMessage,refresh),
            new javafx.scene.layout.VBox(8,heading("Missanye, version "+com.missanye.desktop.service.UpdateService.currentVersion()),updateMessage,updateDownload,check));dialog.getDialogPane().setContent(box);
        try{dialog.showAndWait();}finally{updateMessage.managedProperty().unbind();for(var part:box.getChildren())((javafx.scene.layout.VBox)part).getChildren().removeAll(updateMessage,updateDownload,dataMessage);}
    }
    /** Ouvre une rubrique du menu dans la fenêtre principale. */
    private void openSection(com.missanye.desktop.admin.ParishModules.Entry entry,LocalDate day){
        if(session==null||store==null||busy||v.parish.getValue()==null)return;if(administration!=null){if(entry.button().equals(v.section())||!administration.mayClose())return;closeSection();}
        var expected=store;long epoch=authEpoch;administrationChanged=false;administrationService=new com.missanye.desktop.admin.ParishAdministration(api,store,v.parish.getValue().id(),session);
        administration=new com.missanye.desktop.admin.AdministrationPane(administrationService,v,()->!closed&&store==expected&&authEpoch==epoch,()->{administrationChanged=true;if(api!=null)synchronize(false);},this::passwordChanged,entry.modules(),day);
        v.showSection(administration,entry.title(),entry.button(),administration.refreshButton());
    }
    private void passwordChanged(){
        clearReconnect();try{if(deviceCredentials!=null)deviceCredentials.revoke(apiBaseUrl,session.path("user").path("username").asText());}catch(Exception ignored){}
        if(api!=null)api.clear();api=null;v.status.setText("Mot de passe modifié. Déconnectez-vous puis reconnectez-vous avec le nouveau.");Platform.runLater(()->{v.clearSection();controls();});
    }
    private void closeSection(){
        if(administration==null)return;administration.close();administration=null;administrationService=null;v.clearSection();
        if(administrationChanged&&!closed&&store!=null&&api!=null){settingsRefreshing=true;synchronize();}administrationChanged=false;
    }
    private void checkUpdates(boolean explicit){
        if((!explicit&&Boolean.getBoolean("missanye.disableAutomaticUpdateChecks"))||closed||checkingUpdates||(!explicit&&System.currentTimeMillis()<nextUpdateCheckAt))return;
        checkingUpdates=true;nextUpdateCheckAt=System.currentTimeMillis()+3600000;if(explicit)updateMessage.setText("Recherche en cours…");
        var task=new Task<java.util.Optional<com.missanye.desktop.service.UpdateService.Release>>(){protected java.util.Optional<com.missanye.desktop.service.UpdateService.Release> call()throws Exception{return new com.missanye.desktop.service.UpdateService().check();}};
        task.setOnSucceeded(e->{if(closed)return;checkingUpdates=false;latestRelease=task.getValue().orElse(null);updateMessage.setText(latestRelease==null?"Vous avez la dernière version.":"La version "+latestRelease.version()+" est disponible.");updateDownload.setVisible(latestRelease!=null);updateDownload.setManaged(latestRelease!=null);v.setUpdateAvailable(latestRelease!=null);offerUpdate();});
        task.setOnFailed(e->{checkingUpdates=false;nextUpdateCheckAt=System.currentTimeMillis()+300000;if(!closed&&explicit)updateMessage.setText("Impossible de vérifier les versions pour le moment. Vous pouvez continuer à travailler.");});updater.submit(task);
    }
    private void offerUpdate(){
        if(closed||busy||checkingUpdates||latestRelease==null||latestRelease.version().equals(offeredUpdateVersion)||v.hasOpenDialog()||v.root.getScene()==null||v.root.getScene().getWindow()==null||!v.root.getScene().getWindow().isShowing())return;
        var release=latestRelease;offeredUpdateVersion=release.version();
        var install=new ButtonType("Installer maintenant",ButtonBar.ButtonData.OK_DONE);
        var later=new ButtonType("Plus tard",ButtonBar.ButtonData.CANCEL_CLOSE);
        var notice=v.decorate(new Alert(Alert.AlertType.INFORMATION,
            "Une nouvelle version est prête. Votre travail est gardé. Windows demandera l’accord d’un administrateur.",install,later));
        notice.setTitle("Mise à jour disponible");notice.setHeaderText("Installer Missanye "+release.version()+" ?");notice.getDialogPane().setId("automaticUpdateDialog");((Button)notice.getDialogPane().lookupButton(install)).setMinWidth(170);
        if(notice.showAndWait().orElse(later)==install)upgrade();
    }
    private void upgrade(){
        if(latestRelease==null||checkingUpdates||closed||busy)return;
        if(!System.getProperty("os.name","").startsWith("Windows")){if(host!=null)host.showDocument(latestRelease.page().toString());return;}
        protectForm(()->{
            var release=latestRelease;checkingUpdates=true;updateDownload.setDisable(true);updateMessage.setText("Téléchargement et vérification de la version "+release.version()+"… Vous pouvez continuer à travailler.");v.status.setText(updateMessage.getText());
            var task=new Task<java.nio.file.Path>(){protected java.nio.file.Path call()throws Exception{return new com.missanye.desktop.service.UpdateService().prepare(release,file.toAbsolutePath().getParent().resolve("updates"));}};
            task.setOnSucceeded(event->{checkingUpdates=false;updateDownload.setDisable(false);if(closed)return;
                updateMessage.setText("Mise à jour vérifiée. Fermez cette fenêtre pour l’installer.");v.status.setText(updateMessage.getText());
                // Recheck pending work: the user may have edited while the download was running.
                pendingInstaller=task.getValue();installDownloadedUpdate();
            });
            task.setOnFailed(event->{checkingUpdates=false;updateDownload.setDisable(false);if(!closed){updateMessage.setText("La mise à jour n’a pas pu être téléchargée ou vérifiée. Réessayez depuis Réglages, « Cet ordinateur ». Vous pouvez continuer à travailler.");v.decorate(new Alert(Alert.AlertType.ERROR,updateMessage.getText(),ButtonType.OK)).showAndWait();}});updater.submit(task);
        });
    }
    private void installDownloadedUpdate(){
        if(pendingInstaller==null||closed||busy||v.hasOpenDialog())return;
        var installer=pendingInstaller;pendingInstaller=null;
        requestClose(()->run(()->{com.missanye.desktop.service.UpdateService.install(installer);return true;},installed->Platform.exit()));
    }
    private void copyDemand(String field){try{
        var demand=selected(v.demands);String value=switch(field){case "code"->ScreenFormats.reference(demand);case "phone"->demand.path("telFidele").asText("");default->ScreenFormats.details(demand);};
        if(value.isBlank())throw new IllegalArgumentException("Aucune information à copier.");var content=new javafx.scene.input.ClipboardContent();content.putString(value);javafx.scene.input.Clipboard.getSystemClipboard().setContent(content);v.clearError();v.status.setText("Copié.");
    }catch(Exception invalid){v.error(invalid.getMessage());}}
    private static String count(int number,String word){return number+" "+word+(number>1?"s":"");}
    private record SheetSelection(LocalDate date,boolean includeUnpaid,List<LocalTime> hours){}
    /** Une messe à imprimer ; sans heure, toutes les messes du jour. */
    private record SheetChoice(LocalTime time,String label){}
    private static List<SheetChoice> sheetChoices(List<com.missanye.printing.CelebrationSheetPdf.Mass> groups){
        var choices=new java.util.ArrayList<SheetChoice>();
        for(var mass:groups)if(mass.time()!=null||groups.size()==1)choices.add(new SheetChoice(mass.time(),sheetName(mass)+" : "+count(mass.intentions().size(),"intention")));
        if(groups.size()>1)choices.add(new SheetChoice(null,"Toutes les messes : une feuille pour chacune"));
        return choices;
    }
    /** « Messe du matin (06 h 00) » se lit « 6 h, Messe du matin ». */
    private static String sheetName(com.missanye.printing.CelebrationSheetPdf.Mass mass){
        if(mass.time()==null)return "Heure à fixer";String name=mass.label().replaceFirst("\\s*\\(\\d{1,2} h \\d{2}\\)$","").replaceFirst("^Messe de \\d{1,2} h \\d{2}$","");
        return ScreenFormats.hour(mass.time())+(name.isBlank()?"":", "+name);
    }
    /** La messe qui vient ; à défaut, la première de la liste. */
    private static SheetChoice nextMass(List<SheetChoice> choices,LocalDate day){
        var now=java.time.LocalDateTime.now(java.time.ZoneId.of("Africa/Lome"));
        return choices.stream().filter(choice->choice.time()!=null&&day.atTime(choice.time()).isAfter(now)).findFirst().orElse(choices.isEmpty()?null:choices.get(0));
    }
    private void printIntention(LocalDate day){try{
        requirePermission("demand:read");String parish=parish();var dialog=v.decorate(new Dialog<SheetSelection>());dialog.setTitle("Imprimer les intentions");dialog.setHeaderText("Imprimer les intentions");dialog.getDialogPane().setId("celebrationSheetDialog");
        var date=new DatePicker(day==null?LocalDate.now(java.time.ZoneId.of("Africa/Lome")):day);var include=new CheckBox("Ajouter les demandes pas encore payées");
        var masses=new ListView<SheetChoice>();masses.setId("sheetMasses");masses.setPrefHeight(150);masses.setPlaceholder(new Label("Aucune intention à lire ce jour-là."));masses.setCellFactory(list->new ListCell<>(){@Override protected void updateItem(SheetChoice choice,boolean empty){super.updateItem(choice,empty);setText(empty||choice==null?null:choice.label());}});
        var print=new ButtonType("Préparer la feuille",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL,print);var ready=dialog.getDialogPane().lookupButton(print);ready.disableProperty().bind(masses.getSelectionModel().selectedItemProperty().isNull());
        Runnable refresh=()->{var rows=json.createArrayNode();for(var row:v.demandRows)rows.add(row.data());var groups=date.getValue()==null?List.<com.missanye.printing.CelebrationSheetPdf.Mass>of():com.missanye.desktop.service.IntentionSheet.groups(rows,catalog,date.getValue(),include.isSelected(),List.of());var choices=sheetChoices(groups);masses.getItems().setAll(choices);if(!choices.isEmpty())masses.getSelectionModel().select(nextMass(choices,date.getValue()));};
        date.valueProperty().addListener((o,old,value)->refresh.run());include.selectedProperty().addListener((o,old,value)->refresh.run());var form=new javafx.scene.layout.VBox(12,heading("Quel jour ?"),date,include,heading("Quelle messe ?"),masses);form.setPadding(new javafx.geometry.Insets(0,0,20,0));dialog.getDialogPane().setContent(form);refresh.run();
        dialog.setResultConverter(button->{var choice=masses.getSelectionModel().getSelectedItem();return button==print&&choice!=null?new SheetSelection(date.getValue(),include.isSelected(),choice.time()==null?List.of():List.of(choice.time())):null;});var selection=dialog.showAndWait();if(selection.isEmpty())return;var chosen=selection.get();
        var chooser=new FileChooser();chooser.setTitle("Où garder la feuille d’intentions ?");chooser.setInitialFileName("feuille-intentions-"+chosen.date()+(chosen.hours().isEmpty()?"":"-"+chosen.hours().get(0).toString().replace(':','h'))+".pdf");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF","*.pdf"));var target=chooser.showSaveDialog(v.root.getScene().getWindow());if(target==null)return;
        run(()->{ReceiptExporter.write(target.toPath(),new LocalRequestService(store).celebrationSheet(parish,chosen.date(),chosen.includeUnpaid(),chosen.hours()));return true;},done->{if(host!=null)host.showDocument(target.toURI().toString());v.status.setText("La feuille est ouverte. Vous pouvez l’imprimer.");});
    }catch(Exception invalid){v.error(invalid.getMessage());}}
    private void receipt(){try{
        if(!hasPermission("invoice:read")&&!hasPermission("receipt:manage"))throw new IllegalArgumentException("Vous ne disposez pas des droits pour éditer un reçu.");
        var demand=selected(v.demands);String code=demand.path("localReference").asText(demand.path("codeSuivie").asText());if(code.isBlank())throw new IllegalArgumentException("Code de suivi absent");
        var chooser=new FileChooser();chooser.setTitle("Où garder le reçu ?");chooser.setInitialFileName("recu-"+code.replaceAll("[^A-Za-z0-9_-]","_")+".pdf");chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("PDF","*.pdf"));var target=chooser.showSaveDialog(v.root.getScene().getWindow());if(target==null)return;
        run(()->{
            byte[] document=new LocalRequestService(store).receiptFor(demand);
            ReceiptExporter.write(target.toPath(),document);return true;
        },exported->{if(host!=null)host.showDocument(target.toURI().toString());v.status.setText("Le reçu est ouvert. Vous pouvez l’imprimer.");});
    }catch(Exception failure){v.error(failure.getMessage());}}
    private void checkout(){try{var d=selected(v.demands);if(api==null)throw new IllegalArgumentException("Une connexion est nécessaire pour effectuer un paiement en ligne.");String code=d.path("codeSuivie").asText();if(!confirm("Préparer le paiement en ligne de "+code+" ? Le prestataire affichera le montant avec ses frais."))return;run(()->api.post("paiements/checkout/"+java.net.URLEncoder.encode(code,java.nio.charset.StandardCharsets.UTF_8),json.createObjectNode()),result->{String url=result.path("paymentUrl").asText();if(!url.isBlank()){var uri=java.net.URI.create(url);if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null){v.status.setText("Le lien de paiement ne peut pas être ouvert. Contactez votre administrateur.");return;}if(host!=null)host.showDocument(url);v.status.setText("Paiement ouvert dans le navigateur. Cliquez ensuite sur Vérifier le paiement.");}else v.status.setText(result.path("message").asText("Pas d'URL de paiement disponible."));});}catch(Exception e){v.error(e.getMessage());}}
    private void reconcile(){try{String code=selected(v.demands).path("codeSuivie").asText();run(()->api.post("paiements/reconcile/"+java.net.URLEncoder.encode(code,java.nio.charset.StandardCharsets.UTF_8),json.createObjectNode()),r->{v.status.setText("État vérifié : "+ScreenFormats.state(r.path("statutPaiement").asText()));refresh();});}catch(Exception e){v.error(e.getMessage());}}
    private void clearReconnect(){if(reconnectPassword!=null)Arrays.fill(reconnectPassword,'\0');reconnectPassword=null;reconnectUsername=null;}
    private void cancelReconnect(){authEpoch++;if(syncTask!=null)syncTask.cancel(true);syncTask=null;synchronizing=false;if(reconnectTask!=null)reconnectTask.cancel(true);reconnectTask=null;reconnecting=false;}
    private void reconnect(){
        if(closed||busy||reconnecting||synchronizing||store==null||deployment==null||reconnectPassword==null)return;
        String username=reconnectUsername;char[] secret=reconnectPassword.clone();LocalStore expected=store;var selected=deployment;long epoch=authEpoch;
        reconnecting=true;controls();
        var task=new Task<ParishLoginService.Reconnected>(){protected ParishLoginService.Reconnected call()throws Exception{
            var result=ParishLoginService.authenticateReconnect(expected.owner(),selected,deviceCredentials,username,secret);if(isCancelled()||epoch!=authEpoch){result.api().clear();throw new InterruptedException();}return result;
        }};reconnectTask=task;
        task.setOnSucceeded(event->{
            var result=task.getValue();if(closed||store!=expected||epoch!=authEpoch){result.api().clear();return;}
            // Only the final local commit joins the serial I/O queue. Network waiting never disables the form.
            worker.submit(()->{try{
                if(closed||store!=expected||epoch!=authEpoch){result.api().clear();return;}
                expected.saveSession(result.session(),result.parishes());deviceCredentials.save(selected.apiUrl(),username,result.ticket());
                Platform.runLater(()->{if(closed||store!=expected||epoch!=authEpoch){result.api().clear();return;}api=result.api();session=result.session();reconnecting=false;reconnectTask=null;clearReconnect();automaticRetryAfter=0;controls();if(!busy){checkUpdates(false);synchronize();}});
            }catch(Exception failure){result.api().clear();Platform.runLater(()->reconnectFailure(expected,epoch,failure));}});
        });
        task.setOnFailed(event->reconnectFailure(expected,epoch,task.getException()));reconnector.submit(task);
    }
    private void reconnectFailure(LocalStore expected,long epoch,Throwable failure){
        if(closed||store!=expected||epoch!=authEpoch)return;reconnecting=false;reconnectTask=null;if(settingsRefreshing){settingsRefreshing=false;dataMessage.setText(OperationErrors.message(failure));}
        if(failure instanceof ParishLoginService.ReauthenticationRequired||failure instanceof SyncService.SessionMismatchException)clearReconnect();
        transientFailures=Math.min(transientFailures+1,6);automaticRetryAfter=System.currentTimeMillis()+Math.min(300000L,30000L*(1L<<transientFailures));
        if(!DeviceCredentials.unavailable(failure))v.status.setText(OperationErrors.message(failure));controls();
    }
    @Override public void close(){closed=true;if(administration!=null)administration.close();cancelReconnect();clearReconnect();reconnector.shutdownNow();updater.shutdownNow();readinessDelay.stop();timer.shutdownNow();worker.shutdownNow();if(api!=null)api.clear();if(!busy&&store!=null)store.close();}
}
