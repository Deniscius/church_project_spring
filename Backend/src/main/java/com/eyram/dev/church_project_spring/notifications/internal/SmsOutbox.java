package com.eyram.dev.church_project_spring.notifications.internal;

import com.eyram.dev.church_project_spring.notifications.SmsProperties;
import java.time.LocalDateTime;
import java.util.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** File des SMS. Dans le doute sur un envoi, on ne recommence pas : chaque SMS est payé. */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsOutbox {
  record Claimed(UUID id, byte[] payload, int attempts) {}

  static final int MAX_ATTEMPTS = 5;

  private final JdbcTemplate jdbc;
  private final MailOutbox vault;
  private final SmsProperties properties;

  @Transactional
  public void enqueue(String reference, String to, String text) {
    if (count("created_at>=CURRENT_DATE AND state<>'DEAD'") >= properties.getDailyLimit()) {
      log.warn("Limite quotidienne de SMS atteinte : {} par jour", properties.getDailyLimit());
      return;
    }
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO sms_message(id,reference,payload) VALUES (?,?,?) ON CONFLICT (reference) DO NOTHING",
        id, reference, vault.seal(id, new MailOutbox.Message(to, reference, text)));
  }

  public long sentBetween(LocalDateTime from, LocalDateTime until) {
    return count("state='SENT' AND finished_at>=? AND finished_at<?", from, until);
  }

  private long count(String where, Object... bounds) {
    return Objects.requireNonNull(
        jdbc.queryForObject("SELECT count(*) FROM sms_message WHERE " + where, Long.class, bounds));
  }

  @Transactional
  public List<Claimed> claim() {
    return jdbc.query(
        """
        UPDATE sms_message m SET state='SENDING',attempts=m.attempts+1,lease_until=CURRENT_TIMESTAMP+INTERVAL '10 minutes'
        FROM (SELECT id FROM sms_message WHERE state='PENDING' AND available_at<=CURRENT_TIMESTAMP
              ORDER BY available_at,id LIMIT 5 FOR UPDATE SKIP LOCKED) r
        WHERE m.id=r.id RETURNING m.id,m.payload,m.attempts
        """,
        (r, n) -> new Claimed(r.getObject(1, UUID.class), r.getBytes(2), r.getInt(3)));
  }

  MailOutbox.Message decode(Claimed sms) throws Exception {
    return vault.open(sms.id(), sms.payload());
  }

  void finish(Claimed sms, boolean sent, String error) {
    jdbc.update(
        "UPDATE sms_message SET state=?,payload=NULL,finished_at=CURRENT_TIMESTAMP,lease_until=NULL,last_error=?"
            + " WHERE id=? AND state='SENDING'",
        sent ? "SENT" : "DEAD", error, sms.id());
  }

  void retry(Claimed sms, String error) {
    jdbc.update(
        "UPDATE sms_message SET state='PENDING',available_at=CURRENT_TIMESTAMP+(? * INTERVAL '1 minute'),"
            + "lease_until=NULL,last_error=? WHERE id=? AND state='SENDING'",
        5L << (2 * (sms.attempts() - 1)), error, sms.id());
  }

  /** Un envoi interrompu est peut-être parti ; un SMS vieux d'un jour n'aide plus personne. */
  public void maintain() {
    jdbc.update(
        "UPDATE sms_message SET state='DEAD',payload=NULL,finished_at=CURRENT_TIMESTAMP,lease_until=NULL,"
            + "last_error='Expired' WHERE (state='SENDING' AND lease_until<CURRENT_TIMESTAMP)"
            + " OR (state='PENDING' AND created_at<CURRENT_TIMESTAMP-INTERVAL '24 hours')");
  }
}
