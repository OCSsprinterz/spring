package com.open.spring.mvc.groups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class GroupChatEmailTemplateTest {

    private static final String URL =
            "https://spring.example/api/groups/chat/email/unsubscribe?token=g-abc";

    @Test
    void rendersSubjectPlainTextAndHtmlFromOneTemplate() {
        GroupChatEmailTemplate.EmailContent content = GroupChatEmailTemplate.render(
                "CSA", "Grace Hopper", "Works for me", null, URL);

        assertEquals("[CSA] Grace Hopper: Works for me", content.subject());
        assertTrue(content.plainText().contains("Grace Hopper sent a message in CSA:"));
        assertTrue(content.plainText().contains("Works for me"));
        assertTrue(content.plainText().contains("Reply to this email to respond in the group chat."));
        assertTrue(content.plainText().contains(URL));
        assertFalse(content.plainText().contains("[An image was shared]"));

        assertTrue(content.htmlBody().contains("<!doctype html>"));
        assertTrue(content.htmlBody().contains("<strong>Grace Hopper</strong>"));
        assertTrue(content.htmlBody().contains(">CSA</strong>"));
        assertTrue(content.htmlBody().contains("Works for me"));
        assertTrue(content.htmlBody().contains("Stop emails from this group chat"));
        assertTrue(content.htmlBody().contains("href=\"" + URL + "\""));
        assertTrue(content.htmlBody().contains(GroupChatEmailTemplate.OCS_LOGO_URL));
        assertTrue(content.htmlBody().contains("alt=\"Open Coding Society\""));
        assertTrue(content.htmlBody().contains("#121212"));
        assertTrue(content.htmlBody().contains("#E06666"));
        assertTrue(content.htmlBody().contains("#4CAFEF"));
        assertFalse(content.htmlBody().contains("An image was shared"));
    }

    @Test
    void escapesHtmlAndPreservesNewlinesInHtml() {
        GroupChatEmailTemplate.EmailContent content = GroupChatEmailTemplate.render(
                "CSA <team>", "<b>Bad</b>", "Hi <script>x</script>\nline 2", "img", URL);

        assertFalse(content.htmlBody().contains("<script>"));
        assertTrue(content.htmlBody().contains("&lt;script&gt;"));
        assertTrue(content.htmlBody().contains("&lt;b&gt;Bad&lt;/b&gt;"));
        assertTrue(content.htmlBody().contains("CSA &lt;team&gt;"));
        assertTrue(content.htmlBody().contains("line 2"));
        assertTrue(content.htmlBody().contains("Hi &lt;script&gt;x&lt;/script&gt;<br>line 2"));
        assertTrue(content.htmlBody().contains("An image was shared in this message."));
        assertTrue(content.plainText().contains("[An image was shared]"));
    }

    @Test
    void truncatesLongMessagePreviewsInTheSubject() {
        String longMessage = "word ".repeat(40);
        GroupChatEmailTemplate.EmailContent content = GroupChatEmailTemplate.render(
                "CSA", "Ada", longMessage, null, URL);
        assertTrue(content.subject().startsWith("[CSA] Ada: word"));
        assertTrue(content.subject().endsWith("…"));
        assertTrue(content.subject().length() < 110);
    }
}
