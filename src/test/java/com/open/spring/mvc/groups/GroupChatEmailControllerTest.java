package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class GroupChatEmailControllerTest {

    private static final String TOKEN = "g-" + "d".repeat(32);

    private GroupChatEmailSubscriptionService subscriptions;
    private GroupChatEmailController controller;

    @BeforeEach
    void setUp() {
        subscriptions = mock(GroupChatEmailSubscriptionService.class);
        controller = new GroupChatEmailController(subscriptions);
    }

    @Test
    void getWithValidTokenStopsEmailsAndShowsGroupNameEscaped() {
        when(subscriptions.unsubscribe(TOKEN)).thenReturn(Optional.of(
                new GroupChatEmailSubscriptionService.UnsubscribeResult("<b>CSA</b>", "Ada Lovelace")));

        ResponseEntity<String> response = controller.unsubscribeGet(TOKEN);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getHeaders().getContentType().toString().startsWith("text/html"));
        assertTrue(response.getBody().contains("Emails stopped"));
        assertTrue(response.getBody().contains("&lt;b&gt;CSA&lt;/b&gt;"));
        assertTrue(!response.getBody().contains("<b>CSA</b>"));
    }

    @Test
    void postWithValidTokenAlsoWorksForOneClickUnsubscribe() {
        when(subscriptions.unsubscribe(TOKEN)).thenReturn(Optional.of(
                new GroupChatEmailSubscriptionService.UnsubscribeResult("CSA", "Ada Lovelace")));

        ResponseEntity<String> response = controller.unsubscribePost(TOKEN);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("You will no longer receive email notifications"));
    }

    @Test
    void missingTokenIsBadRequestAndUnknownTokenIsNotFound() {
        when(subscriptions.unsubscribe("g-" + "e".repeat(32))).thenReturn(Optional.empty());

        assertEquals(HttpStatus.BAD_REQUEST, controller.unsubscribeGet(null).getStatusCode());
        assertEquals(HttpStatus.BAD_REQUEST, controller.unsubscribeGet("  ").getStatusCode());
        assertEquals(HttpStatus.NOT_FOUND, controller.unsubscribeGet("g-" + "e".repeat(32)).getStatusCode());
    }
}
