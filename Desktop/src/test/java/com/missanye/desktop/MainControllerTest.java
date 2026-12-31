package com.missanye.desktop;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.missanye.desktop.controller.WorkbenchController;
import com.missanye.desktop.repository.LocalStore;
import com.missanye.desktop.view.WorkbenchView;
import javafx.application.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

class MainControllerTest {
    @TempDir Path temp;
    @BeforeAll static void startToolkit()throws Exception{
        java.util.Locale.setDefault(java.util.Locale.FRANCE);System.setProperty("missanye.disableAutomaticUpdateChecks","true");
        System.setProperty("glass.platform","Monocle");System.setProperty("monocle.platform","Headless");System.setProperty("prism.order","sw");System.setProperty("quantum.multithreaded","false");System.setProperty("prism.dirtyopts","false");
        System.setProperty("headless.geometry","2200x1400-32");
        var started=new CountDownLatch(1);Platform.startup(started::countDown);assertTrue(started.await(10,TimeUnit.SECONDS));Platform.setImplicitExit(false);
    }
    @AfterAll static void stopToolkit(){Platform.exit();}
    private static void fx(Runnable action)throws Exception{var task=new FutureTask<Void>(action,null);Platform.runLater(task);task.get(10,TimeUnit.SECONDS);}
    private static void await(BooleanSupplier condition)throws Exception{
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);var result=new java.util.concurrent.atomic.AtomicBoolean();
        while(!result.get() && System.nanoTime()<deadline){fx(()->result.set(condition.getAsBoolean()));if(!result.get())Thread.sleep(20);}assertTrue(result.get());
    }
    private static void capture(WorkbenchView view,String name){
        view.root.applyCss();view.root.layout();
        captureNode(view.root,name);
    }
    private static void captureNode(javafx.scene.Parent node,String name){
        node.applyCss();node.layout();var image=node.snapshot(null,null);
        var buffered=new java.awt.image.BufferedImage((int)image.getWidth(),(int)image.getHeight(),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<buffered.getHeight();y++)for(int x=0;x<buffered.getWidth();x++)buffered.setRGB(x,y,image.getPixelReader().getArgb(x,y));
        try{javax.imageio.ImageIO.write(buffered,"png",Path.of("target",name).toFile());}catch(java.io.IOException e){throw new RuntimeException(e);}
    }
    private static javafx.scene.control.Button button(javafx.scene.Node root,String id){var found=(javafx.scene.control.Button)root.lookup("#"+id);assertNotNull(found,id);return found;}
    private static String text(WorkbenchView view,String id){return ((javafx.scene.control.Label)view.root.lookup("#"+id)).getText();}
    private static java.util.List<javafx.scene.control.Button> lines(WorkbenchView view,String id){return ((javafx.scene.layout.VBox)view.root.lookup("#"+id)).getChildren().stream().filter(javafx.scene.control.Button.class::isInstance).map(javafx.scene.control.Button.class::cast).toList();}
    private static boolean ready(javafx.scene.Node pane,String id){return pane.lookup("#"+id) instanceof javafx.scene.control.Button b&&b.isVisible()&&!b.isDisabled();}
    @Test void pastoralNativeEditorQueuesUndatedDraftWithoutNetwork()throws Exception{
        var json=new ObjectMapper();var identity=json.createObjectNode();identity.putObject("user").put("id","alice-id").putArray("permissions").add("pastoral:read").add("pastoral:manage");identity.putArray("paroisses").addObject().put("id",TestRequests.PARISH);
        try(var store=LocalStore.unlock(temp.resolve("pastoral-ui.sqlite"),"https://api.example/","alice","Local password 1234!".toCharArray(),"alice-id")){
            store.put("session",identity);store.put("parishes",identity.path("paroisses"));
            var snapshot=json.readTree("{\"people\":[],\"structures\":[],\"mandates\":[],\"activities\":[],\"choirs\":[],\"celebrations\":[],\"years\":[{\"id\":\"44444444-4444-4444-8444-444444444444\",\"version\":1,\"values\":{\"name\":\"Année 2026–2027\"}}]}");
            var stage=new javafx.stage.Stage[1];
            fx(()->{
                var pane=new com.missanye.desktop.admin.OfflineDomainPane(new com.missanye.desktop.admin.PastoralWorkspace(null,store,TestRequests.PARISH),"pastoral",snapshot,()->{},(action,success)->{try{success.accept(action.call());}catch(Exception ex){throw new RuntimeException(ex);}});
                var scroll=new javafx.scene.control.ScrollPane(pane);scroll.setFitToWidth(true);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(scroll,980,800));stage[0].getScene().getStylesheets().addAll(new WorkbenchView().root.getStylesheets());stage[0].show();captureNode(scroll,"pastoral-native-list.png");
                button(pane,"pastoralNew").fire();((javafx.scene.control.TextField)pane.lookup("#pastoral-title")).setText("Confirmation à fixer");((javafx.scene.control.TextField)pane.lookup("#pastoral-place")).setText("Église");
                ((javafx.scene.control.ComboBox<?>)pane.lookup("#pastoral-yearId")).getSelectionModel().selectFirst();((javafx.scene.control.ComboBox<?>)pane.lookup("#pastoral-frequency")).getSelectionModel().selectFirst();
                ((javafx.scene.control.Button)pane.lookup("#pastoralQueue")).fire();assertTrue(((javafx.scene.control.Button)pane.lookup("#pastoralQueue")).isDisabled());((javafx.scene.control.Button)pane.lookup("#pastoralQueue")).fire();captureNode(scroll,"pastoral-native-desktop.png");pane.setMaxWidth(390);pane.setPrefWidth(390);scroll.setFitToWidth(false);scroll.applyCss();scroll.layout();assertTrue(pane.getWidth()<=391);captureNode(pane,"pastoral-native-compact.png");
            });
            assertEquals(1,store.entries().size());var entry=store.entries().get(0);assertEquals("PASTORAL",entry.path("kind").asText());assertEquals("PENDING",entry.path("state").asText());assertEquals("DRAFT",entry.path("payload").path("values").path("values").path("state").asText());assertTrue(entry.path("payload").path("values").path("values").path("startsOn").isNull());fx(()->stage[0].close());
        }
    }
    @Test void nativeParishParametersCanCreateScheduleAndExposeWebTypeFields()throws Exception{
        var json=new ObjectMapper();var posted=new java.util.concurrent.atomic.AtomicReference<com.fasterxml.jackson.databind.JsonNode>();
        var revision=new java.util.concurrent.atomic.AtomicReference<>("a".repeat(64));
        var permissions=json.readTree("[\"schedule:read\",\"schedule:manage\",\"request-type:read\",\"request-type:manage\",\"user:manage\"]");
        var identity=json.createObjectNode();identity.putObject("user").put("id","alice-id").set("permissions",permissions);identity.putArray("paroisses").addObject().put("id",TestRequests.PARISH);
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/auth/me",e->reply(e,200,identity.toString()));
        server.createContext("/desktop/",e->reply(e,200,"{\"revision\":\""+revision.get()+"\"}"));
        server.createContext("/horaires/paroisse/",e->reply(e,200,"[]"));server.createContext("/type-demandes/paroisse/",e->reply(e,200,"[]"));
        server.createContext("/admin/users/paroisse/",e->reply(e,200,"[{\"publicId\":\"731c7ab4-2fae-4d78-a17b-0ff7653f4501\",\"nom\":\"Martin\",\"prenom\":\"Anne\",\"username\":\"anne\",\"email\":\"anne@example.test\",\"role\":\"SECRETAIRE\",\"isActive\":true}]"));
        server.createContext("/horaires",e->{posted.set(json.readTree(e.getRequestBody()));reply(e,201,"{}");});server.start();
        var pane=new com.missanye.desktop.admin.AdministrationPane[1];var stage=new javafx.stage.Stage[1];
        try(var store=LocalStore.unlock(temp.resolve("administration.sqlite"),"http://localhost:8081/","alice","Local password 1234!".toCharArray(),"alice-id")){
            var api=new com.missanye.desktop.api.ApiClient("http://127.0.0.1:"+server.getAddress().getPort()+"/");
            fx(()->{var view=new WorkbenchView();pane[0]=new com.missanye.desktop.admin.AdministrationPane(new com.missanye.desktop.admin.ParishAdministration(api,store,TestRequests.PARISH,identity),view,()->true,()->{},()->{});stage[0]=new javafx.stage.Stage();pane[0].getStyleClass().add("app-dialog");stage[0].setScene(new javafx.scene.Scene(pane[0],1024,760));stage[0].getScene().getStylesheets().addAll(view.root.getStylesheets());stage[0].show();});
            await(()->ready(pane[0],"administrationNew"));fx(()->button(pane[0],"administrationNew").fire());await(()->pane[0].lookup("#admin-heureCelebration")!=null&&!pane[0].lookup("#administrationSave").isDisabled());
            fx(()->{((javafx.scene.control.TextField)pane[0].lookup("#admin-heureCelebration")).setText("07:45");((javafx.scene.control.TextField)pane[0].lookup("#admin-libelle")).setText("Messe du matin");((javafx.scene.control.ComboBox<?>)pane[0].lookup("#admin-jourSemaine")).getSelectionModel().select(1);((javafx.scene.control.Button)pane[0].lookup("#administrationSave")).fire();});
            await(()->posted.get()!=null);assertEquals("07:45",posted.get().path("heureCelebration").asText());assertEquals(TestRequests.PARISH,posted.get().path("paroissePublicId").asText());
            await(()->!pane[0].lookup("#administrationModule").isDisabled());
            fx(()->{@SuppressWarnings("unchecked") var modules=(javafx.scene.control.ComboBox<com.missanye.desktop.admin.ParishModules.Module>)pane[0].lookup("#administrationModule");modules.getSelectionModel().select(modules.getItems().stream().filter(m->m.id().equals("types")).findFirst().orElseThrow());});
            await(()->ready(pane[0],"administrationNew"));fx(()->button(pane[0],"administrationNew").fire());await(()->pane[0].lookup("#admin-delaiMinimumHeures")!=null);
            fx(()->{assertNotNull(pane[0].lookup("#admin-typeDemandeEnum"));assertNotNull(pane[0].lookup("#admin-description"));assertNotNull(pane[0].lookup("#admin-joursCelebrationAutorises"));assertEquals(7,((javafx.scene.layout.FlowPane)pane[0].lookup("#admin-joursCelebrationAutorises")).getChildren().size());var save=pane[0].lookup("#administrationSave");assertTrue(save.localToScene(save.getBoundsInLocal()).getMaxY()<stage[0].getScene().getHeight());assertTrue(pane[0].lookup("#administrationDetail").isVisible());assertNotNull(pane[0].lookup("#administrationFormScroll"));captureNode(pane[0],"desktop-parish-parameters-preview.png");});
            fx(()->{@SuppressWarnings("unchecked") var modules=(javafx.scene.control.ComboBox<com.missanye.desktop.admin.ParishModules.Module>)pane[0].lookup("#administrationModule");modules.getSelectionModel().select(modules.getItems().stream().filter(m->m.id().equals("team")).findFirst().orElseThrow());});
            await(()->ready(pane[0],"administrationNew"));fx(()->button(pane[0],"administrationNew").fire());await(()->pane[0].lookup("#admin-username")!=null);
            fx(()->{var table=(javafx.scene.control.TableView<?>)pane[0].lookup(".table-view");assertEquals("Nom",table.getColumns().get(0).getText());table.getSelectionModel().selectFirst();assertNull(pane[0].lookup("#admin-password"));assertNull(pane[0].lookup("#admin-username"));assertNotNull(pane[0].lookup("#admin-role"));assertNotNull(pane[0].lookup("#admin-isActive"));captureNode(pane[0],"desktop-team-preview.png");});
            var poll=pane[0].getClass().getDeclaredMethod("pollChanges");poll.setAccessible(true);
            var polling=pane[0].getClass().getDeclaredField("polling");polling.setAccessible(true);
            fx(()->{try{poll.invoke(pane[0]);}catch(Exception e){throw new RuntimeException(e);}});
            await(()->{try{return !polling.getBoolean(pane[0])&&!pane[0].lookup("#administrationModule").isDisabled()&&pane[0].lookup("#admin-role")!=null;}catch(Exception e){throw new RuntimeException(e);}});
            fx(()->{((javafx.scene.control.ComboBox<?>)pane[0].lookup("#admin-role")).getSelectionModel().select(1);});revision.set("b".repeat(64));
            fx(()->{try{poll.invoke(pane[0]);}catch(Exception e){throw new RuntimeException(e);}});
            await(()->((javafx.scene.control.Label)pane[0].lookup("#administrationMessage")).getText().contains("Des données ont changé"));
            fx(()->{assertEquals(1,((javafx.scene.control.ComboBox<?>)pane[0].lookup("#admin-role")).getSelectionModel().getSelectedIndex());});
            server.removeContext("/type-demandes/paroisse/");server.createContext("/type-demandes/paroisse/",e->reply(e,503,"{}"));
            fx(()->{answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.OK_DONE);@SuppressWarnings("unchecked") var modules=(javafx.scene.control.ComboBox<com.missanye.desktop.admin.ParishModules.Module>)pane[0].lookup("#administrationModule");modules.getSelectionModel().select(modules.getItems().stream().filter(m->m.id().equals("types")).findFirst().orElseThrow());});
            await(()->!pane[0].lookup("#administrationModule").isDisabled());
            fx(()->{assertTrue(pane[0].lookup("#administrationSave").isDisabled());assertNull(pane[0].lookup("#admin-username"));});
            api.clear();
        }finally{fx(()->{if(pane[0]!=null)pane[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    @Test void automaticUpdateOfferDefersDuringWorkAndCanBePostponedWithoutRepetition()throws Exception{
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],temp.resolve("update-prompt.sqlite"),null,"http://localhost:8081/");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,820,570));stage[0].show();});
            var updatesField=WorkbenchController.class.getDeclaredField("updates");updatesField.setAccessible(true);var updates=updatesField.get(controllers[0]);
            var latest=updates.getClass().getDeclaredField("latest");latest.setAccessible(true);
            var offered=updates.getClass().getDeclaredField("offeredVersion");offered.setAccessible(true);
            var busy=WorkbenchController.class.getDeclaredField("busy");busy.setAccessible(true);
            var method=updates.getClass().getDeclaredMethod("offer");method.setAccessible(true);
            fx(()->{try{
                latest.set(updates,new com.missanye.desktop.service.UpdateService.Release("9.0.0",java.net.URI.create("https://github.com/Deniscius/church_project_spring/releases/tag/desktop-v9.0.0"),null,null,100));
                busy.setBoolean(controllers[0],true);method.invoke(updates);assertNull(offered.get(updates));busy.setBoolean(controllers[0],false);
                var blocker=views[0].decorate(new javafx.scene.control.Dialog<Void>());blocker.getDialogPane().getButtonTypes().add(javafx.scene.control.ButtonType.CLOSE);blocker.show();method.invoke(updates);assertNull(offered.get(updates));blocker.close();
                Platform.runLater(()->{for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows()))if(window.getScene()!=null&&window.getScene().getRoot() instanceof javafx.scene.control.DialogPane pane&&"automaticUpdateDialog".equals(pane.getId())){assertEquals("Installer Missanye 9.0.0 ?",pane.getHeaderText());assertTrue(pane.getButtonTypes().stream().anyMatch(button->button.getText().equals("Installer maintenant")));captureNode(pane,"desktop-update-prompt-preview.png");var later=pane.getButtonTypes().stream().filter(button->button.getText().equals("Plus tard")).findFirst().orElseThrow();((javafx.scene.control.Button)pane.lookupButton(later)).fire();return;}fail("Proposition de mise à jour absente");});
                method.invoke(updates);assertEquals("9.0.0",offered.get(updates));assertFalse(views[0].hasOpenDialog());
                method.invoke(updates);assertFalse(views[0].hasOpenDialog(),"Plus tard ne doit pas reproposer la même version pendant la session");
            }catch(Exception e){throw new RuntimeException(e);}});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});}
    }
    @Test void signInFillsCompactWindowAndRestoresWorkspaceAfterUserSwitch()throws Exception{
        fx(()->{
            var view=new WorkbenchView();var stage=new javafx.stage.Stage();stage.setScene(new javafx.scene.Scene(view.root));
            com.missanye.desktop.view.WindowLayout.install(stage,view);stage.show();
            try{
                assertNull(view.root.getTop());assertNull(view.root.getLeft());assertNull(view.root.getBottom());
                assertEquals(620,stage.getWidth(),2);assertEquals(640,stage.getHeight(),2);capture(view,"desktop-login-compact-preview.png");
                view.setWorkspaceOpen(true);assertNotNull(view.root.getLeft());
                stage.setWidth(1024);stage.setHeight(700);view.setWorkspaceOpen(false);
                assertNull(view.root.getLeft());assertEquals(620,stage.getWidth(),2);assertEquals(640,stage.getHeight(),2);
                view.setWorkspaceOpen(true);assertEquals(1024,stage.getWidth(),2);assertEquals(700,stage.getHeight(),2);
            }finally{stage.close();}
        });
    }
    @Test void offlineUnlockSaveAndLockUseRealEncryptedSqlite()throws Exception{
        Path file=temp.resolve("ui.sqlite");var json=new ObjectMapper();String parish="731c7ab4-2fae-4d78-a17b-0ff7653f4501";
        try(var store=LocalStore.unlock(file,"http://localhost:8081/","alice","Local password 1234!".toCharArray(),"alice-id")){
            store.put("session",json.readTree("{\"user\":{\"id\":\"alice-id\",\"username\":\"alice\",\"permissions\":[\"demand:edit\",\"payment:manage\"]}}"));
            store.put("parishes",json.readTree("[{\"id\":\""+parish+"\",\"nom\":\"Saint Paul\"}]"));
            store.put("catalogue:"+parish,json.readTree("{\"types\":[{\"publicId\":\"type-id\",\"libelle\":\"Normale\"}],\"forfaits\":{\"type-id\":[{\"publicId\":\"plan-id\",\"nomForfait\":\"Un jour\",\"nombreCelebration\":1,\"montantForfait\":2000}]},\"horaires\":[{\"publicId\":\"schedule-id\",\"libelle\":\"Matin\"}],\"paiements\":[{\"publicId\":\"cash-id\",\"libelle\":\"Espèces\",\"mode\":\"ESPECES\"}]}"));
        }
        try(var store=LocalStore.unlock(file,"http://localhost:8081/","alice","Local password 1234!".toCharArray(),null)){
            store.put("demands:"+parish,json.readTree("""
              [
                {"publicId":"demo-1","codeSuivie":"MS-DEMO-001","prenomFidele":"Claire","nomFidele":"Mensah","intention":"Action de grâce pour la famille","datesCelebration":["2027-01-10"],"montant":5000,"statutPaiement":"PAYE","statutValidation":"VALIDEE"},
                {"publicId":"demo-2","telFidele":"+22890123456","codeSuivie":"MS-DEMO-002","prenomFidele":"Ama","nomFidele":"Amega","intention":"Intention pour un anniversaire","datesCelebration":["2027-01-11"],"montant":5000,"statutPaiement":"NON_PAYE","statutValidation":"VALIDEE"},
                {"publicId":"demo-3","codeSuivie":"MS-DEMO-003","prenomFidele":"Pierre","nomFidele":"Dossou","intention":"Prière pour un proche","datesCelebration":["2027-01-12"],"montant":20000,"statutPaiement":"NON_PAYE","statutValidation":"EN_ATTENTE","validationRequise":true}
              ]
              """));
        }
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1200,850));stage[0].show();assertNull(views[0].root.lookup("#server"));capture(views[0],"desktop-login-preview.png");views[0].username.setText("alice");views[0].localPassword.setText("Local password 1234!");});
            await(()->!views[0].offline.isDisabled());fx(()->views[0].offline.fire());
            await(()->!views[0].workspace.isDisabled() && views[0].plan.getValue()!=null);
            fx(()->{
                capture(views[0],"desktop-dashboard-preview.png");assertEquals(3,views[0].tabs.getSelectionModel().getSelectedIndex());
                assertEquals(3,views[0].demandRows.size());assertEquals(2,views[0].demands.getItems().size(),"« À traiter » laisse de côté la demande payée");assertEquals(1,lines(views[0],"homeTodo").size(),"Répondre exige un droit que ce compte n’a pas");
                views[0].demandSearch.setText("aucun résultat");assertTrue(views[0].demands.getItems().isEmpty());lines(views[0],"homeTodo").get(0).fire();
                assertEquals(1,views[0].tabs.getSelectionModel().getSelectedIndex());assertTrue(views[0].demandSearch.getText().isEmpty());assertEquals("demo-2",views[0].demands.getSelectionModel().getSelectedItem().data().path("publicId").asText());
                views[0].demandFilter.setValue(WorkbenchView.ALL);assertEquals(3,views[0].demands.getItems().size());
                var dateColumn=views[0].demands.getColumns().get(1);dateColumn.setSortType(javafx.scene.control.TableColumn.SortType.DESCENDING);views[0].demands.getSortOrder().setAll(dateColumn);views[0].demands.sort();assertEquals("demo-3",views[0].demands.getItems().get(0).data().path("publicId").asText());views[0].demands.getSortOrder().clear();
                views[0].demandSearch.setText("AMEGA");assertEquals(1,views[0].demands.getItems().size());
                views[0].demands.getSelectionModel().selectFirst();assertFalse(views[0].cash.isDisabled());views[0].copyCode.fire();assertEquals("MS-DEMO-002",javafx.scene.input.Clipboard.getSystemClipboard().getString());views[0].copyPhone.fire();assertEquals("+22890123456",javafx.scene.input.Clipboard.getSystemClipboard().getString());views[0].copyDetails.fire();assertTrue(javafx.scene.input.Clipboard.getSystemClipboard().getString().contains("anniversaire"));
                views[0].demandSearch.clear();views[0].demands.getSelectionModel().selectFirst();assertTrue(views[0].cash.isDisabled());
                views[0].tabs.getSelectionModel().select(1);capture(views[0],"desktop-demands-preview.png");
                views[0].tabs.getSelectionModel().select(0);
                views[0].additionalDate.setValue(views[0].date.getValue().plusDays(1));views[0].addDate.fire();assertEquals(1,views[0].extraDates.getItems().size());
                views[0].extraDates.getSelectionModel().selectFirst();views[0].removeDate.fire();assertTrue(views[0].extraDates.getItems().isEmpty());
            });
            fx(()->{views[0].phone.setText("+22890123456");views[0].intention.setText("Intention enregistrée hors ligne");capture(views[0],"desktop-form-preview.png");views[0].save.fire();});
            await(()->views[0].outbox.getItems().size()==1);
            fx(()->{
                views[0].tabs.getSelectionModel().select(2);views[0].queueFilter.setValue(WorkbenchView.WAITING);assertTrue(views[0].outbox.getItems().isEmpty());
                views[0].queueFilter.setValue(WorkbenchView.DRAFTS);assertEquals(1,views[0].outbox.getItems().size());
                views[0].queueFilter.setValue(WorkbenchView.ALL_SENDS);views[0].outbox.getSelectionModel().selectFirst();
                assertFalse(views[0].queue.isDisabled());capture(views[0],"desktop-preview.png");
                stage[0].setWidth(1024);stage[0].setHeight(700);
            });
            await(()->views[0].root.getWidth()<=1040 && views[0].root.getHeight()<=720);
            fx(()->{
                capture(views[0],"desktop-compact-preview.png");
                assertTrue(views[0].queue.localToScene(views[0].queue.getBoundsInLocal()).getMaxY()<views[0].root.getHeight());
            });
            try(var reopened=LocalStore.unlock(file,"http://localhost:8081/","alice","Local password 1234!".toCharArray(),null)){assertEquals("DRAFT",reopened.entries().get(0).path("state").asText());}
            fx(()->views[0].lock.fire());await(()->views[0].workspace.isDisabled() && views[0].session.getText().equals("Coffre verrouillé"));
            fx(()->{assertTrue(views[0].outbox.getItems().isEmpty());assertTrue(views[0].intention.getText().isEmpty());});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});
            // The post-logout readiness probe can still be closing its SQLite connection on Windows.
            if(controllers[0]!=null){var executor=WorkbenchController.class.getDeclaredField("worker");executor.setAccessible(true);assertTrue(((ExecutorService)executor.get(controllers[0])).awaitTermination(10,TimeUnit.SECONDS));}
        }
    }
    private static void answerNextDialog(javafx.scene.control.ButtonBar.ButtonData decision){
        Platform.runLater(()->{
            for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){
                if(window.getScene()==null)continue;
                var root=window.getScene().getRoot();var node=root instanceof javafx.scene.control.DialogPane?root:root.lookup(".dialog-pane");
                if(node instanceof javafx.scene.control.DialogPane pane)for(var type:pane.getButtonTypes())if(type.getButtonData()==decision){((javafx.scene.control.Button)pane.lookupButton(type)).fire();return;}
            }
            fail("Le dialogue attendu n'est pas affiché");
        });
    }
    private static com.fasterxml.jackson.databind.JsonNode identity()throws Exception{
        return new ObjectMapper().readTree("{\"user\":{\"id\":\"alice-id\",\"username\":\"alice\",\"permissions\":[\"demand:edit\",\"payment:manage\"]},\"paroisses\":[{\"id\":\""+TestRequests.PARISH+"\",\"nom\":\"Saint Paul\"},{\"id\":\"731c7ab4-2fae-4d78-a17b-0ff7653f4599\",\"nom\":\"Saint Pierre\"}]}");
    }
    private static com.fasterxml.jackson.databind.node.ObjectNode catalogue()throws Exception{
        var p=TestRequests.complete();var json=new ObjectMapper();var c=json.createObjectNode();
        c.putArray("types").addObject().put("publicId",p.path("typeDemandePublicId").asText()).put("libelle","Normale");
        c.putObject("forfaits").putArray(p.path("typeDemandePublicId").asText()).addObject().put("publicId",p.path("forfaitTarifPublicId").asText()).put("nomForfait","Un jour").put("natureForfait","NORMALE").put("nombreCelebration",1).put("montantForfait",2000);
        c.putArray("horaires").addObject().put("publicId",p.path("horairePublicId").asText()).put("libelle","Matin").put("heureCelebration","08:00:00");
        c.putArray("paiements").addObject().put("publicId",p.path("typePaiementPublicId").asText()).put("libelle","Espèces").put("mode","ESPECES");return c;
    }
    private static void prepare(Path file,String address)throws Exception{
        try(var store=LocalStore.unlock(file,address,"alice","Local password 1234!".toCharArray(),"alice-id")){
            store.put("session",identity());store.put("parishes",identity().path("paroisses"));store.put("catalogue:"+TestRequests.PARISH,catalogue());store.put("demands:"+TestRequests.PARISH,new ObjectMapper().createArrayNode());
            store.put("catalogue:731c7ab4-2fae-4d78-a17b-0ff7653f4599",catalogue());store.put("demands:731c7ab4-2fae-4d78-a17b-0ff7653f4599",new ObjectMapper().createArrayNode());
        }
    }
    @Test void calendarTariffAndSettingsFollowTheBusinessWorkflow()throws Exception{
        Path file=temp.resolve("calendar.sqlite");prepare(file,"http://localhost:8081/");var json=new ObjectMapper();
        try(var store=LocalStore.unlock(file,"http://localhost:8081/","alice","Local password 1234!".toCharArray(),null)){
            var c=catalogue();var plans=(com.fasterxml.jackson.databind.node.ArrayNode)c.path("forfaits").elements().next();var special=plans.get(0).deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)special).put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4510").put("natureForfait","SPECIALE").put("heurePersonnalise",true);plans.add(special);var series=plans.get(0).deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)series).put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4511").put("nombreCelebration",3).put("nombreJour",3);plans.add(series);var sunday=plans.get(0).deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)sunday).put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4512").put("nomForfait","Dominicale").put("natureForfait","DOMINICALE").put("montantForfait",5000);((com.fasterxml.jackson.databind.node.ObjectNode)sunday).putArray("joursCelebrationAutorises").add("DIMANCHE");plans.add(sunday);
            var schedules=(com.fasterxml.jackson.databind.node.ArrayNode)c.path("horaires");schedules.removeAll();for(int day=1;day<=4;day++)schedules.addObject().put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f452"+day).put("jourSemaine",new String[]{"LUNDI","MARDI","MERCREDI","JEUDI"}[day-1]).put("heureCelebration",day==2?"06:30:00":"08:00:00").put("libelle","Horaire "+day);((com.fasterxml.jackson.databind.node.ArrayNode)c.path("paiements")).addObject().put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4570").put("libelle","Flooz").put("mode","FLOOZ");schedules.addObject().put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4527").put("jourSemaine","DIMANCHE").put("heureCelebration","08:00:00").put("libelle","Messe du dimanche");store.put("catalogue:"+TestRequests.PARISH,c);
        }
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081/");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1366,850));stage[0].show();views[0].username.setText("alice");views[0].localPassword.setText("Local password 1234!");});await(()->!views[0].offline.isDisabled());fx(()->views[0].offline.fire());await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{
                var v=views[0];v.tabs.getSelectionModel().select(0);v.date.setValue(java.time.LocalDate.parse("2027-01-11"));assertEquals("08:00:00",v.schedule.getValue().data().path("heureCelebration").asText());assertFalse(v.customTime.isVisible());v.date.setValue(java.time.LocalDate.parse("2027-01-12"));assertEquals("06:30:00",v.schedule.getValue().data().path("heureCelebration").asText());
                v.plan.getSelectionModel().select(1);assertTrue(v.customTime.isVisible());v.customTime.setText("10:15");v.plan.getSelectionModel().select(2);assertFalse(v.customTime.isVisible());assertTrue(v.customTime.getText().isEmpty());assertEquals(2,v.extraDates.getItems().size());v.intention.setText("court");v.finalizeRequest.fire();assertTrue(v.root.lookup("#formError").isVisible());capture(v,"desktop-calendar-preview.png");v.plan.getSelectionModel().select(3);assertEquals("DOMINICALE",v.plan.getValue().data().path("natureForfait").asText());assertEquals(java.time.DayOfWeek.SUNDAY,v.date.getValue().getDayOfWeek());assertEquals(5000,v.plan.getValue().data().path("montantForfait").asInt());assertEquals(com.missanye.desktop.model.ScreenFormats.money(v.plan.getValue().data().path("montantForfait")),v.price.getText());assertEquals(1,v.payment.getItems().size());assertEquals("ESPECES",v.payment.getValue().data().path("mode").asText());v.date.setValue(java.time.LocalDate.parse("2027-01-13"));assertEquals("NORMALE",v.plan.getValue().data().path("natureForfait").asText());assertNotNull(v.schedule.getValue());v.plan.getSelectionModel().select(1);v.plan.getSelectionModel().select(0);v.date.setValue(java.time.LocalDate.parse("2027-01-17"));assertEquals("DOMINICALE",v.plan.getValue().data().path("natureForfait").asText());assertEquals(5000,v.plan.getValue().data().path("montantForfait").asInt());assertFalse(v.checkout.isVisible());assertFalse(v.reconcile.isVisible());
                Platform.runLater(()->{for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){if(window.getScene()!=null&&window.getScene().getRoot() instanceof javafx.scene.control.DialogPane pane&&"settingsDialog".equals(pane.getId())){try{captureNode(pane,"desktop-settings-preview.png");}finally{((javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().get(0))).fire();}return;}}fail("Fenêtre Paramètres absente");});v.settings.fire();
            });
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});}
    }
    @Test void cancelProtectsSaisieAndSaveBeforeLogoutKeepsIncompleteDraft()throws Exception{
        Path file=temp.resolve("guards.sqlite");prepare(file,"http://localhost:8081/");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1100,800));stage[0].show();views[0].username.setText("alice");views[0].localPassword.setText("Local password 1234!");});
            await(()->!views[0].offline.isDisabled());fx(()->views[0].offline.fire());
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{
                views[0].intention.setText("Brouillon partiel à conserver");views[0].date.getEditor().setText("date à compléter");assertTrue(controllers[0].isDirty());
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);views[0].fresh.fire();assertEquals("Brouillon partiel à conserver",views[0].intention.getText());
                var closed=new java.util.concurrent.atomic.AtomicBoolean();answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);controllers[0].requestClose(()->closed.set(true));assertFalse(closed.get());
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);views[0].parish.getSelectionModel().select(1);assertEquals(TestRequests.PARISH,views[0].parish.getValue().id());assertEquals("Brouillon partiel à conserver",views[0].intention.getText());
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.OK_DONE);views[0].lock.fire();
            });
            await(()->views[0].workspace.isDisabled()&&views[0].session.getText().equals("Coffre verrouillé"));
            try(var store=LocalStore.unlock(file,"http://localhost:8081/","alice","Local password 1234!".toCharArray(),null)){
                assertEquals(1,store.entries().size());var draft=store.entries().get(0);assertEquals("Brouillon partiel à conserver",draft.path("payload").path("intention").asText());assertEquals("",draft.path("payload").path("telFidele").asText());assertEquals("date à compléter",draft.path("payload").path("_invalidDateText").asText());assertEquals("DRAFT",draft.path("state").asText());assertThrows(IllegalArgumentException.class,()->store.queue(draft.path("id").asText()));
            }
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});}
    }
    private static void reply(com.sun.net.httpserver.HttpExchange e,int code,String body)throws java.io.IOException{byte[] bytes=body.getBytes(java.nio.charset.StandardCharsets.UTF_8);e.sendResponseHeaders(code,bytes.length);e.getResponseBody().write(bytes);e.close();}
    @Test void thirtyCelebrationDialogFitsScreenAndInvalidTimeKeepsItOpen()throws Exception{
        Path file=temp.resolve("slots.sqlite");prepare(file,"http://localhost:8081/");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081/");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1024,700));stage[0].show();views[0].username.setText("alice");views[0].localPassword.setText("Local password 1234!");});
            await(()->!views[0].offline.isDisabled());fx(()->views[0].offline.fire());await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{
                ((com.fasterxml.jackson.databind.node.ObjectNode)views[0].plan.getValue().data()).put("natureForfait","SPECIALE").put("heurePersonnalise",true).put("nombreCelebration",30).put("nombreJour",30);
                for(int day=1;day<30;day++)views[0].extraDates.getItems().add(views[0].date.getValue().plusDays(day));
                Platform.runLater(()->{
                    for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){
                        if(window.getScene()==null)continue;var root=window.getScene().getRoot();var pane=root instanceof javafx.scene.control.DialogPane d?d:(javafx.scene.control.DialogPane)root.lookup(".dialog-pane");
                        if(pane==null||pane.lookup("#slotTime0")==null)continue;
                        var field=(javafx.scene.control.TextField)pane.lookup("#slotTime0");var apply=(javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().get(1));
                        assertNotNull(pane.lookup("#slotTime29"));assertTrue(window.getHeight()<=javafx.stage.Screen.getPrimary().getVisualBounds().getHeight()-40);
                        field.setText("25:99");apply.fire();assertTrue(window.isShowing());assertFalse(((javafx.scene.control.Label)pane.lookup("#slotValidation")).getText().isBlank());
                        captureNode(pane,"desktop-slots-preview.png");field.setText("06:30");apply.fire();return;
                    }fail("Dialogue des créneaux absent");
                });views[0].configureSlots.fire();assertTrue(views[0].slotsSummary.getText().startsWith("30"));
            });
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});}
    }
    @Test void navigationAndPagesAdaptToWindowsSizesWithoutLosingDraft()throws Exception{
        Path file=temp.resolve("responsive.sqlite");prepare(file,"http://localhost:8081/");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081/");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1366,768));stage[0].show();views[0].username.setText("alice");views[0].localPassword.setText("Local password 1234!");});
            await(()->!views[0].offline.isDisabled());fx(()->views[0].offline.fire());await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->views[0].intention.setText("Saisie conservée pendant la navigation et le redimensionnement"));
            for(int[] size:new int[][]{{900,600},{1024,768},{1366,768},{1600,1000},{1920,1080}}){
                fx(()->{stage[0].setWidth(size[0]);stage[0].setHeight(size[1]);});await(()->Math.abs(views[0].root.getWidth()-size[0])<30);
                fx(()->{
                    var v=views[0];((javafx.scene.control.Button)v.root.lookup("#navHome")).fire();v.root.applyCss();v.root.layout();
                    assertEquals(3,v.tabs.getSelectionModel().getSelectedIndex());assertEquals(com.missanye.desktop.model.ScreenFormats.today(java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lome"))),text(v,"pageTitle"));
                    var nav=(javafx.scene.control.Button)v.root.lookup("#navHome");assertTrue(nav.getStyleClass().contains("nav-active"));assertEquals("Aujourd’hui",nav.getText());
                    capture(v,"desktop-dashboard-"+size[0]+"x"+size[1]+".png");
                    button(v.root,"homeRequest").fire();assertEquals(0,v.tabs.getSelectionModel().getSelectedIndex());capture(v,"desktop-form-"+size[0]+"x"+size[1]+".png");assertTrue(v.intention.getText().startsWith("Saisie conservée"));
                    ((javafx.scene.control.Button)v.root.lookup("#navDemands")).fire();v.root.layout();assertEquals(1,v.tabs.getSelectionModel().getSelectedIndex());assertTrue(v.demands.getWidth()>300);
                    capture(v,"desktop-demands-"+size[0]+"x"+size[1]+".png");
                    ((javafx.scene.control.Button)v.root.lookup("#navActivity")).fire();v.root.layout();
                    assertTrue(v.queue.localToScene(v.queue.getBoundsInLocal()).getMaxY()<=v.root.getHeight());
                });
            }
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});}
    }
    private static javafx.scene.control.DialogPane deploymentDialog(){
        for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){if(window.getScene()==null)continue;var root=window.getScene().getRoot();var node=root instanceof javafx.scene.control.DialogPane?root:root.lookup(".dialog-pane");if(node instanceof javafx.scene.control.DialogPane pane&&pane.lookup("#deploymentServer")!=null)return pane;}return null;
    }
    @Test void developerBindsParishThenUsersSignInNormallyWithRbac()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var info=identity();var c=catalogue();String type=TestRequests.complete().path("typeDemandePublicId").asText();var developer=new java.util.concurrent.atomic.AtomicBoolean(true);
        ((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("role","SECRETAIRE").put("isGlobal",false);
        var ownParish=info.path("paroisses").get(0).deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)info).putArray("paroisses").add(ownParish);
        server.createContext("/actuator/health",e->reply(e,200,"{\"status\":\"UP\"}"));server.createContext("/auth/login-multi-tenant",e->reply(e,200,"{}"));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/auth/logout",e->reply(e,200,"{}"));server.createContext("/paroisses",e->reply(e,200,"[{\"publicId\":\""+TestRequests.PARISH+"\",\"nom\":\"Saint Paul\",\"isActive\":true}]"));
        server.createContext("/type-demandes/",e->reply(e,200,c.path("types").toString()));server.createContext("/horaires/",e->reply(e,200,c.path("horaires").toString()));server.createContext("/type-paiement",e->reply(e,200,c.path("paiements").toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,c.path("forfaits").path(type).toString()));server.createContext("/demandes/",e->reply(e,200,"{\"content\":[],\"last\":true}"));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("bound.sqlite");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1366,768));stage[0].show();assertTrue(views[0].login.isDisabled());Platform.runLater(views[0].configureServer::fire);});await(()->deploymentDialog()!=null);
            fx(()->{var pane=deploymentDialog();((javafx.scene.control.TextField)pane.lookup("#deploymentServer")).setText(address);((javafx.scene.control.TextField)pane.lookup("#deploymentUser")).setText("admin");((javafx.scene.control.PasswordField)pane.lookup("#deploymentPassword")).setText("server admin password");((javafx.scene.control.Button)pane.lookup("#deploymentVerify")).fire();});
            await(()->((javafx.scene.control.ComboBox<?>)deploymentDialog().lookup("#deploymentParish")).getValue()!=null);
            fx(()->{var pane=deploymentDialog();captureNode(pane,"desktop-parish-deployment-preview.png");((javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().get(1))).fire();});await(()->deploymentDialog()==null);
            var binding=com.missanye.desktop.config.ServerSettings.deployment(file).orElseThrow();assertEquals(TestRequests.PARISH,binding.parishId());
            ((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("role","LECTEUR").put("isGlobal",false).putArray("permissions").add("demand:read").add("payment:read").add("invoice:read");
            fx(()->{controllers[0].close();controllers[0]=new WorkbenchController(views[0],file,null,binding,new com.missanye.desktop.service.DeviceCredentials(temp.resolve("device"),DeviceCredentialsTest.testProtector()));assertFalse(views[0].offlinePane.isVisible());capture(views[0],"desktop-parish-login-preview.png");views[0].username.setText("alice");views[0].password.setText("normal password");views[0].login.fire();});
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{assertTrue(views[0].parish.isDisabled());assertEquals(1,views[0].parish.getItems().size());assertEquals("Saint Paul",views[0].parish.getValue().label());assertFalse(views[0].save.isVisible(),"save");assertFalse(views[0].cash.isVisible(),"cash");assertFalse(views[0].edit.isVisible(),"draft edit");assertFalse(views[0].queue.isVisible(),"queue");assertFalse(views[0].sync.isVisible(),"sync");assertFalse(views[0].actionVisible("homeRequest"),"nav");assertTrue(views[0].receipt.isVisible(),"receipt");assertFalse(views[0].hasOpenDialog(),"dialog");capture(views[0],"desktop-parish-reader-preview.png");});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    @Test void offlineParishFinalizesReceivesCashThenReconnectsWithoutLosingSaisie()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var status=new java.util.concurrent.atomic.AtomicInteger(200);var created=new java.util.concurrent.atomic.AtomicReference<com.fasterxml.jackson.databind.JsonNode>();var calls=new java.util.concurrent.atomic.AtomicInteger();var gate=new java.util.concurrent.atomic.AtomicReference<java.util.concurrent.CountDownLatch>();var reconnectStarted=new java.util.concurrent.CountDownLatch(1);var operationGate=new java.util.concurrent.CountDownLatch(1);var operationStarted=new java.util.concurrent.CountDownLatch(1);
        var info=identity();((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("role","ADMIN").putArray("permissions").add("demand:read").add("demand:edit").add("demand:validate").add("payment:manage").add("invoice:read");var c=catalogue();String type=TestRequests.complete().path("typeDemandePublicId").asText();
        server.createContext("/auth/login-multi-tenant",e->{var latch=gate.get();if(status.get()==200&&latch!=null){reconnectStarted.countDown();try{latch.await(5,java.util.concurrent.TimeUnit.SECONDS);}catch(InterruptedException interrupted){Thread.currentThread().interrupt();}}reply(e,status.get(),"{}");});server.createContext("/auth/me",e->reply(e,200,info.toString()));
        server.createContext("/type-demandes/",e->reply(e,200,c.path("types").toString()));server.createContext("/horaires/",e->reply(e,200,c.path("horaires").toString()));server.createContext("/type-paiement",e->reply(e,200,c.path("paiements").toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,c.path("forfaits").path(type).toString()));
        server.createContext("/demandes/",e->reply(e,200,"{\"content\":"+(created.get()==null?"[]":"["+created.get()+"]")+",\"last\":true}"));
        server.createContext("/desktop/capabilities",e->reply(e,200,"{\"parishJournalVersion\":1}"));
        server.createContext("/desktop/operations",e->{try{var command=new ObjectMapper().readTree(e.getRequestBody());if("CREATE_DEMANDE".equals(command.path("kind").asText())){operationStarted.countDown();operationGate.await(5,java.util.concurrent.TimeUnit.SECONDS);}calls.incrementAndGet();var result=command.path("payload").deepCopy();if("CREATE_DEMANDE".equals(command.path("kind").asText())){((com.fasterxml.jackson.databind.node.ObjectNode)result).put("localReference",com.missanye.desktop.service.LocalRequestService.reference(command.path("operationId").asText())).put("publicId","a31c7ab4-2fae-4d78-a17b-0ff7653f4501").put("codeSuivie","MS-SP-ABCDEFGHJK").put("montant",2000).put("statutPaiement","NON_PAYE").put("statutValidation","VALIDEE").put("updatedAt","2026-11-10T10:00:00");created.set(result);}else{result=created.get().deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)result).put("statutPaiement","PAYE");created.set(result);}reply(e,200,result.toString());}catch(Exception failure){e.close();}});server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("resume.sqlite");var binding=new com.missanye.desktop.config.ParishDeployment(address,TestRequests.PARISH,"Saint Paul");var credentials=new com.missanye.desktop.service.DeviceCredentials(temp.resolve("resume-identity"),DeviceCredentialsTest.testProtector());
        var prepared=com.missanye.desktop.service.ParishLoginService.login(file,binding,credentials,"alice","normal password".toCharArray());
        var oldRows=new ObjectMapper().createArrayNode();oldRows.addObject().put("publicId","b31c7ab4-2fae-4d78-a17b-0ff7653f4501").put("paroissePublicId",TestRequests.PARISH).put("codeSuivie","MS-OLD-ABCDEFGHJK").put("montant",4000).put("statutPaiement","NON_PAYE").put("statutValidation","VALIDEE");prepared.store().put("demands:"+TestRequests.PARISH,oldRows);prepared.store().close();prepared.api().clear();status.set(503);
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,binding,credentials);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1366,768));stage[0].show();views[0].username.setText("alice");views[0].password.setText("normal password");views[0].login.fire();});await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{var step=views[0].demands.getColumns().get(2);step.setSortType(javafx.scene.control.TableColumn.SortType.ASCENDING);views[0].demands.getSortOrder().setAll(step);views[0].demandSearch.setText("MS-OLD");views[0].tabs.getSelectionModel().select(0);views[0].phone.setText("+22890123456");views[0].intention.setText("Intention enregistrée pendant la coupure");answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.NO);views[0].finalizeRequest.fire();});await(()->!views[0].workspace.isDisabled()&&views[0].demands.getItems().size()==2);
            fx(()->{assertTrue(views[0].demands.getSelectionModel().getSelectedItem().data().path("codeSuivie").asText().startsWith("MSL-"));assertFalse(views[0].cash.isDisabled());answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.OK_DONE);views[0].cash.fire();});await(()->!views[0].workspace.isDisabled()&&views[0].activityRows.size()==2);
            status.set(200);gate.set(new java.util.concurrent.CountDownLatch(1));fx(()->{assertFalse(views[0].sync.isVisible());assertFalse(views[0].auto.isVisible());assertFalse(views[0].session.getText().contains("Hors"));assertFalse(views[0].status.getText().contains("transmission"));assertEquals("Payée",views[0].demands.getColumns().get(2).getCellData(views[0].demands.getSelectionModel().getSelectedItem()));views[0].intention.setText("Saisie à conserver pendant la reconnexion");assertFalse(views[0].sync.isDisabled());views[0].sync.fire();});assertTrue(reconnectStarted.await(3,java.util.concurrent.TimeUnit.SECONDS));
            fx(()->{assertFalse(views[0].workspace.isDisabled());assertFalse(views[0].intention.isDisabled());});gate.get().countDown();assertTrue(operationStarted.await(3,java.util.concurrent.TimeUnit.SECONDS));fx(()->{assertFalse(views[0].workspace.isDisabled());assertFalse(views[0].intention.isDisabled());});operationGate.countDown();await(()->calls.get()==2&&views[0].activityRows.stream().allMatch(r->"SENT".equals(r.data().path("state").asText())));
            fx(()->{assertEquals("Saisie à conserver pendant la reconnexion",views[0].intention.getText());assertTrue(views[0].activityRows.stream().allMatch(r->"SENT".equals(r.data().path("state").asText())));assertEquals("PAYE",views[0].demandRows.get(0).data().path("statutPaiement").asText());assertFalse(views[0].hasOpenDialog());capture(views[0],"desktop-local-synchronized-preview.png");});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    private static javafx.scene.control.DialogPane serverDialog(){
        for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){
            if(window.getScene()==null)continue;var root=window.getScene().getRoot();var node=root instanceof javafx.scene.control.DialogPane?root:root.lookup(".dialog-pane");
            if(node instanceof javafx.scene.control.DialogPane pane&&pane.lookup("#serverAddress")!=null)return pane;
        }return null;
    }
    private static javafx.scene.control.Button saveServerButton(){var pane=serverDialog();return (javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().stream().filter(b->b.getButtonData()==javafx.scene.control.ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow());}
    @Test void serverConfigurationRequiresSuccessfulTestAndChangesLoginDestination()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var logins=new java.util.concurrent.atomic.AtomicInteger();
        server.createContext("/actuator/health",e->reply(e,200,"{\"status\":\"UP\"}"));server.createContext("/auth/login-multi-tenant",e->{logins.incrementAndGet();reply(e,401,"{}");});server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("configuration.sqlite");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,"http://localhost:8081/");stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1100,850));stage[0].show();Platform.runLater(views[0].configureServer::fire);});
            await(()->serverDialog()!=null);
            fx(()->{var pane=serverDialog();assertTrue(saveServerButton().isDisabled());((javafx.scene.control.TextField)pane.lookup("#serverAddress")).setText("http://invalid.example");((javafx.scene.control.Button)pane.lookup("#testServer")).fire();assertTrue(saveServerButton().isDisabled());((javafx.scene.control.TextField)pane.lookup("#serverAddress")).setText(address);((javafx.scene.control.Button)pane.lookup("#testServer")).fire();});
            await(()->!saveServerButton().isDisabled());
            fx(()->{var pane=serverDialog();assertTrue(((javafx.scene.control.Label)pane.lookup("#serverResultTitle")).getText().contains("réussie"));captureNode(pane,"desktop-server-settings-preview.png");((javafx.scene.control.TextField)pane.lookup("#serverAddress")).setText(address+"changed/");assertTrue(saveServerButton().isDisabled());((javafx.scene.control.Button)pane.lookup("#testServer")).fire();});
            await(()->((javafx.scene.control.Label)serverDialog().lookup("#serverResultTitle")).getText().contains("Échec"));
            fx(()->{var pane=serverDialog();assertTrue(saveServerButton().isDisabled());assertTrue(((javafx.scene.control.Label)pane.lookup("#serverResult")).getText().contains("code 404"));assertTrue(pane.getScene().getWindow() instanceof javafx.stage.Stage stageWindow&&stageWindow.isResizable());pane.getScene().getWindow().setWidth(540);pane.getScene().getWindow().setHeight(420);pane.applyCss();pane.layout();var save=saveServerButton();assertTrue(save.localToScene(save.getBoundsInLocal()).getMaxY()<=pane.getScene().getHeight());captureNode(pane,"desktop-server-failure-preview.png");((javafx.scene.control.TextField)pane.lookup("#serverAddress")).setText(address);((javafx.scene.control.Button)pane.lookup("#testServer")).fire();});
            await(()->!saveServerButton().isDisabled());fx(()->saveServerButton().fire());await(()->serverDialog()==null);
            assertEquals(address,com.missanye.desktop.config.ServerSettings.load(file,"https://example.com/"));
            fx(()->{views[0].username.setText("alice");views[0].password.setText("not persisted");views[0].login.fire();});
            await(()->!views[0].login.isDisabled()&&logins.get()==1);assertFalse(java.nio.file.Files.exists(file));
            fx(()->{controllers[0].close();controllers[0]=new WorkbenchController(views[0],file,null);assertTrue(views[0].login.isDisabled());assertTrue(views[0].serverEnvironment.getText().contains("rattaché"));});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    private static javafx.scene.control.DialogPane setupDialog(){
        for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows())){
            if(window.getScene()==null)continue;
            var root=window.getScene().getRoot();var node=root instanceof javafx.scene.control.DialogPane?root:root.lookup(".dialog-pane");
            if(node instanceof javafx.scene.control.DialogPane pane&&pane.lookup("#setupPassword")!=null)return pane;
        }
        return null;
    }
    @Test void firstConnectionConfirmsProtectionAndEnablesOfflineOnlyAfterPreparation()throws Exception{firstConnection(true);}
    @Test void interruptedFirstPreparationKeepsOfflineLockedAndCreatesNoVault()throws Exception{firstConnection(false);}
    private void firstConnection(boolean success)throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        var info=identity();var c=catalogue();String type=TestRequests.complete().path("typeDemandePublicId").asText();
        server.createContext("/auth/login-multi-tenant",e->reply(e,200,info.toString()));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/auth/logout",e->reply(e,200,"{}"));
        server.createContext("/type-demandes/",e->reply(e,200,c.path("types").toString()));server.createContext("/horaires/",e->reply(e,200,c.path("horaires").toString()));server.createContext("/type-paiement",e->reply(e,200,c.path("paiements").toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,c.path("forfaits").path(type).toString()));server.createContext("/demandes/paroisse/",e->reply(e,success?200:503,success?"{\"content\":[],\"last\":true}":"{\"message\":\"Service temporairement indisponible\"}"));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("first.sqlite");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,address);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1100,800));stage[0].show();views[0].username.setText("alice");assertTrue(views[0].offline.isDisabled());views[0].password.setText("server password");views[0].login.fire();});
            await(()->setupDialog()!=null);
            assertFalse(java.nio.file.Files.exists(file));
            fx(()->{
                var pane=setupDialog();var button=(javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().stream().filter(b->b.getButtonData()==javafx.scene.control.ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow());
                captureNode(pane,"desktop-first-connection-preview.png");assertTrue(button.isDisabled());
                ((javafx.scene.control.ComboBox<?>)pane.lookup("#setupParish")).getSelectionModel().select(1);
                ((javafx.scene.control.PasswordField)pane.lookup("#setupPassword")).setText("Local password 1234!");
                ((javafx.scene.control.PasswordField)pane.lookup("#setupConfirmation")).setText("Different password");assertTrue(button.isDisabled());
                ((javafx.scene.control.PasswordField)pane.lookup("#setupConfirmation")).setText("Local password 1234!");assertFalse(button.isDisabled());button.fire();
            });
            if(!success){
                await(()->setupDialog()==null&&!views[0].login.isDisabled()&&views[0].status.getText().contains("indisponible"));
                fx(()->{assertTrue(views[0].workspace.isDisabled());assertTrue(views[0].offline.isDisabled());});
                assertFalse(java.nio.file.Files.exists(file));return;
            }
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            assertEquals(LocalStore.ProfileStatus.READY,LocalStore.inspect(file,address,"alice"));
            fx(()->{assertEquals("Saint Pierre",views[0].parish.getValue().label());views[0].lock.fire();});
            await(()->views[0].workspace.isDisabled()&&!views[0].offline.isDisabled());server.stop(0);
            fx(()->{views[0].localPassword.setText("Local password 1234!");views[0].offline.fire();});
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null);
            fx(()->{assertEquals("Saint Pierre",views[0].parish.getValue().label());assertFalse(views[0].session.getText().contains("Hors ligne"));});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    @Test void refreshKeepsEditedFieldsAndSelectedPlan()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var loads=new java.util.concurrent.atomic.AtomicInteger();var json=new ObjectMapper();var info=identity();var c=catalogue();String type=TestRequests.complete().path("typeDemandePublicId").asText();String second="731c7ab4-2fae-4d78-a17b-0ff7653f4555";
        ((com.fasterxml.jackson.databind.node.ArrayNode)c.path("forfaits").path(type)).addObject().put("publicId",second).put("nomForfait","Deuxième forfait").put("nombreCelebration",1).put("montantForfait",5000);
        server.createContext("/auth/login-multi-tenant",e->reply(e,200,info.toString()));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/auth/logout",e->reply(e,200,"{}"));
        server.createContext("/type-demandes/",e->{var types=c.path("types").deepCopy();((com.fasterxml.jackson.databind.node.ObjectNode)types.get(0)).put("libelle","Normale v"+loads.incrementAndGet());reply(e,200,types.toString());});
        server.createContext("/horaires/",e->reply(e,200,c.path("horaires").toString()));server.createContext("/type-paiement",e->reply(e,200,c.path("paiements").toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,c.path("forfaits").path(type).toString()));server.createContext("/demandes/paroisse/",e->{var response=json.createObjectNode().put("last",true);var rows=response.putArray("content");if(loads.get()>1)rows.addObject().put("publicId","another-demand").put("intention","Demande ajoutée ailleurs");rows.addObject().put("publicId","selected-demand").put("intention","Demande sélectionnée");reply(e,200,response.toString());});server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("refresh.sqlite");prepare(file,address);var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,address);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1100,800));stage[0].show();views[0].username.setText("alice");views[0].password.setText("server password");views[0].localPassword.setText("Local password 1234!");views[0].login.fire();});
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getItems().size()==2);
            fx(()->{views[0].demands.getSelectionModel().selectFirst();views[0].plan.getSelectionModel().select(1);views[0].intention.setText("Cette intention doit survivre à l'actualisation");views[0].refresh.fire();var closed=new java.util.concurrent.atomic.AtomicBoolean();controllers[0].requestClose(()->closed.set(true));assertFalse(closed.get());assertTrue(views[0].status.getText().contains("opération est en cours"));});
            await(()->loads.get()>=2&&!views[0].workspace.isDisabled());
            fx(()->{assertEquals(second,views[0].plan.getValue().id());assertEquals("Cette intention doit survivre à l'actualisation",views[0].intention.getText());assertTrue(controllers[0].isDirty());assertEquals("selected-demand",views[0].demands.getSelectionModel().getSelectedItem().data().path("publicId").asText());});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }

    @Test void globalSeedAccountWithoutParishesGetsSuccessfulAuthenticationNotice()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var info=identity();((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("isGlobal",true);
        server.createContext("/auth/login-multi-tenant",e->reply(e,200,info.toString()));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/paroisses",e->reply(e,200,"[]"));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("global-empty.sqlite");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,address);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1024,700));stage[0].show();views[0].username.setText("admin");views[0].password.setText("seed password");views[0].login.fire();});
            await(()->views[0].hasOpenDialog()&&views[0].status.getText().contains("Connexion réussie"));
            fx(()->{assertTrue(views[0].workspace.isDisabled());assertTrue(views[0].loginStatus.getText().contains("compte administrateur vérifié"));answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.OK_DONE);});
            await(()->!views[0].hasOpenDialog());assertFalse(java.nio.file.Files.exists(file));
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    @Test void failedInitialParishLoadDoesNotCreateAnUnusableOfflineProfile()throws Exception{
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);var info=identity();((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("isGlobal",true);
        server.createContext("/auth/login-multi-tenant",e->reply(e,200,info.toString()));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/paroisses",e->reply(e,503,"{}"));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort();Path file=temp.resolve("first-login.sqlite");var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,address);stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1100,800));stage[0].show();views[0].username.setText("alice");views[0].password.setText("server password");views[0].localPassword.setText("Local password 1234!");views[0].login.fire();});
            await(()->views[0].status.getText().contains("indisponible")&&!views[0].login.isDisabled());
            assertFalse(java.nio.file.Files.exists(file));
            fx(()->{assertTrue(views[0].workspace.isDisabled());assertTrue(views[0].password.getText().isEmpty());assertTrue(views[0].localPassword.getText().isEmpty());});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    private static javafx.scene.control.DialogPane openDialog(){
        for(var window:java.util.List.copyOf(javafx.stage.Window.getWindows()))if(window.getScene()!=null&&window.getScene().getRoot() instanceof javafx.scene.control.DialogPane pane)return pane;return null;
    }
    private static void inDialog(java.util.function.Consumer<javafx.scene.control.DialogPane> action){Platform.runLater(()->{var pane=openDialog();assertNotNull(pane,"Dialogue attendu");action.accept(pane);});}
    private static void press(javafx.scene.control.DialogPane pane,javafx.scene.control.ButtonBar.ButtonData data){((javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().stream().filter(b->b.getButtonData()==data).findFirst().orElseThrow())).fire();}
    @Test void dailyWorkIsReadableAndOnlyShowsWhatApplies()throws Exception{
        var json=new ObjectMapper();var info=identity();
        var permissions=((com.fasterxml.jackson.databind.node.ObjectNode)info.path("user")).put("role","SECRETAIRE").putArray("permissions");
        for(String p:java.util.List.of("demand:read","demand:edit","demand:validate","demand:delete","payment:manage","payment:read","invoice:read","treasury:read","schedule:read","schedule:manage","liturgy:manage","request-type:read","request-type:manage","pricing:read","pricing:manage","user:manage","choir:read","profile:read","dashboard:view"))permissions.add(p);
        var c=catalogue();String type=TestRequests.complete().path("typeDemandePublicId").asText();
        var plans=(com.fasterxml.jackson.databind.node.ArrayNode)c.path("forfaits").path(type);var novena=((com.fasterxml.jackson.databind.node.ObjectNode)plans.get(0)).deepCopy();novena.put("publicId","731c7ab4-2fae-4d78-a17b-0ff7653f4599").put("nomForfait","Neuvaine").put("nombreCelebration",9).put("nombreJour",9).put("montantForfait",18000);plans.add(novena);
        String[][] people={{"Claire","Mensah","Action de grâce pour la famille","PAYE","VALIDEE"},{"Ama","Amega","Pour l'anniversaire de mariage de nos parents","NON_PAYE","VALIDEE"},{"Pierre","Dossou","Repos de l'âme de Marie Dossou","NON_PAYE","EN_ATTENTE"},{"","","Pour les malades de la paroisse","ECHOUE","VALIDEE"}};
        var rows=json.createArrayNode();for(int i=0;i<people.length;i++){var p=people[i];var row=rows.addObject().put("publicId","demo-"+i).put("codeSuivie","MS-SP-AB12CD34E"+i).put("prenomFidele",p[0]).put("nomFidele",p[1]).put("telFidele","+2289012345"+i).put("intention",p[2]).put("montant",2000+i*1500).put("statutPaiement",p[3]).put("statutValidation",p[4]).put("statutDemande",p[4]).put("createdAt","2026-12-2"+i+"T09:00:00").put("validationRequise",i==2).put("paiementDisponible",i!=2);row.putArray("datesCelebration").add("2027-01-1"+i);}
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/",e->reply(e,200,"[]"));server.createContext("/auth/login-multi-tenant",e->reply(e,200,"{}"));server.createContext("/auth/me",e->reply(e,200,info.toString()));
        server.createContext("/type-demandes/",e->reply(e,200,c.path("types").toString()));server.createContext("/horaires/",e->reply(e,200,c.path("horaires").toString()));server.createContext("/type-paiement",e->reply(e,200,c.path("paiements").toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,plans.toString()));
        server.createContext("/demandes/",e->reply(e,200,"{\"content\":"+rows+",\"last\":true}"));server.createContext("/desktop/",e->reply(e,200,"{\"revision\":\""+"a".repeat(64)+"\",\"parishJournalVersion\":1}"));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("daily.sqlite");var binding=new com.missanye.desktop.config.ParishDeployment(address,TestRequests.PARISH,"Saint Paul");
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,binding,new com.missanye.desktop.service.DeviceCredentials(temp.resolve("daily-device"),DeviceCredentialsTest.testProtector()));stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1280,768));stage[0].show();views[0].username.setText("alice");views[0].password.setText("normal password");views[0].login.fire();});
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null&&views[0].demandRows.size()==4);
            fx(()->{
                var v=views[0];assertEquals("alice · Secrétaire",v.session.getText());assertFalse(v.actionVisible("toolbar"));assertEquals(java.util.List.of("Répondre à Pierre Dossou","Encaisser","Encaisser"),lines(v,"homeTodo").stream().map(line->line.getAccessibleText().replaceAll("^(Encaisser).*","$1").replaceAll(",.*","")).toList());capture(v,"desktop-daily-home.png");
                button(v.root,"navDemands").fire();assertEquals(1,v.tabs.getSelectionModel().getSelectedIndex());
                assertFalse(v.actionVisible("demandActions"));assertFalse(v.actionVisible("demandReset"));assertEquals(3,v.demands.getItems().size());v.demandFilter.setValue(WorkbenchView.ALL);assertEquals(4,v.demands.getItems().size());capture(v,"desktop-daily-demands.png");
                v.demandSearch.setText("dossou");assertEquals("1 trouvée sur 4",text(v,"demandResult"));assertTrue(v.actionVisible("demandReset"));
                v.demands.getSelectionModel().selectFirst();assertTrue(v.actionVisible("demandActions"));assertTrue(v.cash.isDisabled());assertTrue(v.validate.isVisible());assertFalse(v.cash.isVisible());assertEquals("Cette demande doit être acceptée avant l’encaissement.",((javafx.scene.control.Label)v.root.lookup("#actionHint")).getText());assertTrue(v.root.lookup("#demandFacts").lookupAll(".label").stream().anyMatch(label->((javafx.scene.control.Label)label).getText().contains("+22890123452")));
                capture(v,"desktop-daily-selected.png");
                inDialog(pane->{assertEquals(3,pane.getButtonTypes().size());captureNode(pane,"desktop-daily-decision.png");press(pane,javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);});v.validate.fire();assertEquals(0,v.activityRows.size());
                inDialog(pane->{var delete=(javafx.scene.control.Button)pane.lookupButton(pane.getButtonTypes().stream().filter(b->b.getButtonData()==javafx.scene.control.ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow());assertFalse(delete.isDefaultButton(),"Entrée ne doit pas supprimer");assertTrue(delete.getStyleClass().contains("danger-button"));captureNode(pane,"desktop-daily-delete.png");press(pane,javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);});v.remove.fire();assertEquals(0,v.activityRows.size());
                ((javafx.scene.control.Button)v.root.lookup("#demandReset")).fire();assertEquals(4,v.demands.getItems().size());
                v.root.fireEvent(new javafx.scene.input.KeyEvent(javafx.scene.input.KeyEvent.KEY_PRESSED,"","",javafx.scene.input.KeyCode.N,false,true,false,false));assertEquals(0,v.tabs.getSelectionModel().getSelectedIndex(),"Ctrl+N ouvre une nouvelle demande");
                assertFalse(v.actionVisible("extraDatesBox"));assertEquals("08:00:00",v.schedule.getValue().data().path("heureCelebration").asText());assertEquals(1,((javafx.scene.layout.FlowPane)v.root.lookup("#hours")).getChildren().size());capture(v,"desktop-daily-form.png");
                var pay=v.finalizeRequest;assertTrue(pay.localToScene(pay.getBoundsInLocal()).getMaxY()<v.root.getHeight()-20,"Finaliser reste visible sans défiler");
                v.plan.getSelectionModel().select(1);assertTrue(v.actionVisible("extraDatesBox"));assertEquals(8,v.extraDates.getItems().size());v.plan.getSelectionModel().select(0);
                v.phone.setText("90 12 34 56");v.finalizeRequest.fire();assertTrue(v.intention.getStyleClass().contains("field-invalid"));assertTrue(v.actionVisible("formError"));assertFalse(v.status.isVisible(),"L’erreur ne s’affiche qu’une fois");capture(v,"desktop-daily-error.png");
                v.surname.setText("Mensah");v.firstname.setText("Claire");v.intention.setText("Action de grâce pour la famille");assertFalse(v.intention.getStyleClass().contains("field-invalid"));
                inDialog(pane->{assertTrue(pane.getContentText().contains("+22890123456"));assertTrue(pane.getContentText().contains("à 8\u00a0h"));captureNode(pane,"desktop-daily-recap.png");press(pane,javafx.scene.control.ButtonBar.ButtonData.OK_DONE);});v.finalizeRequest.fire();
            });
            await(()->!views[0].workspace.isDisabled()&&views[0].demandRows.size()==5);fx(()->{assertEquals(2,views[0].activityRows.size(),"Enregistrer et encaisser en une seule fois");assertEquals("Payée",text(views[0],"nextTitle"));assertTrue(views[0].receipt.getStyleClass().contains("primary-button"));assertFalse(views[0].cash.isVisible());capture(views[0],"desktop-daily-paid.png");views[0].tabs.getSelectionModel().select(2);views[0].outbox.getSelectionModel().selectFirst();capture(views[0],"desktop-daily-activity.png");});
            var several=java.util.Set.of("navTreasury","navCatalog","navCalendar","navProfile");
            for(var entry:com.missanye.desktop.admin.ParishModules.MENU){
                String nav=entry.button();if(!views[0].actionVisible(nav))continue;
                fx(()->{views[0].navigation(nav).fire();assertEquals(4,views[0].tabs.getSelectionModel().getSelectedIndex(),nav);assertEquals(entry.title(),text(views[0],"pageTitle"));assertFalse(views[0].hasOpenDialog());});
                await(()->ready(views[0].root,"administrationRefresh"));
                fx(()->{if(several.contains(nav)&&!nav.equals("navProfile"))assertTrue(views[0].root.lookupAll(".section-tab").size()>=2,nav);assertNull(views[0].root.lookup("#administrationModule"));capture(views[0],"desktop-daily-"+nav+".png");});
            }
            // Quitter une rubrique avec une saisie en cours demande confirmation.
            fx(()->views[0].navigation("navCalendar").fire());await(()->ready(views[0].root,"administrationNew"));
            fx(()->{var v=views[0];button(v.root,"administrationNew").fire();((javafx.scene.control.TextField)v.root.lookup("#admin-libelle")).setText("Messe du soir");
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);button(v.root,"navHome").fire();assertEquals(4,v.tabs.getSelectionModel().getSelectedIndex());assertEquals("Messe du soir",((javafx.scene.control.TextField)v.root.lookup("#admin-libelle")).getText());capture(v,"desktop-daily-schedule-form.png");
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.OK_DONE);button(v.root,"navHome").fire();assertEquals(3,v.tabs.getSelectionModel().getSelectedIndex());assertNull(v.root.lookup("#parishAdministration"));});
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
    /** Image nette, telle qu'on la voit sur un écran d'ordinateur récent. */
    private static void sharp(javafx.scene.Parent node,String name){
        node.applyCss();node.layout();var settings=new javafx.scene.SnapshotParameters();settings.setTransform(javafx.scene.transform.Transform.scale(1.5,1.5));var image=node.snapshot(settings,null);int width=(int)image.getWidth(),height=(int)image.getHeight();
        var buffer=new int[width*height];image.getPixelReader().getPixels(0,0,width,height,javafx.scene.image.PixelFormat.getIntArgbInstance(),buffer,0,width);var out=new java.awt.image.BufferedImage(width,height,java.awt.image.BufferedImage.TYPE_INT_ARGB);out.setRGB(0,0,width,height,buffer,0,width);
        try{javax.imageio.ImageIO.write(out,"png",Path.of("target",name).toFile());}catch(java.io.IOException e){throw new RuntimeException(e);}
    }
    @Test void parishPagesShowTheirListsAndOpenEachFile()throws Exception{
        var json=new ObjectMapper();var today=java.time.LocalDate.now(java.time.ZoneId.of("Africa/Lome"));String id="731c7ab4-2fae-4d78-a17b-0ff7653f46";
        var info=json.createObjectNode();var permissions=info.putObject("user").put("id","anne-id").put("username","anne").put("role","ADMIN").putArray("permissions");info.putArray("paroisses").addObject().put("id",TestRequests.PARISH).put("nom","Saint-Augustin");
        for(String p:java.util.List.of("demand:read","demand:edit","demand:validate","demand:delete","demand:audit","payment:manage","payment:read","invoice:read","treasury:read","treasury:manage","schedule:read","schedule:manage","liturgy:manage","request-type:read","request-type:manage","pricing:read","pricing:manage","user:manage","choir:read","choir:manage","choir:invite","profile:read","dashboard:view","celebration:manage","celebration-schedule:manage","parish:read","parish-settings:manage","pastoral:read","pastoral:manage","collection:read","collection:write","receipt:manage"))permissions.add(p);
        var types=json.readTree(("[{'publicId':'"+id+"01','libelle':'Messe d’intention','description':'Pour un défunt, un merci, une guérison…','typeDemandeEnum':'EUCHARISTIE','delaiMinimumHeures':24,'joursCelebrationAutorises':['LUNDI','MARDI','MERCREDI','JEUDI','VENDREDI','SAMEDI','DIMANCHE'],'isActive':true}]").replace('\'','"'));
        var plans=json.createArrayNode();String[][] offers={{"02","Messe ordinaire","NORMALE","2000","1"},{"03","Messe du dimanche","DOMINICALE","5000","1"},{"04","Neuvaine","NORMALE","18000","9"},{"05","Messe spéciale","SPECIALE","20000","1"}};
        for(var o:offers){var plan=plans.addObject().put("publicId",id+o[0]).put("typeDemandePublicId",id+"01").put("nomForfait",o[1]).put("natureForfait",o[2]).put("montantForfait",Integer.parseInt(o[3])).put("nombreCelebration",Integer.parseInt(o[4])).put("nombreJour",Integer.parseInt(o[4])).put("heurePersonnalise",o[2].equals("SPECIALE")).put("isActive",true);var days=plan.putArray("joursCelebrationAutorises");for(String day:com.missanye.desktop.admin.ParishModules.DAYS)if(day.equals("DIMANCHE")?!o[2].equals("NORMALE")||!o[4].equals("1"):!o[2].equals("DOMINICALE"))days.add(day);}
        var hours=json.createArrayNode();int number=10;for(String day:com.missanye.desktop.admin.ParishModules.DAYS)for(var mass:day.equals("DIMANCHE")?new String[][]{{"06:30:00","Première messe"},{"09:00:00","Grand-messe"},{"18:00:00","Messe des jeunes"}}:new String[][]{{"06:00:00","Messe du matin"},{"18:30:00","Messe du soir"}})hours.addObject().put("publicId",id+number++).put("jourSemaine",day).put("heureCelebration",mass[0]).put("libelle",mass[1]).put("isActive",true);
        String[][] people={{"Claire","Mensah","Pour le repos de l’âme de Kossi Mensah","PAYE","VALIDEE","2000"},{"Ama","Amega","Action de grâce pour l’anniversaire de nos parents","NON_PAYE","VALIDEE","2000"},{"Pierre","Dossou","Pour la guérison de Marie Dossou","NON_PAYE","EN_ATTENTE","20000"},{"","","Pour les malades de la paroisse","NON_PAYE","VALIDEE","5000"},{"Akouvi","Lawson","Pour la protection de la famille Lawson","PAYE","VALIDEE","2000"},{"Yao","Koffi","Action de grâce pour la réussite d’Esther","PAYE","VALIDEE","18000"}};
        var rows=json.createArrayNode();for(int i=0;i<people.length;i++){var p=people[i];var row=rows.addObject().put("publicId",id+(50+i)).put("paroissePublicId",TestRequests.PARISH).put("codeSuivie","MS-SA-K7PQ2M"+(i+2)+"XD"+(i+3)).put("prenomFidele",p[0]).put("nomFidele",p[1]).put("telFidele","+2289012345"+i).put("intention",p[2]).put("montant",Integer.parseInt(p[5])).put("statutPaiement",p[3]).put("statutValidation",p[4]).put("statutDemande",p[4]).put("createdAt",today.minusDays(3)+"T09:1"+i+":00").put("validationRequise",i==2).put("paiementDisponible",i!=2).put("typeDemandeLibelle","Messe d’intention");row.putArray("datesCelebration").add(today.plusDays(i==0||i==4?0:i+1).toString());for(var slot:hours)if(slot.path("jourSemaine").asText().equals(com.missanye.desktop.admin.ParishModules.DAYS.get(today.plusDays(i==0||i==4?0:i+1).getDayOfWeek().getValue()-1))){row.put("horairePublicId",slot.path("publicId").asText());row.put("heureCelebration",slot.path("heureCelebration").asText());break;}}
        var day=today.toString();java.util.function.Function<String,String> q=text->text.replace('\'','"');
        var answers=new java.util.LinkedHashMap<String,String>();
        answers.put("/admin/users/paroisse/",q.apply("[{'publicId':'"+id+"70','prenom':'Anne','nom':'Martin','username':'anne','email':'anne@example.test','telephone':'+22890000001','role':'ADMIN','isActive':true},{'publicId':'"+id+"71','prenom':'Père Luc','nom':'Agbeko','username':'pere.luc','email':'luc@example.test','role':'CURE','isActive':true},{'publicId':'"+id+"72','prenom':'Afi','nom':'Togbé','username':'afi','role':'SECRETAIRE','isActive':false}]"));
        answers.put("/admin/profile",q.apply("{'username':'anne','role':'ADMIN','nom':'Martin','prenom':'Anne','email':'anne@example.test','telephone':'+22890000001'}"));
        answers.put("/admin/profile/email",q.apply("{'email':'anne.martin@gmail.com','expiresInMinutes':10}"));
        answers.put("/admin/profile/email/confirm",q.apply("{'username':'anne','role':'ADMIN','nom':'Martin','prenom':'Anne','email':'anne.martin@gmail.com','emailVerified':true}"));
        answers.put("/details-paiement/caisse/paroisse/",q.apply("{'totalDuJour':7000,'totalDuMois':148000,'total':1260000,'encaissements':[{'publicId':'"+id+"80','fidele':'Claire Mensah','montant':2000,'dateEncaissement':'"+day+"T08:20:00','encaisseurNom':'Afi Togbé'},{'publicId':'"+id+"81','fidele':'Akouvi Lawson','montant':5000,'dateEncaissement':'"+day+"T09:05:00','encaisseurNom':'Afi Togbé'}]}"));
        String drawer="{'secretaireId':'"+id+"74','nom':'Afi Togbé','nombre':2,'attendu':7000,'premier':'"+day+"T08:20:00','aMoi':true,'aCloturer':true}",closing="{'publicId':'"+id+"75','secretaireId':'"+id+"74','secretaire':'Afi Togbé','compte':6500,'clotureLe':'"+day+"T12:00:00','statut':'REMISE'}";
        answers.put("/caisse/paroisse/",q.apply("{'ouvertes':["+drawer+"],'aRecevoir':[],'historique':[]}"));
        answers.put("/comptabilite/comptes/",q.apply("{'soldeDisponible':86000,'soldeEnAttente':12000}"));answers.put("/comptabilite/reversements/",q.apply("[{'publicId':'"+id+"82','montant':150000,'statut':'EN_ATTENTE','motif':'Travaux de la sacristie','createdAt':'"+day+"T10:00:00'}]"));
        answers.put("/facture/paroisse/",q.apply("[{'publicId':'"+id+"83','refFacture':'FAC-2026-0141','montant':2000,'statutPaiement':'PAYE','dateEmission':'"+day+"T08:21:00','codeSuivieDemande':'MS-SA-K7PQ2M2XD3'}]"));
        answers.put("/dashboard/",q.apply("[{'demandeDatePublicId':'"+id+"84','heureCelebration':'06:00:00','intention':'Pour le repos de l’âme de Kossi Mensah','fidele':'Claire Mensah','codeSuivie':'MS-SA-K7PQ2M2XD3','telFidele':'+22890123450','celebre':true},{'demandeDatePublicId':'"+id+"85','heureCelebration':'18:30:00','intention':'Pour la protection de la famille Lawson','fidele':'Akouvi Lawson','codeSuivie':'MS-SA-K7PQ2M6XD7','telFidele':'+22890123454','celebre':false,'modifiable':true}]"));
        String parish=q.apply("{'publicId':'"+TestRequests.PARISH+"','nom':'Paroisse Saint-Augustin','adresse':'Amoutivé, Lomé','email':'secretariat@example.test','telephone':'+22822000000'}");
        String team=q.apply("'participants':[{'id':'p1','name':'Père Luc Agbeko','active':true,'serviceCodes':['CELEBRANT']},{'id':'p2','name':'Esther Koffi','active':true,'serviceCodes':['READER']}],'roles':[{'code':'CELEBRANT','label':'Célébrant'},{'code':'READER','label':'Première lecture'}]");
        answers.put("/paroisses/"+TestRequests.PARISH+"/liturgie",q.apply("{")+team+q.apply(",'events':[{'id':'"+id+"90','version':1,'title':'Grand-messe du dimanche','startsAt':'"+today.withDayOfMonth(1)+"T09:00:00','endsAt':'"+today.withDayOfMonth(1)+"T10:30:00','place':'Église','status':'DRAFT','assignments':[{'roleCode':'CELEBRANT','participantId':'p1'},{'roleCode':'READER','participantId':'p2'}]},{'id':'"+id+"91','version':1,'title':'Messe des jeunes','startsAt':'"+today.withDayOfMonth(1)+"T18:00:00','endsAt':'"+today.withDayOfMonth(1)+"T19:00:00','place':'Église','status':'PUBLISHED','assignments':[]}]}"));
        answers.put("/paroisses/"+TestRequests.PARISH+"/quetes",q.apply("{'total':2,'closed':false,'categories':[{'code':'FIRST','label':'Première quête','active':true},{'code':'SECOND','label':'Deuxième quête','active':true}],'entries':[{'id':'"+id+"92','version':1,'title':'Quête du dimanche','collectedOn':'"+today.withDayOfMonth(1)+"','status':'DRAFT','computedTotal':84500,'declaredTotal':84500,'lines':[{'categoryCode':'FIRST','amount':52000,'place':'Église','celebrationTime':'09:00'},{'categoryCode':'SECOND','amount':32500,'place':'Église','celebrationTime':'09:00'}]},{'id':'"+id+"93','version':1,'title':'Quête impérée','collectedOn':'"+today.withDayOfMonth(1)+"','status':'VALIDATED','computedTotal':61000,'lines':[{'categoryCode':'FIRST','amount':61000,'place':'Église'}]}]}"));
        answers.put("/paroisses/"+TestRequests.PARISH+"/pastorale",q.apply("{'people':[{'id':'p1','version':1,'values':{'name':'Père Luc Agbeko','kind':'PRIEST'}}],'structures':[{'id':'s1','version':1,'values':{'name':'Conseil pastoral','kind':'CPP','active':true}}],'mandates':[],'choirs':[],'celebrations':[],'years':[{'id':'y1','version':1,'values':{'name':'Année 2026–2027','startsOn':'2026-10-01','endsOn':'2027-09-30'}}],'activities':[{'id':'"+id+"94','version':1,'values':{'title':'Récollection des lecteurs','startsOn':'"+day+"','time':'15:00','place':'Salle paroissiale','yearId':'y1','frequency':'ONCE','durationMinutes':120,'state':'DRAFT'}},{'id':'"+id+"95','version':1,'values':{'title':'Réunion du conseil pastoral','startsOn':'"+day+"','time':'18:30','place':'Presbytère','yearId':'y1','frequency':'ONCE','durationMinutes':60,'state':'PUBLISHED'}}]}"));
        answers.put("/paroisses/"+TestRequests.PARISH+"/chorales",q.apply("[{'publicId':'"+id+"96','nom':'Chorale Sainte-Cécile','description':'Messe de 9 h'}]"));answers.put("/paroisses/",parish);
        var server=com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1",0),0);server.createContext("/",e->reply(e,200,"[]"));
        server.createContext("/auth/login-multi-tenant",e->reply(e,200,"{}"));server.createContext("/auth/me",e->reply(e,200,info.toString()));server.createContext("/type-demandes/",e->reply(e,200,types.toString()));server.createContext("/forfait-tarifs/",e->reply(e,200,plans.toString()));
        server.createContext("/horaires/",e->reply(e,200,e.getRequestURI().getPath().contains("programme")?"[{\"date\":\""+day+"\",\"creneaux\":[{\"horairePublicId\":\""+id+"10\",\"heureCelebration\":\"06:00:00\",\"libelle\":\"Messe du matin\",\"natureHonoraire\":\"NORMALE\"},{\"horairePublicId\":\""+id+"11\",\"heureCelebration\":\"18:30:00\",\"libelle\":\"Messe du soir\",\"natureHonoraire\":\"NORMALE\"}]}]":hours.toString()));
        server.createContext("/type-paiement",e->reply(e,200,"[{\"publicId\":\""+id+"40\",\"libelle\":\"Espèces\",\"mode\":\"ESPECES\"}]"));server.createContext("/demandes/",e->reply(e,200,"{\"content\":"+rows+",\"last\":true}"));server.createContext("/desktop/",e->reply(e,200,"{\"revision\":\""+"a".repeat(64)+"\",\"parishJournalVersion\":1}"));
        answers.forEach((path,body)->server.createContext(path,e->reply(e,200,body)));
        var closings=new java.util.concurrent.LinkedBlockingQueue<String>();var closed=new java.util.concurrent.atomic.AtomicBoolean();
        server.createContext("/caisse/paroisse/"+TestRequests.PARISH+"/clotures",e->{closings.add(new String(e.getRequestBody().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8));if(closings.size()==1)reply(e,409,q.apply("{'message':'La caisse a changé pendant le comptage.'}"));else{closed.set(true);reply(e,201,q.apply(closing));}});
        server.removeContext("/caisse/paroisse/");server.createContext("/caisse/paroisse/",e->reply(e,200,q.apply("{'ouvertes':["+(closed.get()?"":drawer)+"],'aRecevoir':["+(closed.get()?closing:"")+"],'historique':[]}")));server.start();
        String address="http://127.0.0.1:"+server.getAddress().getPort()+"/";Path file=temp.resolve("pages.sqlite");var binding=new com.missanye.desktop.config.ParishDeployment(address,TestRequests.PARISH,"Saint-Augustin");
        var views=new WorkbenchView[1];var controllers=new WorkbenchController[1];var stage=new javafx.stage.Stage[1];
        try{
            fx(()->{views[0]=new WorkbenchView();controllers[0]=new WorkbenchController(views[0],file,null,binding,new com.missanye.desktop.service.DeviceCredentials(temp.resolve("pages-device"),DeviceCredentialsTest.testProtector()));stage[0]=new javafx.stage.Stage();stage[0].setScene(new javafx.scene.Scene(views[0].root,1280,800));stage[0].show();views[0].username.setText("anne");views[0].password.setText("normal password");views[0].login.fire();});
            await(()->!views[0].workspace.isDisabled()&&views[0].plan.getValue()!=null&&views[0].demandRows.size()==6);
            fx(()->{
                var v=views[0];assertEquals("Encaisser",lines(v,"homeTodo").get(1).getAccessibleText().substring(0,9));sharp(v.root,"bureau-01-aujourdhui.png");
                button(v.root,"homeRequest").fire();((javafx.scene.control.Button)((javafx.scene.layout.FlowPane)v.root.lookup("#intentionIdeas")).getChildren().get(0)).fire();assertEquals("Pour le repos de l’âme de ",v.intention.getText());v.intention.appendText("Kossi Mensah");v.firstname.setText("Claire");v.surname.setText("Mensah");v.phone.setText("90 12 34 50");
                var shown=((javafx.scene.layout.FlowPane)v.root.lookup("#hours")).getChildren();assertTrue(shown.size()>=2);((javafx.scene.control.ToggleButton)shown.get(1)).fire();assertEquals(v.schedule.getItems().get(1),v.schedule.getValue());sharp(v.root,"bureau-02-nouvelle-demande.png");
                inDialog(pane->{sharp(pane,"bureau-03-verifier.png");press(pane,javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);});v.finalizeRequest.fire();assertEquals(0,v.activityRows.size(),"« Revenir » n’enregistre rien");
                button(v.root,"offerToggle").fire();v.plan.getSelectionModel().select(2);assertEquals(8,v.extraDates.getItems().size());sharp(v.root,"bureau-04-neuvaine.png");
                answerNextDialog(javafx.scene.control.ButtonBar.ButtonData.NO);v.fresh.fire();assertTrue(v.intention.getText().isEmpty());assertFalse(v.actionVisible("offerBox"));assertEquals(1,v.plan.getValue().data().path("nombreCelebration").asInt());
                button(v.root,"navDemands").fire();v.demandFilter.setValue(WorkbenchView.ALL);v.demands.getSelectionModel().select(1);assertTrue(v.cash.isVisible());assertTrue(v.cash.getText().startsWith("Encaisser 2"));sharp(v.root,"bureau-05-demandes.png");
                inDialog(pane->{
                    var print=pane.lookupButton(pane.getButtonTypes().stream().filter(b->b.getButtonData()==javafx.scene.control.ButtonBar.ButtonData.OK_DONE).findFirst().orElseThrow());
                    var masses=(javafx.scene.control.ListView<?>)pane.lookup("#sheetMasses");((javafx.scene.control.CheckBox)pane.lookup(".check-box")).setSelected(true);
                    ((javafx.scene.control.DatePicker)pane.lookup(".date-picker")).setValue(java.time.LocalDate.now().minusYears(2));assertTrue(masses.getItems().isEmpty());assertTrue(print.isDisabled(),"Rien à imprimer ce jour-là");
                    ((javafx.scene.control.DatePicker)pane.lookup(".date-picker")).setValue(java.time.LocalDate.parse(v.demandRows.get(0).data().path("datesCelebration").get(0).asText()));
                    assertFalse(masses.getItems().isEmpty());assertNotNull(masses.getSelectionModel().getSelectedItem(),"Une messe est déjà choisie");assertFalse(print.isDisabled());
                    if(masses.getItems().size()>1)assertNotEquals(masses.getItems().size()-1,masses.getSelectionModel().getSelectedIndex(),"Par défaut, une seule messe");
                    sharp(pane,"bureau-06b-imprimer.png");press(pane,javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);});
                v.printIntention.fire();
            });
            var pictures=new java.util.LinkedHashMap<String,String>();pictures.put("navCelebrations","06-intentions-a-lire");pictures.put("navPayments","07-paiements");pictures.put("navTreasury","08-tresorerie");pictures.put("navInvoices","10-factures");pictures.put("navChoirs","15-chorales");pictures.put("navCalendar","16-horaires");pictures.put("navCatalog","18-demandes-proposees");pictures.put("navTeam","21-equipe");
            for(var picture:pictures.entrySet()){
                fx(()->views[0].navigation(picture.getKey()).fire());await(()->ready(views[0].root,"administrationRefresh"));
                fx(()->{var table=(javafx.scene.control.TableView<?>)views[0].root.lookup("#administrationTable");assertFalse(table.getItems().isEmpty(),picture.getKey());if(java.util.Set.of("navCelebrations","navTeam","navPayments").contains(picture.getKey()))table.getSelectionModel().select(1);sharp(views[0].root,"bureau-"+picture.getValue()+".png");});
            }
            var tabs=new java.util.LinkedHashMap<String,String[]>();tabs.put("navTreasury",new String[]{null,"09-paye-en-ligne","09b-virements"});tabs.put("navCalendar",new String[]{null,"17-un-jour-precis"});tabs.put("navCatalog",new String[]{null,"19-tarifs"});tabs.put("navProfile",new String[]{"22-mon-profil","22b-mot-de-passe"});
            for(var tab:tabs.entrySet()){
                fx(()->views[0].navigation(tab.getKey()).fire());
                for(int i=0;i<tab.getValue().length;i++){int index=i;await(()->ready(views[0].root,"administrationRefresh"));if(tab.getValue()[i]==null)continue;
                    fx(()->((javafx.scene.control.ToggleButton)new java.util.ArrayList<>(views[0].root.lookupAll(".section-tab")).get(index)).fire());await(()->ready(views[0].root,"administrationRefresh"));fx(()->sharp(views[0].root,"bureau-"+tab.getValue()[index]+".png"));}
            }
            // La caisse se compte et se clôture ici ; un refus du serveur garde la saisie.
            fx(()->views[0].navigation("navTreasury").fire());await(()->ready(views[0].root,"administrationRefresh")&&views[0].root.lookup("#closeDrawer")!=null);
            Platform.runLater(()->button(views[0].root,"closeDrawer").fire());await(()->openDialog()!=null&&openDialog().lookup("#drawerCounted")!=null);
            fx(()->{var pane=openDialog();button(pane,"drawerConfirm").fire();assertTrue(pane.lookup("#drawerProblem").isVisible());var counted=(javafx.scene.control.TextField)pane.lookup("#drawerCounted");counted.setText("abc");assertEquals("",counted.getText());counted.setText("7 000");assertFalse(pane.lookup("#drawerReason").getParent().isVisible());counted.setText("6500");assertTrue(pane.lookup("#drawerReason").getParent().isVisible());button(pane,"drawerConfirm").fire();assertTrue(closings.isEmpty(),"Un écart sans explication ne part pas");});
            fx(()->{var pane=openDialog();((javafx.scene.control.TextField)pane.lookup("#drawerReason")).setText("Monnaie rendue en trop");sharp(pane,"bureau-08b-cloture.png");button(pane,"drawerConfirm").fire();});
            await(()->openDialog()!=null&&openDialog().lookup("#drawerProblem").isVisible());
            fx(()->{var pane=openDialog();assertEquals("6500",((javafx.scene.control.TextField)pane.lookup("#drawerCounted")).getText());button(pane,"drawerConfirm").fire();});
            await(()->openDialog()==null&&ready(views[0].root,"administrationRefresh")&&views[0].root.lookup("#closeDrawer")==null);fx(()->sharp(views[0].root,"bureau-08c-caisse-cloturee.png"));
            var count=json.readTree(closings.poll());assertEquals(7000,count.path("attendu").asInt());assertEquals(6500,count.path("compte").asInt());assertEquals("Monnaie rendue en trop",count.path("motif").asText());assertEquals(1,closings.size());
            fx(()->views[0].navigation("navProfile").fire());await(()->ready(views[0].root,"administrationRefresh"));
            fx(()->((javafx.scene.control.ToggleButton)new java.util.ArrayList<>(views[0].root.lookupAll(".section-tab")).get(0)).fire());await(()->ready(views[0].root,"administrationRefresh")&&views[0].root.lookup("#changeEmail")!=null);
            Platform.runLater(()->button(views[0].root,"changeEmail").fire());await(()->openDialog()!=null);
            fx(()->{var pane=openDialog();var email=(javafx.scene.control.TextField)pane.lookup("#emailAddress");assertEquals("anne@example.test",email.getText(),"L’adresse à confirmer est déjà écrite");
                email.setText("anne.martin");button(pane,"emailNext").fire();assertTrue(pane.lookup("#emailProblem").isVisible());sharp(pane,"bureau-22e-erreur.png");assertNotNull(openDialog());email.setText("anne.martin@gmail.com");assertFalse(pane.lookup("#emailProblem").isVisible());sharp(pane,"bureau-22c-adresse.png");button(pane,"emailNext").fire();});
            await(()->openDialog().lookup("#emailCode").getParent().isVisible());
            fx(()->{var pane=openDialog();sharp(pane,"bureau-22d-code.png");((javafx.scene.control.TextField)pane.lookup("#emailCode")).setText("482 913");button(pane,"emailNext").fire();});
            await(()->openDialog()==null);await(()->ready(views[0].root,"administrationRefresh"));
            fx(()->views[0].navigation("navReceipt").fire());await(()->ready(views[0].root,"administrationRefresh"));fx(()->sharp(views[0].root,"bureau-20-recu.png"));
            for(var page:new String[][]{{"navCollections","11-quetes"},{"navLiturgy","13-equipes-liturgiques"},{"navPastoral","14-vie-pastorale"}}){
                fx(()->views[0].navigation(page[0]).fire());await(()->ready(views[0].root,"administrationRefresh")&&!views[0].root.lookupAll(".row-button").isEmpty());
                fx(()->{sharp(views[0].root,"bureau-"+page[1]+".png");var first=(javafx.scene.control.Button)views[0].root.lookupAll("#parishAdministration .row-button").iterator().next();first.fire();assertTrue(button(views[0].root,"pastoralQueue").isVisible());sharp(views[0].root,"bureau-"+page[1]+"-fiche.png");button(views[0].root,"pastoralBack").fire();assertFalse(button(views[0].root,"pastoralQueue").isVisible()&&button(views[0].root,"pastoralQueue").getParent().isVisible());});
            }
        }finally{fx(()->{if(controllers[0]!=null)controllers[0].close();if(stage[0]!=null)stage[0].close();});server.stop(0);}
    }
}
