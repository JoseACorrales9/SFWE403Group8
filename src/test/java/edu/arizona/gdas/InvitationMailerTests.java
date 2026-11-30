package edu.arizona.gdas;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class InvitationMailerTests {
    @SuppressWarnings("unchecked")
    @Test void smtpAdapterSendsCompleteMessageAndReportsAcceptance() {
        ObjectProvider<JavaMailSender> provider=mock(ObjectProvider.class);
        JavaMailSender sender=mock(JavaMailSender.class);when(provider.getIfAvailable()).thenReturn(sender);
        var mailer=new InvitationMailer("smtp","admissions@example.test",provider);
        var result=mailer.send("ref@example.test","Recommendation request","Submission link, deadline, login and authorization code.");
        assertEquals("SMTP_ACCEPTED",result.status());
        var message=org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);verify(sender).send(message.capture());
        assertEquals("admissions@example.test",message.getValue().getFrom());
        assertArrayEquals(new String[]{"ref@example.test"},message.getValue().getTo());
        assertEquals("Submission link, deadline, login and authorization code.",message.getValue().getText());
    }
    @SuppressWarnings("unchecked")
    @Test void previewDoesNotSendAndFailuresDoNotExposeTransportErrors() {
        ObjectProvider<JavaMailSender> provider=mock(ObjectProvider.class);
        assertEquals("PREVIEW",new InvitationMailer("preview","from@example.test",provider).send("to@example.test","Subject","Secret code").status());
        verifyNoInteractions(provider);
        JavaMailSender sender=mock(JavaMailSender.class);when(provider.getIfAvailable()).thenReturn(sender);
        doThrow(new MailSendException("Contains private credentials")).when(sender).send(any(SimpleMailMessage.class));
        var result=new InvitationMailer("smtp","from@example.test",provider).send("to@example.test","Subject","Secret code");
        assertEquals("FAILED",result.status());assertEquals("SMTP_SEND_FAILED",result.errorCode());
        assertFalse(result.toString().contains("private credentials"));
    }
}

