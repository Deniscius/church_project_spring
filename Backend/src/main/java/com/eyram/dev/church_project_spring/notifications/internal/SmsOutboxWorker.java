package com.eyram.dev.church_project_spring.notifications.internal;

import com.eyram.dev.church_project_spring.notifications.SmsProperties;
import com.eyram.dev.church_project_spring.shared.DatabaseRest;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.ConnectException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/** Envoi des SMS par D7 Networks (https://d7networks.com/docs/sms/send-sms/). */
@Slf4j
@Component
@RequiredArgsConstructor
public class SmsOutboxWorker {
  /** Clé refusée, crédit épuisé ou trop de demandes : rien n'est parti, on pourra réessayer. */
  private static final Set<Integer> NOT_SENT = Set.of(401, 402, 403, 429);

  private final SmsOutbox outbox;
  private final SmsProperties properties;
  private final DatabaseRest rest;

  @Scheduled(fixedDelayString = "${app.sms.delay-ms:10000}", scheduler = "mailOutboxScheduler")
  public void deliver() {
    if (!properties.ready() || !rest.awake()) return;
    for (var sms : outbox.claim()) {
      try {
        var message = outbox.decode(sms);
        post(message.to(), message.body());
        outbox.finish(sms, true, null);
        rest.touch();
      } catch (Exception failure) {
        String reason =
            failure instanceof RestClientResponseException e
                ? "HTTP " + e.getStatusCode().value()
                : failure.getClass().getSimpleName();
        boolean again = notSent(failure) && sms.attempts() < SmsOutbox.MAX_ATTEMPTS;
        if (again) outbox.retry(sms, reason);
        else outbox.finish(sms, false, reason);
        // Ni numéro, ni texte, ni clé dans les journaux.
        log.warn("SMS non envoyé: id={}, essai={}, cause={}, nouvel essai={}", sms.id(), sms.attempts(), reason, again);
      }
    }
  }

  private static boolean notSent(Exception failure) {
    if (failure instanceof RestClientResponseException e) return NOT_SENT.contains(e.getStatusCode().value());
    for (Throwable t = failure; t != null; t = t.getCause())
      if (t instanceof ConnectException || t instanceof HttpConnectTimeoutException) return true;
    return false;
  }

  private void post(String to, String text) {
    var http =
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(3))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
    var factory = new JdkClientHttpRequestFactory(http);
    factory.setReadTimeout(Duration.ofSeconds(10));
    var answer =
        RestClient.builder()
            .baseUrl(properties.getApiBaseUrl())
            .requestFactory(factory)
            .build()
            .post()
            .uri("/messages/v1/send")
            .header("Authorization", "Bearer " + properties.getApiToken())
            .contentType(MediaType.APPLICATION_JSON)
            .accept(MediaType.APPLICATION_JSON)
            .body(
                Map.of(
                    "messages",
                    List.of(
                        Map.of(
                            "channel", "sms",
                            "recipients", List.of(to),
                            "content", text,
                            "msg_type", "text",
                            "data_coding", "text")),
                    "message_globals", Map.of("originator", properties.getSender())))
            .retrieve()
            .toBodilessEntity();
    if (!answer.getStatusCode().is2xxSuccessful()) throw new IllegalStateException("Réponse inattendue");
  }

  @Scheduled(cron = "40 0 * * * *", scheduler = "mailOutboxScheduler")
  public void maintain() {
    outbox.maintain();
  }
}
