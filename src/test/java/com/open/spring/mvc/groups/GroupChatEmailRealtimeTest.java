package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import com.open.spring.mvc.calls.CallContextType;
import com.open.spring.mvc.calls.CallRecord;
import com.open.spring.mvc.groups.GroupChatIdentityService.AuthenticatedIdentity;
import com.open.spring.mvc.reactions.MessageReactionService;

class GroupChatEmailRealtimeTest {

    private GroupChatService chat;
    private GroupsJpaRepository groupsRepository;
    private SimpMessagingTemplate messaging;
    private GroupChatEmailNotifier notifier;
    private GroupChatRealtimeService realtime;
    private Groups group;

    @BeforeEach
    void setUp() {
        chat = mock(GroupChatService.class);
        groupsRepository = mock(GroupsJpaRepository.class);
        messaging = mock(SimpMessagingTemplate.class);
        notifier = mock(GroupChatEmailNotifier.class);
        realtime = new GroupChatRealtimeService(
                chat, groupsRepository, messaging, mock(MessageReactionService.class), notifier);

        group = new Groups();
        ReflectionTestUtils.setField(group, "id", 7L);
        group.setName("CSA");
        when(groupsRepository.findById(7L)).thenReturn(Optional.of(group));
        when(chat.addMessage(eq("CSA"), any(GroupChatMessage.class)))
                .thenAnswer(call -> List.of(call.<GroupChatMessage>getArgument(1)));
    }

    @Test
    void aSavedChatMessageTriggersEmailNotifications() {
        realtime.publishMessage(7L, "Works for me", null,
                new AuthenticatedIdentity("grace", "Grace Hopper"));

        verify(notifier).notifyGroupMessage(7L, "CSA", "Grace Hopper", "grace", "Works for me", null);
    }

    @Test
    void anEmailNotifierFailureDoesNotBreakSendingTheChatMessage() {
        doThrow(new RuntimeException("mail down")).when(notifier)
                .notifyGroupMessage(any(), any(), any(), any(), any(), any());

        assertDoesNotThrow(() -> realtime.publishMessage(7L, "Works for me", null,
                new AuthenticatedIdentity("grace", "Grace Hopper")));
        verify(messaging).convertAndSend(eq(GroupChatRealtimeService.GROUP_TOPIC_PREFIX + 7L), any(Object.class));
    }

    @Test
    void callRecordsAreSavedWithoutSendingEmail() {
        String record = CallRecord.started(1L, CallContextType.GROUP, "7");
        realtime.publishRecord(7L, record, new AuthenticatedIdentity("grace", "Grace Hopper"));

        verify(chat).addMessage(eq("CSA"), any(GroupChatMessage.class));
        verifyNoInteractions(notifier);
    }
}
