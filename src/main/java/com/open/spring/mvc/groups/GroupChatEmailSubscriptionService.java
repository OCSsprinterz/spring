package com.open.spring.mvc.groups;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import com.open.spring.mvc.person.Person;

import lombok.RequiredArgsConstructor;

/**
 * Creates, finds and mutes group-chat email subscriptions.
 *
 * Tokens are 128-bit random values written as {@code g-<32 hex characters>}. The token is
 * unguessable and doubles as the reply address suffix and the unsubscribe-link secret, so
 * no separate login is needed to stop emails from a link in one.
 */
@Service
@RequiredArgsConstructor
public class GroupChatEmailSubscriptionService {

    public static final String TOKEN_PREFIX = "g-";
    public static final int TOKEN_HEX_LENGTH = 32;
    /** Matches the reply token in an address such as {@code user+g-<32 hex>@gmail.com}. */
    public static final Pattern TOKEN_IN_ADDRESS =
            Pattern.compile("(?i)(g-[0-9a-f]{" + TOKEN_HEX_LENGTH + "})@");

    private static final SecureRandom RANDOM = new SecureRandom();

    private final GroupChatEmailSubscriptionJpaRepository repository;

    /** A group and member name resolved while an unsubscribe token is still attached. */
    public record UnsubscribeResult(String groupName, String personName) {
    }

    public static String generateToken() {
        byte[] bytes = new byte[TOKEN_HEX_LENGTH / 2];
        RANDOM.nextBytes(bytes);
        return TOKEN_PREFIX + HexFormat.of().formatHex(bytes);
    }

    /** The normalized token, or null when the text is not one of our tokens. */
    public static String normalizeToken(String token) {
        if (token == null) {
            return null;
        }
        String trimmed = token.trim().toLowerCase(Locale.ROOT);
        return isToken(trimmed) ? trimmed : null;
    }

    public static boolean isToken(String token) {
        return token != null
                && token.matches("g-[0-9a-f]{" + TOKEN_HEX_LENGTH + "}");
    }

    public Optional<GroupChatEmailSubscription> findByToken(String token) {
        String normalized = normalizeToken(token);
        if (normalized == null) {
            return Optional.empty();
        }
        return repository.findByToken(normalized);
    }

    public Optional<GroupChatEmailSubscription> findByGroupAndPerson(Groups group, Person person) {
        if (group == null || person == null) {
            return Optional.empty();
        }
        return repository.findByGroupAndPerson(group, person);
    }

    /**
     * Returns the active subscription for this member, creating one on first email, or
     * null when the member has clicked "Stop emails" for this group. Kept synchronized so
     * a burst of messages for the same group doesn't insert two rows for one member.
     */
    public synchronized GroupChatEmailSubscription findOrCreateActive(Groups group, Person person) {
        if (group == null || person == null) {
            return null;
        }
        Optional<GroupChatEmailSubscription> existing = repository.findByGroupAndPerson(group, person);
        if (existing.isPresent()) {
            GroupChatEmailSubscription subscription = existing.get();
            return subscription.isEnabled() ? subscription : null;
        }
        return repository.save(new GroupChatEmailSubscription(group, person, generateToken()));
    }

    /**
     * One query for the group's existing subscriptions, then creates only the missing rows
     * and saves them in one batch. Returns the active subscription by person id; muted
     * members and malformed persons are simply absent from the map.
     */
    public synchronized Map<Long, GroupChatEmailSubscription> activeSubscriptionsByPerson(
            Groups group, List<Person> members) {
        if (group == null || members == null || members.isEmpty()) {
            return Map.of();
        }
        Map<Long, GroupChatEmailSubscription> byPerson = new HashMap<>();
        for (GroupChatEmailSubscription subscription : repository.findByGroup(group)) {
            if (subscription.getPerson() != null && subscription.getPerson().getId() != null) {
                byPerson.put(subscription.getPerson().getId(), subscription);
            }
        }

        Map<Long, GroupChatEmailSubscription> active = new HashMap<>();
        List<GroupChatEmailSubscription> created = new ArrayList<>();
        for (Person member : members) {
            if (member == null || member.getId() == null) {
                continue;
            }
            GroupChatEmailSubscription subscription = byPerson.get(member.getId());
            if (subscription == null) {
                subscription = new GroupChatEmailSubscription(group, member, generateToken());
                byPerson.put(member.getId(), subscription);
                created.add(subscription);
                active.put(member.getId(), subscription);
            } else if (subscription.isEnabled()) {
                active.put(member.getId(), subscription);
            }
        }
        if (!created.isEmpty()) {
            repository.saveAll(created);
        }
        return active;
    }

    /**
     * Turns off notifications for the subscription identified by the token, if there is
     * one. Idempotent: clicking the same unsubscribe link twice still succeeds.
     */
    public Optional<UnsubscribeResult> unsubscribe(String token) {
        Optional<GroupChatEmailSubscription> found = findByToken(token);
        if (found.isEmpty()) {
            return Optional.empty();
        }
        GroupChatEmailSubscription subscription = found.get();
        if (subscription.isEnabled()) {
            subscription.setEnabled(false);
            subscription.setUpdatedAt(Instant.now());
            repository.save(subscription);
        }
        String groupName = subscription.getGroup() == null ? null : subscription.getGroup().getName();
        String personName = subscription.getPerson() == null ? null : subscription.getPerson().getName();
        return Optional.of(new UnsubscribeResult(groupName, personName));
    }
}
