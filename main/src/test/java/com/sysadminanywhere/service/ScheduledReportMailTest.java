package com.sysadminanywhere.service;

import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import static org.junit.jupiter.api.Assertions.*;

class ScheduledReportMailTest {
    private final Session session = Session.getInstance(new Properties());

    @Test
    void startTlsCannotSilentlyFallBackToPlaintext() throws Exception {
        var config = new Properties();
        try (var stream = getClass().getResourceAsStream("/application.properties")) {
            config.load(stream);
        }
        var env = new org.springframework.mock.env.MockEnvironment();
        env.getPropertySources().addLast(new org.springframework.core.env.PropertiesPropertySource("mail", config));
        String smtp = "spring.mail.properties.mail.smtp.";
        assertEquals("true", env.getProperty(smtp + "auth"));
        assertEquals("true", env.getProperty(smtp + "ssl.checkserveridentity"));
        for (String value : new String[] {"default", "false", "true"}) {
            if (!value.equals("default")) env.setProperty("MAIL_SMTP_STARTTLS", value);
            String expected = value.equals("false") ? "false" : "true";
            assertEquals(expected, env.getProperty(smtp + "starttls.enable"));
            assertEquals(expected, env.getProperty(smtp + "starttls.required"));
        }
    }

    @Test
    void senderRecipientsAndAttachmentSurviveMimeRoundTrip(@TempDir Path temp) throws Exception {
        var file = Files.writeString(temp.resolve("users.csv"), "name\nAlex\n");
        var message = new MimeMessage(session);
        ScheduledReportService.prepareEmail(message, "sender@example.invalid",
                "one@example.invalid, two@example.invalid", file);

        var wire = new ByteArrayOutputStream();
        message.writeTo(wire);
        var received = new MimeMessage(session, new ByteArrayInputStream(wire.toByteArray()));
        assertEquals("sender@example.invalid", received.getFrom()[0].toString());
        assertEquals(2, received.getAllRecipients().length);
        var attachment = ((MimeMultipart) received.getContent()).getBodyPart(1);
        assertEquals("users.csv", attachment.getFileName());
        assertEquals("base64", attachment.getHeader("Content-Transfer-Encoding")[0]);
        try (var content = attachment.getInputStream()) {
            assertArrayEquals(Files.readAllBytes(file), content.readAllBytes());
        }
    }

    @Test
    void requiresAnAddressForSenderAndRecipient() {
        var file = Path.of("report.csv");
        assertThrows(MessagingException.class, () -> ScheduledReportService.prepareEmail(
                new MimeMessage(session), "username", "one@example.invalid", file));
        assertThrows(MessagingException.class, () -> ScheduledReportService.prepareEmail(
                new MimeMessage(session), "sender@example.invalid", " , ", file));
    }
}
