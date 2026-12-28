package com.missanye.desktop;

import com.missanye.desktop.controller.WorkbenchController;
import com.missanye.desktop.view.WorkbenchView;
import com.missanye.desktop.service.ApplicationLock;
import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import java.nio.file.Path;

public final class DesktopApplication extends Application {
    private WorkbenchController controller;
    private ApplicationLock applicationLock;
    @Override public void start(Stage stage) {
        // Dates, calendriers et boutons en français, même si Windows est dans une autre langue : 01/12 est le 1er décembre.
        java.util.Locale.setDefault(java.util.Locale.FRANCE);
        try {
            Path directory = Path.of(System.getProperty("missanye.dataDir", Path.of(System.getProperty("user.home"), ".missanye-desktop").toString()));
            applicationLock=ApplicationLock.acquire(directory);
            var view = new WorkbenchView(); controller = new WorkbenchController(view, directory.resolve("workflow.sqlite"), getHostServices());
            stage.getIcons().add(new javafx.scene.image.Image(java.util.Objects.requireNonNull(getClass().getResourceAsStream("branding/icone.png"))));
            stage.setTitle("Missanye");stage.setScene(new Scene(view.root));com.missanye.desktop.view.WindowLayout.install(stage,view); stage.setOnCloseRequest(event->{event.consume();controller.requestClose(stage::hide);}); stage.show();
        } catch (Exception e) {
            if(applicationLock!=null)try{applicationLock.close();}catch(Exception ignored){}
            var alert=new Alert(Alert.AlertType.ERROR, e instanceof ApplicationLock.AlreadyRunningException?e.getMessage():"Contactez votre administrateur pour vérifier l’installation.");com.missanye.desktop.view.Ui.style(alert).setTitle("Missanye");alert.setHeaderText("Missanye ne peut pas s’ouvrir");alert.showAndWait();
            javafx.application.Platform.exit();
        }
    }
    @Override public void stop() { if (controller != null) controller.close(); if(applicationLock!=null)try{applicationLock.close();}catch(Exception ignored){} }
    public static void main(String[] args) { launch(args); }
}
