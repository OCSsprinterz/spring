package com.open.spring.mvc.groups;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

import lombok.RequiredArgsConstructor;

/**
 * The public unsubscribe link behind the "Stop emails from this group chat" button in
 * notification emails. No login is needed: the unguessable subscription token in the
 * link is the capability. POST is included for mail providers that send one-click
 * unsubscribe requests (RFC 8058, List-Unsubscribe-Post).
 */
@RestController
@RequestMapping("/api/groups/chat/email")
@RequiredArgsConstructor
public class GroupChatEmailController {

    private static final MediaType HTML_UTF8 = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final GroupChatEmailSubscriptionService subscriptions;

    @GetMapping(value = "/unsubscribe", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> unsubscribeGet(@RequestParam(name = "token", required = false) String token) {
        return unsubscribe(token);
    }

    @PostMapping(value = "/unsubscribe", produces = MediaType.TEXT_HTML_VALUE)
    public ResponseEntity<String> unsubscribePost(@RequestParam(name = "token", required = false) String token) {
        return unsubscribe(token);
    }

    private ResponseEntity<String> unsubscribe(String token) {
        if (token == null || token.isBlank()) {
            return html(HttpStatus.BAD_REQUEST, page("Missing unsubscribe link",
                    "This unsubscribe link is missing its token."));
        }
        Optional<GroupChatEmailSubscriptionService.UnsubscribeResult> result = subscriptions.unsubscribe(token);
        if (result.isEmpty()) {
            return html(HttpStatus.NOT_FOUND, page("Link not found",
                    "This unsubscribe link is invalid or has expired."));
        }
        String group = result.get().groupName();
        String groupLabel = group == null || group.isBlank() ? "this group chat" : HtmlUtils.htmlEscape(group);
        return html(HttpStatus.OK, page("Emails stopped",
                "You will no longer receive email notifications from <strong>" + groupLabel
                        + "</strong>. You can still read and post in the group chat on the website."));
    }

    private static ResponseEntity<String> html(HttpStatus status, String body) {
        return ResponseEntity.status(status).contentType(HTML_UTF8).body(body);
    }

    private static String page(String title, String messageHtml) {
        return "<!doctype html><html><head><meta charset=\"utf-8\"><title>"
                + HtmlUtils.htmlEscape(title)
                + "</title></head><body style=\"font-family:Arial,Helvetica,sans-serif;color:#1f2937;"
                + "max-width:560px;margin:48px auto;padding:0 20px;\">"
                + "<h1 style=\"font-size:22px;\">" + HtmlUtils.htmlEscape(title) + "</h1>"
                + "<p style=\"line-height:1.5;\">" + messageHtml + "</p>"
                + "</body></html>";
    }
}
