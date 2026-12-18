package com.open.spring.mvc.groups;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import com.open.spring.mvc.person.Email.Email;
import com.open.spring.mvc.person.Person;

import lombok.RequiredArgsConstructor;

/**
 * Emails each member of a group chat when a new message is sent there.
 *
 * Each member gets their own email: the Reply-To address carries that member's
 * subscription token (so a reply can be posted into the same group as them), and the
 * HTML body has a "Stop emails from this group chat" button with their unsubscribe token.
 * The sender and anyone who has stopped emails for the group are skipped.
 */
@Service
@RequiredArgsConstructor
public class GroupChatEmailNotifier {

    private static final Logger logger = LoggerFactory.getLogger(GroupChatEmailNotifier.class);

    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MAX_EMAIL_LOCAL_PART = 64;

    private final GroupChatEmailSubscriptionService subscriptions;
    private final GroupsJpaRepository groupsRepository;
    private final GroupChatEmailTransport transport;
    private final GroupChatEmailProperties properties;

    /**
     * Sends the notification emails for one newly saved group message. Runs separately
     * from the chat send because SMTP can be slow and must not hold up or fail the chat.
     */
    @Async
    public void notifyGroupMessage(Long groupId, String groupName, String authorName,
                                   String authorUid, String message, String image) {
        if (!properties.isEnabled() || groupId == null) {
            return;
        }
        try {
            notifyNow(groupId, groupName, authorName, authorUid, message, image);
        } catch (RuntimeException e) {
            // Email is a convenience; a failure here must never reach the chat caller or go unlogged.
            logger.warn("Could not send group-chat email notifications for group {}: {}",
                    groupId, e.getMessage(), e);
        }
    }

    /** The synchronous body of the notification, also called directly by unit tests. */
    public void notifyNow(Long groupId, String groupName, String authorName,
                          String authorUid, String message, String image) {
        if (!properties.isEnabled() || groupId == null) {
            return;
        }
        Groups group = groupsRepository.findById(groupId).orElse(null);
        if (group == null) {
            return;
        }
        String effectiveGroupName = groupName != null && !groupName.isBlank()
                ? groupName : group.getName();
        if (effectiveGroupName == null || effectiveGroupName.isBlank()) {
            effectiveGroupName = "Group chat";
        }

        String senderAddress = resolveSenderAddress();
        if (senderAddress == null) {
            logger.warn("No email sender configured; skipping group-chat emails for group {}", groupId);
            return;
        }
        String replyDomain = resolveReplyDomain(senderAddress);
        String localPart = senderAddress.substring(0, senderAddress.indexOf('@'));

        List<Person> members = groupsRepository.findMembersOf(groupId);
        if (members == null || members.isEmpty()) {
            return;
        }

        Map<Long, GroupChatEmailSubscription> active =
                subscriptions.activeSubscriptionsByPerson(group, members);
        if (active.isEmpty()) {
            return;
        }

        for (Person member : members) {
            if (!shouldEmail(member, authorUid)) {
                continue;
            }
            GroupChatEmailSubscription subscription = active.get(member.getId());
            if (subscription == null) {
                // The member clicked "Stop emails" for this group chat.
                continue;
            }
            String token = subscription.getToken();
            if (localPart.length() + 1 + token.length() > MAX_EMAIL_LOCAL_PART) {
                logger.warn("Email local part '{}' is too long for a reply address with token; "
                        + "skipping group-chat email for group {}", localPart, groupId);
                return;
            }

            String replyTo = localPart + "+" + token + "@" + replyDomain;
            String unsubscribeUrl = buildUnsubscribeUrl(token);
            GroupChatEmailTemplate.EmailContent content = GroupChatEmailTemplate.render(
                    effectiveGroupName, authorName, message, image, unsubscribeUrl);

            Map<String, String> headers = new LinkedHashMap<>();
            headers.put("List-Unsubscribe", "<" + unsubscribeUrl + ">");
            headers.put("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");

            boolean sent = transport.send(member.getEmail().trim(), content.subject(),
                    content.plainText(), content.htmlBody(), replyTo, headers);
            if (!sent) {
                logger.warn("Group-chat email to {} for group {} was not sent", member.getEmail(), groupId);
            }
        }
    }

    private static boolean shouldEmail(Person member, String authorUid) {
        if (member == null || member.getId() == null || Objects.equals(authorUid, member.getUid())) {
            return false;
        }
        String email = member.getEmail() == null ? "" : member.getEmail().trim();
        return !email.isEmpty() && EMAIL_PATTERN.matcher(email).matches();
    }

    private String resolveSenderAddress() {
        String configured = properties.getFromAddress();
        if (configured != null && !configured.isBlank()) {
            return validAddress(configured);
        }
        return validAddress(Email.configuredEmailUsername());
    }

    private static String validAddress(String address) {
        if (address == null) {
            return null;
        }
        String trimmed = address.trim();
        int at = trimmed.indexOf('@');
        return at > 0 && at < trimmed.length() - 1 ? trimmed : null;
    }

    private String resolveReplyDomain(String senderAddress) {
        String configured = properties.getReplyDomain();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        return senderAddress.substring(senderAddress.indexOf('@') + 1);
    }

    String buildUnsubscribeUrl(String token) {
        String baseUrl = properties.getBaseUrl() == null ? "" : properties.getBaseUrl().trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        return baseUrl + "/api/groups/chat/email/unsubscribe?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }
}
