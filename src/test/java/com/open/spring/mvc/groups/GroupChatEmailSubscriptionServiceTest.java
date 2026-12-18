package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;

class GroupChatEmailSubscriptionServiceTest {

    private GroupChatEmailSubscriptionJpaRepository repository;
    private GroupChatEmailSubscriptionService service;
    private Groups group;
    private Person person;

    @BeforeEach
    void setUp() {
        repository = mock(GroupChatEmailSubscriptionJpaRepository.class);
        service = new GroupChatEmailSubscriptionService(repository);
        group = new Groups();
        ReflectionTestUtils.setField(group, "id", 7L);
        group.setName("CSA");
        person = new Person();
        ReflectionTestUtils.setField(person, "id", 2L);
        person.setUid("ada");
        person.setName("Ada Lovelace");
        person.setEmail("ada@example.com");
    }

    @Test
    void generatedTokensAreUrlSafeAndHaveTheExpectedShape() {
        String token = GroupChatEmailSubscriptionService.generateToken();
        assertTrue(GroupChatEmailSubscriptionService.isToken(token), token);
        assertTrue(GroupChatEmailSubscriptionService.isToken(
                GroupChatEmailSubscriptionService.generateToken()));
        assertFalse(GroupChatEmailSubscriptionService.isToken("g-nothex"));
        assertEquals(token, GroupChatEmailSubscriptionService.normalizeToken("  " + token.toUpperCase() + " "));
        assertNull(GroupChatEmailSubscriptionService.normalizeToken("bad"));
    }

    @Test
    void firstEmailCreatesAnActiveSubscription() {
        when(repository.findByGroupAndPerson(group, person)).thenReturn(Optional.empty());
        when(repository.save(any(GroupChatEmailSubscription.class)))
                .thenAnswer(call -> call.getArgument(0));

        GroupChatEmailSubscription created = service.findOrCreateActive(group, person);

        assertNotNull(created);
        assertTrue(created.isEnabled());
        assertTrue(GroupChatEmailSubscriptionService.isToken(created.getToken()));
        assertEquals(group, created.getGroup());
        assertEquals(person, created.getPerson());
        verify(repository).save(created);
    }

    @Test
    void anExistingActiveSubscriptionIsReused() {
        GroupChatEmailSubscription existing =
                new GroupChatEmailSubscription(group, person, GroupChatEmailSubscriptionService.generateToken());
        when(repository.findByGroupAndPerson(group, person)).thenReturn(Optional.of(existing));

        GroupChatEmailSubscription found = service.findOrCreateActive(group, person);

        assertSame(existing, found);
        verify(repository, never()).save(any());
    }

    @Test
    void aMutedMemberDoesNotGetAnActiveSubscription() {
        GroupChatEmailSubscription muted =
                new GroupChatEmailSubscription(group, person, GroupChatEmailSubscriptionService.generateToken());
        muted.setEnabled(false);
        when(repository.findByGroupAndPerson(group, person)).thenReturn(Optional.of(muted));

        assertNull(service.findOrCreateActive(group, person));
        verify(repository, never()).save(any());
    }

    @Test
    void bulkLookupReusesActiveRowsAndCreatesMissingOnesInOneSave() {
        Person ada = new Person();
        ReflectionTestUtils.setField(ada, "id", 2L);
        ada.setUid("ada");
        ada.setEmail("ada@example.com");
        Person bob = new Person();
        ReflectionTestUtils.setField(bob, "id", 3L);
        bob.setUid("bob");
        bob.setEmail("bob@example.com");
        Person muted = new Person();
        ReflectionTestUtils.setField(muted, "id", 4L);
        muted.setUid("eve");
        muted.setEmail("eve@example.com");
        Person noId = new Person();

        GroupChatEmailSubscription adaActive =
                new GroupChatEmailSubscription(group, ada, GroupChatEmailSubscriptionService.generateToken());
        GroupChatEmailSubscription eveMuted =
                new GroupChatEmailSubscription(group, muted, GroupChatEmailSubscriptionService.generateToken());
        eveMuted.setEnabled(false);
        when(repository.findByGroup(group)).thenReturn(java.util.List.of(adaActive, eveMuted));
        when(repository.saveAll(any())).thenAnswer(call -> call.getArgument(0));

        java.util.Map<Long, GroupChatEmailSubscription> active =
                service.activeSubscriptionsByPerson(group, java.util.List.of(ada, bob, muted, noId));

        assertSame(adaActive, active.get(2L));
        assertTrue(active.containsKey(3L));
        assertTrue(GroupChatEmailSubscriptionService.isToken(active.get(3L).getToken()));
        assertFalse(active.containsKey(4L));
        assertFalse(active.containsKey(null));
        @SuppressWarnings("unchecked")
        org.mockito.ArgumentCaptor<java.util.List<GroupChatEmailSubscription>> saved =
                org.mockito.ArgumentCaptor.forClass(java.util.List.class);
        verify(repository).saveAll(saved.capture());
        assertEquals(1, saved.getValue().size());
        assertEquals(3L, saved.getValue().get(0).getPerson().getId());
    }

    @Test
    void unsubscribeTurnsOffTheSubscriptionAndIsIdempotent() {
        String token = GroupChatEmailSubscriptionService.generateToken();
        GroupChatEmailSubscription subscription = new GroupChatEmailSubscription(group, person, token);
        when(repository.findByToken(token)).thenReturn(Optional.of(subscription));
        when(repository.save(any(GroupChatEmailSubscription.class)))
                .thenAnswer(call -> call.getArgument(0));

        Optional<GroupChatEmailSubscriptionService.UnsubscribeResult> result = service.unsubscribe(token);

        assertTrue(result.isPresent());
        assertEquals("CSA", result.get().groupName());
        assertEquals("Ada Lovelace", result.get().personName());
        assertFalse(subscription.isEnabled());
        assertNotNull(subscription.getUpdatedAt());
        verify(repository).save(subscription);

        // Clicking the same link again still reports the same group and doesn't save again.
        Optional<GroupChatEmailSubscriptionService.UnsubscribeResult> second = service.unsubscribe(token);
        assertEquals("CSA", second.orElseThrow().groupName());
        verify(repository).save(subscription);
    }

    @Test
    void unknownOrMalformedUnsubscribeTokensAreNotFound() {
        when(repository.findByToken(any())).thenReturn(Optional.empty());
        assertTrue(service.unsubscribe("g-" + "f".repeat(32)).isEmpty());
        assertTrue(service.unsubscribe("not-a-token").isEmpty());
        verify(repository, never()).save(any());
    }
}
