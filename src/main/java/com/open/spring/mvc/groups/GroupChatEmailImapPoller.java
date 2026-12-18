package com.open.spring.mvc.groups;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.open.spring.mvc.person.Email.Email;

import jakarta.mail.Address;
import jakarta.mail.Flags;
import jakarta.mail.Folder;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.Store;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.search.FlagTerm;
import lombok.RequiredArgsConstructor;

/**
 * Polls the reply mailbox over IMAP and hands each message that carries one of our
 * {@code +g-<token>} reply addresses to {@link GroupChatEmailReplyService}.
 *
 * It uses the same mailbox credentials as the existing SMTP email system. Messages
 * without one of our reply tokens are left unseen so the poller never interferes with
 * other mail in the inbox.
 */
@Component
@RequiredArgsConstructor
public class GroupChatEmailImapPoller {

    private static final Logger logger = LoggerFactory.getLogger(GroupChatEmailImapPoller.class);

    private static final int MAX_MATCHING_MESSAGES_PER_POLL = 50;
    private static final String[] RECIPIENT_HEADERS = {
            "Delivered-To", "X-Delivered-To", "X-Original-To", "Envelope-To",
            "X-Envelope-To", "Apparently-To"
    };

    private final GroupChatEmailProperties properties;
    private final GroupChatEmailReplyService replyService;

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Scheduled(
            fixedDelayString = "${group-chat.email.imap-poll-ms:60000}",
            initialDelayString = "${group-chat.email.imap-initial-delay-ms:60000}")
    public void poll() {
        if (!properties.isEnabled() || !properties.isImapEnabled()) {
            return;
        }
        if (!running.compareAndSet(false, true)) {
            return;
        }
        try {
            pollInbox();
        } catch (Exception e) {
            logger.warn("Group-chat email reply poll failed: {}", e.getMessage());
        } finally {
            running.set(false);
        }
    }

    void pollInbox() throws MessagingException {
        String username = Email.configuredEmailUsername();
        String password = Email.configuredEmailPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            logger.debug("Group-chat email reply polling skipped: email credentials are not configured");
            return;
        }
        String host = resolveImapHost();

        Properties imapProperties = new Properties();
        imapProperties.put("mail.store.protocol", "imaps");
        imapProperties.put("mail.imaps.host", host);
        imapProperties.put("mail.imaps.port", String.valueOf(properties.getImapPort()));
        imapProperties.put("mail.imaps.ssl.enable", "true");
        imapProperties.put("mail.imaps.connectiontimeout", "10000");
        imapProperties.put("mail.imaps.timeout", "10000");
        imapProperties.put("mail.imaps.writetimeout", "10000");

        Session session = Session.getInstance(imapProperties);
        Store store = null;
        Folder inbox = null;
        try {
            store = session.getStore("imaps");
            store.connect(host, properties.getImapPort(), username, password);
            inbox = store.getFolder("INBOX");
            inbox.open(Folder.READ_WRITE);

            Message[] unseen = inbox.search(new FlagTerm(new Flags(Flags.Flag.SEEN), false));
            int matched = 0;
            for (Message message : unseen) {
                if (matched >= MAX_MATCHING_MESSAGES_PER_POLL) {
                    break;
                }
                try {
                    GroupChatEmailReplyService.ReplyResult result = handleMessage(message);
                    if (result.status() != GroupChatEmailReplyService.ReplyStatus.NO_TOKEN) {
                        // Our address was used: processed or rejected, don't keep rereading it.
                        message.setFlag(Flags.Flag.SEEN, true);
                        matched++;
                        logger.info("Group-chat email reply {} for group {}",
                                result.status(), result.groupId());
                    }
                } catch (Exception e) {
                    logger.warn("Could not process a group-chat email reply: {}", e.getMessage());
                }
            }
        } finally {
            closeQuietly(inbox);
            closeQuietly(store);
        }
    }

    private String resolveImapHost() {
        if (properties.getImapHost() != null && !properties.getImapHost().isBlank()) {
            return properties.getImapHost().trim();
        }
        String smtpHost = Email.configuredSmtpHost();
        if (smtpHost == null || smtpHost.isBlank()) {
            return "imap.gmail.com";
        }
        String trimmed = smtpHost.trim();
        if (trimmed.startsWith("smtp.")) {
            return "imap." + trimmed.substring("smtp.".length());
        }
        if (trimmed.startsWith("imap.")) {
            return trimmed;
        }
        return "imap.gmail.com";
    }

    private GroupChatEmailReplyService.ReplyResult handleMessage(Message message) throws Exception {
        String from = firstAddress(message.getFrom());

        List<String> recipients = new ArrayList<>();
        addRecipients(recipients, message.getRecipients(Message.RecipientType.TO));
        addRecipients(recipients, message.getRecipients(Message.RecipientType.CC));
        addRecipients(recipients, message.getRecipients(Message.RecipientType.BCC));
        for (String header : RECIPIENT_HEADERS) {
            String[] values = message.getHeader(header);
            if (values != null) {
                for (String value : values) {
                    if (value != null && !value.isBlank()) {
                        recipients.add(value);
                    }
                }
            }
        }

        String subject = message.getSubject();
        String body = extractBody(message);
        return replyService.processInboundEmail(from, recipients, subject, body);
    }

    private static String firstAddress(Address[] addresses) {
        if (addresses == null) {
            return null;
        }
        for (Address address : addresses) {
            if (address instanceof InternetAddress internetAddress) {
                return internetAddress.getAddress();
            }
            if (address != null) {
                return address.toString();
            }
        }
        return null;
    }

    private static void addRecipients(List<String> recipients, Address[] addresses) {
        if (addresses == null) {
            return;
        }
        for (Address address : addresses) {
            if (address instanceof InternetAddress internetAddress && internetAddress.getAddress() != null) {
                recipients.add(internetAddress.getAddress());
            } else if (address != null) {
                recipients.add(address.toString());
            }
        }
    }

    private static String extractBody(Part part) throws Exception {
        String plain = findPlainText(part);
        if (plain != null && !plain.isBlank()) {
            return plain;
        }
        String html = findHtml(part);
        if (html != null) {
            return stripHtml(html);
        }
        return "";
    }

    private static String findPlainText(Part part) throws Exception {
        if (part == null || isAttachment(part)) {
            return null;
        }
        if (part.isMimeType("text/plain")) {
            Object content = part.getContent();
            return content instanceof String text ? text : null;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                String plain = findPlainText(multipart.getBodyPart(i));
                if (plain != null) {
                    return plain;
                }
            }
        }
        return null;
    }

    private static String findHtml(Part part) throws Exception {
        if (part == null || isAttachment(part)) {
            return null;
        }
        if (part.isMimeType("text/html")) {
            Object content = part.getContent();
            return content instanceof String text ? text : null;
        }
        if (part.isMimeType("multipart/*")) {
            Multipart multipart = (Multipart) part.getContent();
            for (int i = 0; i < multipart.getCount(); i++) {
                String html = findHtml(multipart.getBodyPart(i));
                if (html != null) {
                    return html;
                }
            }
        }
        return null;
    }

    private static boolean isAttachment(Part part) throws MessagingException {
        return Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition()) || part.getFileName() != null;
    }

    static String stripHtml(String html) {
        if (html == null) {
            return "";
        }
        return html
                .replaceAll("(?is)<(script|style)[^>]*>.*?</\\1>", " ")
                .replaceAll("(?i)<br\\s*/?>", "\n")
                .replaceAll("(?i)</p\\s*>", "\n")
                .replaceAll("(?i)</div\\s*>", "\n")
                .replaceAll("(?s)<[^>]+>", " ")
                .replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .trim();
    }

    private static void closeQuietly(Folder folder) {
        if (folder != null && folder.isOpen()) {
            try {
                folder.close(false);
            } catch (MessagingException e) {
                logger.debug("Could not close group-chat email folder: {}", e.getMessage());
            }
        }
    }

    private static void closeQuietly(Store store) {
        if (store != null && store.isConnected()) {
            try {
                store.close();
            } catch (MessagingException e) {
                logger.debug("Could not close group-chat email store: {}", e.getMessage());
            }
        }
    }
}
