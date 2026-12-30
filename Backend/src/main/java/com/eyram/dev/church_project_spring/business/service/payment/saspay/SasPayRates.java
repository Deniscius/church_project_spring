package com.eyram.dev.church_project_spring.business.service.payment.saspay;

import com.eyram.dev.church_project_spring.business.config.SasPayProperties;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import tools.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.util.Map;
import java.util.OptionalInt;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Frais SasPay à annoncer au fidèle, d'après les tarifs réels du compte marchand.
 * Affichage seulement : le montant envoyé à SasPay ne les contient pas (ADD_ON).
 * Tarif absent ou illisible : aucun chiffre, plutôt qu'une estimation fausse.
 */
@lombok.extern.slf4j.Slf4j
@Component
@RequiredArgsConstructor
public class SasPayRates {
  /** Codes officiels des réseaux du Togo. La carte est débitée en dollars : total inconnu d'avance. */
  private static final Map<ModePaiement, String> NETWORKS =
      Map.of(ModePaiement.TMONEY, "togocel", ModePaiement.FLOOZ, "moov_tg");

  private static final Duration FRESH = Duration.ofMinutes(10), RETRY = Duration.ofMinutes(1);

  private record Snapshot(String account, JsonNode rates, long expiresAt) {}

  private final SasPayClient client;
  private final SasPayProperties properties;
  private volatile Snapshot snapshot;

  /** Frais en F CFA, arrondis au franc supérieur pour ne jamais annoncer moins que le débit. */
  public OptionalInt fee(ModePaiement mode, int amount) {
    String network = NETWORKS.get(mode);
    if (network == null || amount <= 0) return OptionalInt.empty();
    JsonNode rates = rates();
    if (rates == null) return OptionalInt.empty();
    var requested = BigDecimal.valueOf(amount);
    try {
      for (JsonNode rate : rates) {
        if (!network.equals(rate.path("network_code").asString(""))
            || !properties.getCountry().equalsIgnoreCase(rate.path("country_code").asString(""))
            || !rate.path("payin").path("available").asBoolean()) continue;
        for (JsonNode tier : rate.path("payin").path("tiers")) {
          BigDecimal min = number(tier, "min_amount"), max = number(tier, "max_amount");
          if (!"XOF".equals(tier.path("currency").asString(""))
              || min != null && requested.compareTo(min) < 0
              || max != null && requested.compareTo(max) > 0) continue;
          BigDecimal percent = number(tier, "percent"), fixed = number(tier, "fixed");
          if (percent == null && fixed == null) return OptionalInt.empty();
          BigDecimal fee =
              requested
                  .multiply(percent == null ? BigDecimal.ZERO : percent)
                  .movePointLeft(2)
                  .add(fixed == null ? BigDecimal.ZERO : fixed);
          BigDecimal floor = number(tier, "floor_amount"), cap = number(tier, "cap_amount");
          if (floor != null) fee = fee.max(floor);
          if (cap != null) fee = fee.min(cap);
          return fee.signum() < 0
              ? OptionalInt.empty()
              : OptionalInt.of(fee.setScale(0, RoundingMode.CEILING).intValueExact());
        }
      }
    } catch (ArithmeticException | NumberFormatException unreadable) {
      log.warn("Tarif SasPay illisible pour le réseau {}", network);
    }
    return OptionalInt.empty();
  }

  private static BigDecimal number(JsonNode tier, String field) {
    JsonNode value = tier.path(field);
    return value.isMissingNode() || value.isNull() || value.asString("").isBlank()
        ? null
        : new BigDecimal(value.asString(""));
  }

  private JsonNode rates() {
    String account = properties.getApiBaseUrl() + " " + properties.getApiKey();
    if (!client.configured()) return null;
    Snapshot current = snapshot;
    if (usable(current, account)) return current.rates();
    synchronized (this) {
      if (usable(snapshot, account)) return snapshot.rates();
      JsonNode rates = null;
      try {
        JsonNode received = client.ratesForDisplay();
        if (received.isArray()) rates = received;
      } catch (SasPayClient.Unavailable unavailable) {
        log.warn("Tarifs SasPay indisponibles : le total sera affiché par SasPay");
      }
      Duration life = rates == null ? RETRY : FRESH;
      snapshot = new Snapshot(account, rates, System.currentTimeMillis() + life.toMillis());
      return rates;
    }
  }

  private static boolean usable(Snapshot value, String account) {
    return value != null
        && value.account().equals(account)
        && System.currentTimeMillis() < value.expiresAt();
  }
}
