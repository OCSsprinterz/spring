package com.open.spring.mvc.groups;

import java.util.Map;

/**
 * How a group-chat notification email leaves the server. The real implementation uses
 * the existing SMTP email system in {@link com.open.spring.mvc.person.Email.Email}; tests
 * replace it with a fake to check what would be sent.
 */
public interface GroupChatEmailTransport {

    /**
     * Sends one email and returns true when it was handed off successfully.
     *
     * @param to recipient address
     * @param subject subject line
     * @param plainText plain-text body
     * @param htmlBody HTML body with the reply instructions and stop-emails button
     * @param replyTo per-member reply address carrying the subscription token
     * @param headers extra headers such as List-Unsubscribe
     */
    boolean send(String to, String subject, String plainText, String htmlBody,
                 String replyTo, Map<String, String> headers);
}
