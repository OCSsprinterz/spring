package com.open.spring.mvc.groups;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.open.spring.mvc.person.Email.Email;

/**
 * Sends group-chat notification emails through the existing SMTP email system.
 * Delivery failures are logged and reported as false; they must never break sending
 * the chat message itself.
 */
@Component
public class SmtpGroupChatEmailTransport implements GroupChatEmailTransport {

    private static final Logger logger = LoggerFactory.getLogger(SmtpGroupChatEmailTransport.class);

    @Override
    public boolean send(String to, String subject, String plainText, String htmlBody,
                        String replyTo, Map<String, String> headers) {
        try {
            Email.sendHtmlEmailViaSmtp(to, subject, plainText, htmlBody, replyTo, headers);
            return true;
        } catch (RuntimeException e) {
            logger.warn("Could not send group-chat email to {}: {}", to, e.getMessage());
            return false;
        }
    }
}
