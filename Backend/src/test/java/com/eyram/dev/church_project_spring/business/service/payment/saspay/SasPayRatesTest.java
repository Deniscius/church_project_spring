package com.eyram.dev.church_project_spring.business.service.payment.saspay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.eyram.dev.church_project_spring.business.config.SasPayProperties;
import com.eyram.dev.church_project_spring.business.enums.ModePaiement;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SasPayRatesTest {
  private final SasPayClient client = mock(SasPayClient.class);
  private final SasPayProperties properties = new SasPayProperties();
  private final SasPayRates rates = new SasPayRates(client, properties);

  @BeforeEach
  void configured() {
    when(client.configured()).thenReturn(true);
  }

  private void tiers(String network, String tiers) throws Exception {
    when(client.ratesForDisplay())
        .thenReturn(
            new ObjectMapper()
                .readTree(
                    "[{\"country_code\":\"TG\",\"network_code\":\""
                        + network
                        + "\",\"payin\":{\"available\":true,\"tiers\":["
                        + tiers
                        + "]}}]"));
  }

  private static String tier(String min, String max, String percent, String fixed, String floor, String cap) {
    return "{\"currency\":\"XOF\",\"min_amount\":\"" + min + "\",\"max_amount\":" + max
        + ",\"percent\":\"" + percent + "\",\"fixed\":\"" + fixed + "\",\"floor_amount\":" + floor
        + ",\"cap_amount\":" + cap + "}";
  }

  @Test
  void roundsUpToTheFrancAndReadsTheAccountOnlyOnce() throws Exception {
    tiers("togocel", tier("0.00", "\"500000.00\"", "2.500", "0.00", "null", "null"));
    assertThat(rates.fee(ModePaiement.TMONEY, 5250)).hasValue(132);
    assertThat(rates.fee(ModePaiement.TMONEY, 2000)).hasValue(50);
    verify(client, times(1)).ratesForDisplay();
  }

  @Test
  void appliesTheMatchingTierWithItsFixedPartFloorAndCap() throws Exception {
    tiers(
        "moov_tg",
        tier("0.00", "\"9999.99\"", "1", "10.00", "\"75.00\"", "null")
            + ","
            + tier("10000.00", "null", "3", "0", "null", "\"1000.00\""));
    assertThat(rates.fee(ModePaiement.FLOOZ, 2000)).hasValue(75);
    assertThat(rates.fee(ModePaiement.FLOOZ, 9000)).hasValue(100);
    assertThat(rates.fee(ModePaiement.FLOOZ, 20000)).hasValue(600);
    assertThat(rates.fee(ModePaiement.FLOOZ, 90000)).hasValue(1000);
  }

  @Test
  void announcesNothingWhenTheRateIsUnknown() throws Exception {
    tiers("togocel", tier("0.00", "\"5000.00\"", "2", "0", "null", "null"));
    assertThat(rates.fee(ModePaiement.FLOOZ, 2000)).isEmpty();
    assertThat(rates.fee(ModePaiement.CARTE, 2000)).isEmpty();
    assertThat(rates.fee(ModePaiement.TMONEY, 5001)).isEmpty();
  }

  @Test
  void anOutageIsNotRepeatedOnEveryVisit() {
    when(client.ratesForDisplay()).thenThrow(new SasPayClient.Unavailable("panne", false));
    assertThat(rates.fee(ModePaiement.TMONEY, 2000)).isEmpty();
    assertThat(rates.fee(ModePaiement.TMONEY, 2000)).isEmpty();
    verify(client, times(1)).ratesForDisplay();
  }
}
