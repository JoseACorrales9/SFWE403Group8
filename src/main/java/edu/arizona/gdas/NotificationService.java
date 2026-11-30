package edu.arizona.gdas;

import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import static edu.arizona.gdas.AdmissionsService.bad;

/** Durable outbox: mail is sent only after the business transaction commits. */
@Service
public class NotificationService {
 public record Queued(long id) {}
 private final JdbcTemplate db;
 private final ApplicationEventPublisher events;
 public NotificationService(JdbcTemplate db,ApplicationEventPublisher events){this.db=db;this.events=events;}
 public long queue(long applicationId,long actorId,String recipient,String kind,String subject,String body){
  if(!EmailAddressValidator.isValid(recipient))throw bad("The recipient must have a valid email address.");
  var key=new GeneratedKeyHolder();
  db.update(c->{var s=c.prepareStatement("INSERT INTO notification_outbox(application_id,requested_by,recipient,kind,subject,body) VALUES(?,?,?,?,?,?)",new String[]{"id"});s.setLong(1,applicationId);s.setLong(2,actorId);s.setString(3,recipient);s.setString(4,kind);s.setString(5,subject);s.setString(6,body);return s;},key);
  long id=Objects.requireNonNull(key.getKey()).longValue();events.publishEvent(new Queued(id));return id;
 }
 @Transactional public void retry(long applicationId,long notificationId){
  var rows=db.queryForList("SELECT status FROM notification_outbox WHERE id=? AND application_id=? FOR UPDATE",notificationId,applicationId);
  if(rows.isEmpty())throw bad("Notification does not exist.");
  if("SMTP_ACCEPTED".equals(rows.get(0).get("status")))throw bad("The mail server already accepted this notification.");
  db.update("UPDATE notification_outbox SET status='PENDING' WHERE id=?",notificationId);events.publishEvent(new Queued(notificationId));
 }
 public void applicant(long id,Map<String,Object> actor,String kind,String subject,String body){
  String recipient=db.queryForObject("SELECT u.email FROM accounts u JOIN applications a ON a.account_id=u.id WHERE a.id=?",String.class,id);
  queue(id,((Number)actor.get("id")).longValue(),recipient,kind,subject,body);
 }
}
