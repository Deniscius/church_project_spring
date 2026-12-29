package com.missanye.desktop.controller;

import com.missanye.desktop.service.UpdateService;
import com.missanye.desktop.view.WorkbenchView;
import java.nio.file.Path;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javafx.application.HostServices;
import javafx.concurrent.Task;
import javafx.scene.control.*;

/** Cherche, télécharge et propose une nouvelle version, sans gêner le travail en cours. */
final class DesktopUpdates implements AutoCloseable{
    /** Ce que la mise à jour demande à la fenêtre principale. */
    interface App{
        boolean busy();
        void protectForm(Runnable next);
        /** Garde le travail, exécute l’action, puis ferme l’application. */
        void closeThen(Action action);
    }
    @FunctionalInterface interface Action{void run()throws Exception;}

    final Label message=new Label("");
    final Hyperlink download=new Hyperlink("Installer la mise à jour");
    private final WorkbenchView v;
    private final Path file;
    private final HostServices host;
    private final App app;
    private final ExecutorService worker=Executors.newSingleThreadExecutor(r->{var t=new Thread(r,"desktop-updates");t.setDaemon(true);return t;});
    private boolean checking,closed;
    private long nextCheckAt;
    private String offeredVersion;
    private Path pendingInstaller;
    private UpdateService.Release latest;

    DesktopUpdates(WorkbenchView view,Path file,HostServices host,App app){this.v=view;this.file=file;this.host=host;this.app=app;}
    boolean available(){return latest!=null;}
    void check(boolean explicit){
        if((!explicit&&Boolean.getBoolean("missanye.disableAutomaticUpdateChecks"))||closed||checking||(!explicit&&System.currentTimeMillis()<nextCheckAt))return;
        checking=true;nextCheckAt=System.currentTimeMillis()+3600000;if(explicit)message.setText("Recherche en cours…");
        var task=new Task<Optional<UpdateService.Release>>(){protected Optional<UpdateService.Release> call()throws Exception{return new UpdateService().check();}};
        task.setOnSucceeded(e->{if(closed)return;checking=false;latest=task.getValue().orElse(null);message.setText(latest==null?"Vous avez la dernière version.":"La version "+latest.version()+" est disponible.");download.setVisible(latest!=null);download.setManaged(latest!=null);v.setUpdateAvailable(latest!=null);offer();});
        task.setOnFailed(e->{checking=false;nextCheckAt=System.currentTimeMillis()+300000;if(!closed&&explicit)message.setText("Impossible de vérifier les versions pour le moment. Vous pouvez continuer à travailler.");});worker.submit(task);
    }
    void offer(){
        if(closed||app.busy()||checking||latest==null||latest.version().equals(offeredVersion)||v.hasOpenDialog()||v.root.getScene()==null||v.root.getScene().getWindow()==null||!v.root.getScene().getWindow().isShowing())return;
        var release=latest;offeredVersion=release.version();
        var install=new ButtonType("Installer maintenant",ButtonBar.ButtonData.OK_DONE);
        var later=new ButtonType("Plus tard",ButtonBar.ButtonData.CANCEL_CLOSE);
        var notice=v.decorate(new Alert(Alert.AlertType.INFORMATION,
            "Une nouvelle version est prête. Votre travail est gardé. Windows demandera l’accord d’un administrateur.",install,later));
        notice.setTitle("Mise à jour disponible");notice.setHeaderText("Installer Missanye "+release.version()+" ?");notice.getDialogPane().setId("automaticUpdateDialog");((Button)notice.getDialogPane().lookupButton(install)).setMinWidth(170);
        if(notice.showAndWait().orElse(later)==install)upgrade();
    }
    void upgrade(){
        if(latest==null||checking||closed||app.busy())return;
        if(!System.getProperty("os.name","").startsWith("Windows")){if(host!=null)host.showDocument(latest.page().toString());return;}
        app.protectForm(()->{
            var release=latest;checking=true;download.setDisable(true);message.setText("Téléchargement et vérification de la version "+release.version()+"… Vous pouvez continuer à travailler.");v.status.setText(message.getText());
            var task=new Task<Path>(){protected Path call()throws Exception{return new UpdateService().prepare(release,file.toAbsolutePath().getParent().resolve("updates"));}};
            task.setOnSucceeded(event->{checking=false;download.setDisable(false);if(closed)return;
                message.setText("Mise à jour vérifiée. Fermez cette fenêtre pour l’installer.");v.status.setText(message.getText());
                // Recheck pending work: the user may have edited while the download was running.
                pendingInstaller=task.getValue();installDownloaded();
            });
            task.setOnFailed(event->{checking=false;download.setDisable(false);if(!closed){message.setText("La mise à jour n’a pas pu être téléchargée ou vérifiée. Réessayez depuis Réglages, « Cet ordinateur ». Vous pouvez continuer à travailler.");v.decorate(new Alert(Alert.AlertType.ERROR,message.getText(),ButtonType.OK)).showAndWait();}});worker.submit(task);
        });
    }
    void installDownloaded(){
        if(pendingInstaller==null||closed||app.busy()||v.hasOpenDialog())return;
        var installer=pendingInstaller;pendingInstaller=null;
        app.closeThen(()->UpdateService.install(installer));
    }
    @Override public void close(){closed=true;worker.shutdownNow();}
}
