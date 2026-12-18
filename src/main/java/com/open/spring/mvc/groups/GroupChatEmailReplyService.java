package com.open.spring.mvc.groups;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.open.spring.mvc.groups.GroupChatIdentityService.AuthenticatedIdentity;
import com.open.spring.mvc.person.Person;

import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import lombok.RequiredArgsConstructor;

/**
 * Turns an emailed reply into a message in the matching group chat.
 *
 * The reply address is {@code local+g-<token>@domain}; the token identifies one
 * subscription (and therefore one group and one member). A reply is only accepted when
 * the subscription is still active, the person is still a member of the group, and the
 * sender address matches the member's email on file.
 */
@Service
@RequiredArgsConstructor
public class GroupChatEmailReplyService {

    private static final Logger logger = LoggerFactory.getLogger(GroupChatEmailReplyService.class);

    static final int MAX_REPLY_LENGTH = 2000;

    /**
     * A line that starts the quoted copy of the notification. Everything from this line
     * down is left out of the posted chat message.
     */
    private static final Pattern QUOTED_START = Pattern.compile(
            "(?i)^(?:On\\s.+wrote:|From:\\s*\\S+@\\S+|-----Original Message-----|_{5,}|-{2,}\\s*Original Message\\s*-{2,})\\s*$");

    public enum ReplyStatus {
        POSTED,
        NO_TOKEN,
        UNKNOWN_TOKEN,
        MUTED,
        NOT_A_MEMBER,
        SENDER_MISMATCH,
        EMPTY_REPLY,
        FAILED
    }

    public record ReplyResult(ReplyStatus status, Long groupId, String messageId) {
        public boolean posted() {
            return status == ReplyStatus.POSTED;
        }
    }

    private final GroupChatEmailSubscriptionService subscriptions;
    private final GroupsJpaRepository groupsRepository;
    private final GroupChatRealtimeService realtimeService;

    /**
     * Processes one inbound email. Never throws for bad input: an email from a stranger
     * or an unknown token simply returns the matching status so the poller can move on.
     */
    public ReplyResult processInboundEmail(String fromAddress, Collection<String> recipientAddresses,
                                           String subject, String rawBody) {
        String token = extractToken(recipientAddresses);
        if (token == null) {
            return new ReplyResult(ReplyStatus.NO_TOKEN, null, null);
        }

        Optional<GroupChatEmailSubscription> found = subscriptions.findByToken(token);
        if (found.isEmpty()) {
            return new ReplyResult(ReplyStatus.UNKNOWN_TOKEN, null, null);
        }
        GroupChatEmailSubscription subscription = found.get();
        if (!subscription.isEnabled()) {
            return new ReplyResult(ReplyStatus.MUTED, groupIdOf(subscription.getGroup()), null);
        }

        Groups group = subscription.getGroup();
        Person person = subscription.getPerson();
        if (group == null || group.getId() == null || person == null || person.getId() == null) {
            return new ReplyResult(ReplyStatus.UNKNOWN_TOKEN, groupIdOf(group), null);
        }

        Long groupId = group.getId();
        List<Person> members = groupsRepository.findMembersOf(groupId);
        boolean member = members != null && members.stream()
                .anyMatch(candidate -> candidate != null && Objects.equals(candidate.getId(), person.getId()));
        if (!member) {
            return new ReplyResult(ReplyStatus.NOT_A_MEMBER, groupId, null);
        }

        if (!senderMatchesMember(fromAddress, person)) {
            return new ReplyResult(ReplyStatus.SENDER_MISMATCH, groupId, null);
        }

        String message = cleanReplyText(rawBody);
        if (message.isEmpty()) {
            return new ReplyResult(ReplyStatus.EMPTY_REPLY, groupId, null);
        }

        try {
            List<GroupChatMessage> saved = realtimeService.publishMessage(
                    groupId, message, null,
                    new AuthenticatedIdentity(person.getUid(), person.getName()));
            String messageId = saved == null || saved.isEmpty()
                    ? null : saved.get(saved.size() - 1).getId();
            return new ReplyResult(ReplyStatus.POSTED, groupId, messageId);
        } catch (RuntimeException e) {
            logger.warn("Could not post email reply to group {}: {}", groupId, e.getMessage());
            return new ReplyResult(ReplyStatus.FAILED, groupId, null);
        }
    }

    /** Finds our token in any recipient address (To, Cc, Delivered-To, etc.). */
    static String extractToken(Collection<String> addresses) {
        if (addresses == null) {
            return null;
        }
        for (String address : addresses) {
            if (address == null || address.isBlank()) {
                continue;
            }
            Matcher matcher = GroupChatEmailSubscriptionService.TOKEN_IN_ADDRESS.matcher(address);
            if (matcher.find()) {
                return matcher.group(1).toLowerCase(Locale.ROOT);
            }
        }
        return null;
    }

    /**
     * Keeps what the person wrote above the quoted notification, drops quoted lines that
     * begin with {@code >}, and trims the result. Empty when nothing is left to post.
     */
    public static String cleanReplyText(String rawBody) {
        if (rawBody == null || rawBody.isBlank()) {
            return "";
        }
        String normalized = rawBody.replace("\r\n", "\n").replace('\r', '\n');
        List<String> kept = new ArrayList<>();
        for (String line : normalized.split("\n", -1)) {
            String trimmed = line.trim();
            if (QUOTED_START.matcher(trimmed).matches()) {
                break;
            }
            if (trimmed.startsWith(">")) {
                continue;
            }
            kept.add(line);
        }
        String cleaned = String.join("\n", kept).trim();
        if (cleaned.length() > MAX_REPLY_LENGTH) {
            cleaned = cleaned.substring(0, MAX_REPLY_LENGTH).trim();
        }
        return cleaned;
    }

    private static boolean senderMatchesMember(String fromAddress, Person person) {
        String memberEmail = person.getEmail() == null ? "" : person.getEmail().trim().toLowerCase(Locale.ROOT);
        String senderEmail = normalizeAddress(fromAddress);
        return !memberEmail.isEmpty() && !senderEmail.isEmpty() && memberEmail.equals(senderEmail);
    }

    private static String normalizeAddress(String address) {
        if (address == null || address.isBlank()) {
            return "";
        }
        try {
            InternetAddress parsed = new InternetAddress(address, false);
            String plain = parsed.getAddress();
            return plain == null ? "" : plain.trim().toLowerCase(Locale.ROOT);
        } catch (AddressException e) {
            return address.trim().toLowerCase(Locale.ROOT);
        }
    }

    private static Long groupIdOf(Groups group) {
        return group == null ? null : group.getId();
    }
}
