package edu.arizona.gdas;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.event.TransactionalEventListener;
@Component
public class NotificationDelivery {
 private final JdbcTemplate db; private final InvitationMailer mail;
 public NotificationDelivery(JdbcTemplate db,InvitationMailer mail){this.db=db;this.mail=mail;}
 @TransactionalEventListener
 @Transactional(propagation=Propagation.REQUIRES_NEW)
 public void deliver(NotificationService.Queued event){
  var row=db.queryForMap("SELECT * FROM notification_outbox WHERE id=? FOR UPDATE",event.id());
  if(!"PENDING".equals(row.get("status")))return;
  var result=mail.send(row.get("recipient").toString(),row.get("subject").toString(),row.get("body").toString());
  db.update("UPDATE notification_outbox SET status=?,error_code=?,attempts=attempts+1,completed_at=CURRENT_TIMESTAMP WHERE id=?",result.status(),result.errorCode(),event.id());
 }
 @TransactionalEventListener
 @Transactional(propagation=Propagation.REQUIRES_NEW)
 public void deliverSponsorCommunication(ScholarshipCommunicationService.Queued event){
  var row=db.queryForMap("SELECT * FROM scholarship_sponsor_communications WHERE id=? FOR UPDATE",event.id());
  if(!"PENDING".equals(row.get("status")))return;
  var result=mail.send(row.get("recipient_email").toString(),row.get("subject").toString(),row.get("body").toString());
  db.update("UPDATE scholarship_sponsor_communications SET status=?,error_code=?,attempts=attempts+1,completed_at=CURRENT_TIMESTAMP WHERE id=?",result.status(),result.errorCode(),event.id());
 }
}
