package com.eyram.dev.church_project_spring.notifications;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Réglages des SMS. Désactivés par défaut : aucun crédit n'est dépensé sans décision. */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.sms")
public class SmsProperties {
    private boolean enabled;
    private String apiToken = "";
    private String apiBaseUrl = "https://api.d7networks.com";
    /** Nom affiché sur le téléphone : 11 caractères au plus. */
    private String sender = "Missanye";
    /** Au-delà, plus aucun SMS ne part ce jour-là. */
    private int dailyLimit = 100;
    /** Prix estimé d'un SMS, en F CFA, pour l'écran des gains. */
    private int unitCostXof = 25;

    public boolean ready() {
        return enabled && !apiToken.isBlank();
    }
}
