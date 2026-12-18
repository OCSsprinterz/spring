package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.groups.GroupChatEmailReplyService.ReplyResult;
import com.open.spring.mvc.groups.GroupChatEmailReplyService.ReplyStatus;
import com.open.spring.mvc.groups.GroupChatIdentityService.AuthenticatedIdentity;
import com.open.spring.mvc.person.Person;

class GroupChatEmailReplyServiceTest {

    private static final String TOKEN = "g-" + "b".repeat(32);

    private GroupChatEmailSubscriptionService subscriptions;
    private GroupsJpaRepository groupsRepository;
    private GroupChatRealtimeService realtimeService;
    private GroupChatEmailReplyService replyService;
    private Groups group;
    private Person person;
    private GroupChatEmailSubscription subscription;

    @BeforeEach
    void setUp() {
        subscriptions = mock(GroupChatEmailSubscriptionService.class);
        groupsRepository = mock(GroupsJpaRepository.class);
        realtimeService = mock(GroupChatRealtimeService.class);
        replyService = new GroupChatEmailReplyService(subscriptions, groupsRepository, realtimeService);

        group = new Groups();
        ReflectionTestUtils.setField(group, "id", 7L);
        group.setName("CSA");
        person = new Person();
        ReflectionTestUtils.setField(person, "id", 2L);
        person.setUid("ada");
        person.setName("Ada Lovelace");
        person.setEmail("ada@example.com");
        subscription = new GroupChatEmailSubscription(group, person, TOKEN);

        when(subscriptions.findByToken(TOKEN)).thenReturn(Optional.of(subscription));
        when(groupsRepository.findMembersOf(7L)).thenReturn(List.of(person));
        GroupChatMessage savedMessage =
                new GroupChatMessage("Ada Lovelace", "ada", "Saved", "2026-12-17T00:00:00Z", null);
        savedMessage.setId("m1");
        when(realtimeService.publishMessage(eq(7L), anyString(), isNull(), any(AuthenticatedIdentity.class)))
                .thenReturn(List.of(savedMessage));
    }

    private List<String> replyAddresses() {
        return List.of("OCS Group Chat <chat+" + TOKEN + "@gmail.com>");
    }

    @Test
    void aReplyFromTheMemberIsPostedIntoTheGroupChatAsThatMember() {
        String rawBody = "Sounds good, see you then!\n\n"
                + "On Thu, Dec 17, 2026 at 10:00 AM OCS Group Chat <chat+" + TOKEN + "@gmail.com> wrote:\n"
                + "> Grace Hopper sent a message in CSA:\n"
                + "> Works for me\n";

        ReplyResult result = replyService.processInboundEmail(
                "\"Ada Lovelace\" <ADA@example.com>", replyAddresses(), "Re: [CSA] Works for me", rawBody);

        assertTrue(result.posted());
        assertEquals(ReplyStatus.POSTED, result.status());
        assertEquals(7L, result.groupId());
        assertEquals("m1", result.messageId());

        ArgumentCaptor<String> message = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<AuthenticatedIdentity> identity = ArgumentCaptor.forClass(AuthenticatedIdentity.class);
        verify(realtimeService).publishMessage(eq(7L), message.capture(), isNull(), identity.capture());
        assertEquals("Sounds good, see you then!", message.getValue());
        assertEquals("ada", identity.getValue().getUid());
        assertEquals("Ada Lovelace", identity.getValue().getDisplayName());
    }

    @Test
    void tokenCanComeFromAnyRecipientHeaderAndIsCaseInsensitive() {
        String upper = "CHAT+" + TOKEN.toUpperCase() + "@GMAIL.COM";
        assertEquals(TOKEN, GroupChatEmailReplyService.extractToken(List.of("other@example.com", upper)));
        assertEquals(TOKEN, GroupChatEmailReplyService.extractToken(List.of("Delivered-To: chat+" + TOKEN + "@gmail.com")));
        assertEquals(null, GroupChatEmailReplyService.extractToken(List.of("someone@example.com")));
        when(subscriptions.findByToken(TOKEN)).thenReturn(Optional.of(subscription));

        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", List.of("someone@example.com", upper), "Re: hi", "Got it");

        assertEquals(ReplyStatus.POSTED, result.status());
    }

    @Test
    void quotedTextAndQuotedLinesAreNotPosted() {
        String rawBody = "Top reply\n> quoted line\nOn Thu, Dec 17, 2026 at 10:00 AM Someone <a@b.com> wrote:\nold body\n> more";
        assertEquals("Top reply", GroupChatEmailReplyService.cleanReplyText(rawBody));
        assertEquals("", GroupChatEmailReplyService.cleanReplyText(
                "On Thu, Dec 17, 2026 at 10:00 AM Someone <a@b.com> wrote:\n> old body"));
        assertEquals("", GroupChatEmailReplyService.cleanReplyText("   > only quoted\n"));
        assertEquals("Line one\nLine two", GroupChatEmailReplyService.cleanReplyText("Line one\r\nLine two\r\n"));
    }

    @Test
    void anEmptyReplyIsNotPosted() {
        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", replyAddresses(), "Re: hi",
                "On Thu, Dec 17, 2026 at 10:00 AM OCS <x@y.com> wrote:\n> original");
        assertEquals(ReplyStatus.EMPTY_REPLY, result.status());
        verifyNoInteractions(realtimeService);
    }

    @Test
    void emailsWithoutOurAddressAreIgnored() {
        ReplyResult result = replyService.processInboundEmail(
                "stranger@example.com", List.of("other@example.com"), "Hello", "body");
        assertEquals(ReplyStatus.NO_TOKEN, result.status());
        verifyNoInteractions(realtimeService, subscriptions);
    }

    @Test
    void unknownTokenIsRejected() {
        String unknown = "g-" + "c".repeat(32);
        when(subscriptions.findByToken(unknown)).thenReturn(Optional.empty());
        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", List.of("chat+" + unknown + "@gmail.com"), "Re: hi", "hello");
        assertEquals(ReplyStatus.UNKNOWN_TOKEN, result.status());
        verifyNoInteractions(realtimeService);
    }

    @Test
    void mutedMemberRepliesAreRejected() {
        subscription.setEnabled(false);
        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", replyAddresses(), "Re: hi", "hello");
        assertEquals(ReplyStatus.MUTED, result.status());
        verifyNoInteractions(realtimeService);
    }

    @Test
    void aMemberWhoLeftTheGroupCannotPostByEmail() {
        when(groupsRepository.findMembersOf(7L)).thenReturn(List.of());
        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", replyAddresses(), "Re: hi", "hello");
        assertEquals(ReplyStatus.NOT_A_MEMBER, result.status());
        verifyNoInteractions(realtimeService);
    }

    @Test
    void someoneElseUsingTheMemberTokenCannotPost() {
        ReplyResult result = replyService.processInboundEmail(
                "someone.else@example.com", replyAddresses(), "Re: hi", "hello");
        assertEquals(ReplyStatus.SENDER_MISMATCH, result.status());
        verifyNoInteractions(realtimeService);
    }

    @Test
    void storageFailuresAreReportedWithoutThrowing() {
        when(realtimeService.publishMessage(eq(7L), anyString(), isNull(), any(AuthenticatedIdentity.class)))
                .thenThrow(new MessagesStorageUnavailableException(new RuntimeException("S3 down")));
        ReplyResult result = replyService.processInboundEmail(
                "ada@example.com", replyAddresses(), "Re: hi", "hello");
        assertEquals(ReplyStatus.FAILED, result.status());
    }

    @Test
    void replyTextIsCappedToAReasonableLength() {
        String longText = "a".repeat(GroupChatEmailReplyService.MAX_REPLY_LENGTH + 50);
        assertEquals(GroupChatEmailReplyService.MAX_REPLY_LENGTH,
                GroupChatEmailReplyService.cleanReplyText(longText).length());
    }

    @Test
    void htmlFallbackStripsTagsAndEntities() {
        assertFalse(GroupChatEmailImapPoller.stripHtml(
                "<p>Hello &amp; welcome</p><script>bad()</script>").contains("bad"));
        assertTrue(GroupChatEmailImapPoller.stripHtml(
                "<p>Hello &amp; welcome</p><script>bad()</script>").contains("Hello & welcome"));
    }
}
