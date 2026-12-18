package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.person.Person;

class GroupChatEmailNotifierTest {

    private static final String TOKEN = "g-" + "a".repeat(32);
    private static final String UNSUBSCRIBE_URL =
            "https://spring.example/api/groups/chat/email/unsubscribe?token=" + TOKEN;

    private GroupChatEmailSubscriptionService subscriptions;
    private GroupsJpaRepository groupsRepository;
    private GroupChatEmailTransport transport;
    private GroupChatEmailProperties properties;
    private GroupChatEmailNotifier notifier;
    private Groups group;

    @BeforeEach
    void setUp() {
        subscriptions = mock(GroupChatEmailSubscriptionService.class);
        groupsRepository = mock(GroupsJpaRepository.class);
        transport = mock(GroupChatEmailTransport.class);
        properties = new GroupChatEmailProperties();
        properties.setFromAddress("chat@example.com");
        properties.setReplyDomain("reply.example");
        properties.setBaseUrl("https://spring.example/");
        notifier = new GroupChatEmailNotifier(subscriptions, groupsRepository, transport, properties);

        group = new Groups();
        ReflectionTestUtils.setField(group, "id", 7L);
        group.setName("CSA");
        when(groupsRepository.findById(7L)).thenReturn(Optional.of(group));
        when(transport.send(anyString(), anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(true);
    }

    private static Person person(long id, String uid, String name, String email) {
        Person person = new Person();
        ReflectionTestUtils.setField(person, "id", id);
        person.setUid(uid);
        person.setName(name);
        person.setEmail(email);
        return person;
    }

    @Test
    void emailsEveryOtherMemberWithTheirOwnReplyAndUnsubscribeTokens() {
        Person sender = person(1L, "grace", "Grace Hopper", "grace@example.com");
        Person ada = person(2L, "ada", "Ada Lovelace", "ada@example.com");
        Person noEmail = person(3L, "bob", "Bob", "  ");
        Person muted = person(4L, "eve", "Eve", "eve@example.com");
        when(groupsRepository.findMembersOf(7L)).thenReturn(List.of(sender, ada, noEmail, muted));

        GroupChatEmailSubscription adaSub = new GroupChatEmailSubscription(group, ada, TOKEN);
        when(subscriptions.activeSubscriptionsByPerson(eq(group), anyList()))
                .thenReturn(Map.of(2L, adaSub));

        notifier.notifyNow(7L, "CSA", "Grace Hopper", "grace", "Works for me", null);

        ArgumentCaptor<String> to = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> subject = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> plain = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> replyTo = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, String>> headers = ArgumentCaptor.forClass(Map.class);
        verify(transport, times(1)).send(to.capture(), subject.capture(), plain.capture(),
                html.capture(), replyTo.capture(), headers.capture());

        assertEquals("ada@example.com", to.getValue());
        assertEquals("[CSA] Grace Hopper: Works for me", subject.getValue());
        assertEquals("chat+" + TOKEN + "@reply.example", replyTo.getValue());
        assertTrue(plain.getValue().contains("Reply to this email to respond in the group chat."));
        assertTrue(plain.getValue().contains(UNSUBSCRIBE_URL));
        assertTrue(html.getValue().contains("Stop emails from this group chat"));
        assertTrue(html.getValue().contains("href=\"" + UNSUBSCRIBE_URL + "\""));
        assertEquals("<" + UNSUBSCRIBE_URL + ">", headers.getValue().get("List-Unsubscribe"));
        assertEquals("List-Unsubscribe=One-Click", headers.getValue().get("List-Unsubscribe-Post"));
    }

    @Test
    void htmlEscapesTheMessageAndAuthorAndMentionsAnImage() {
        Person ada = person(2L, "ada", "Ada Lovelace", "ada@example.com");
        when(groupsRepository.findMembersOf(7L)).thenReturn(List.of(ada));
        when(subscriptions.activeSubscriptionsByPerson(eq(group), anyList()))
                .thenReturn(Map.of(2L, new GroupChatEmailSubscription(group, ada, TOKEN)));

        notifier.notifyNow(7L, "CSA", "<b>Bad</b>", "someone",
                "Hi <script>alert('x')</script>\nSecond line", "data:image/png;base64,abc");

        ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
        verify(transport).send(anyString(), anyString(), anyString(), html.capture(),
                anyString(), any());
        String body = html.getValue();
        assertFalse(body.contains("<script>"));
        assertTrue(body.contains("&lt;script&gt;"));
        assertTrue(body.contains("&lt;b&gt;Bad&lt;/b&gt;"));
        assertTrue(body.contains("Second line"));
        assertTrue(body.contains("An image was shared in this message."));
    }

    @Test
    void doesNothingWhenDisabled() {
        properties.setEnabled(false);
        notifier.notifyNow(7L, "CSA", "Grace Hopper", "grace", "Hello", null);
        verifyNoInteractions(groupsRepository, transport, subscriptions);
    }

    @Test
    void skipsEveryoneWhenTheGroupIsGoneOrHasNoSender() {
        when(groupsRepository.findById(7L)).thenReturn(Optional.empty());
        notifier.notifyNow(7L, "CSA", "Grace Hopper", "grace", "Hello", null);
        verifyNoInteractions(transport);

        properties.setFromAddress("not-an-address");
        when(groupsRepository.findById(7L)).thenReturn(Optional.of(group));
        notifier.notifyNow(7L, "CSA", "Grace Hopper", "grace", "Hello", null);
        verifyNoInteractions(transport);
    }

    @Test
    void usesTheConfiguredSmtpUsernameWhenNoFromAddressIsSet() {
        properties.setFromAddress("");
        properties.setReplyDomain("");
        Person ada = person(2L, "ada", "Ada Lovelace", "ada@example.com");
        when(groupsRepository.findMembersOf(7L)).thenReturn(List.of(ada));
        when(subscriptions.activeSubscriptionsByPerson(eq(group), anyList()))
                .thenReturn(Map.of(2L, new GroupChatEmailSubscription(group, ada, TOKEN)));

        notifier.notifyNow(7L, "CSA", "Grace Hopper", "grace", "Hello", null);

        ArgumentCaptor<String> replyTo = ArgumentCaptor.forClass(String.class);
        verify(transport).send(anyString(), anyString(), anyString(), anyString(), replyTo.capture(), any());
        assertTrue(replyTo.getValue().matches("[^@+]+\\+" + TOKEN + "@.+"));
    }
}
