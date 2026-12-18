package com.open.spring.mvc.groups;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import lombok.Getter;
import lombok.Setter;

/**
 * Settings for group-chat email notifications, replies and the unsubscribe link.
 * Values come from {@code group-chat.email.*} in application.properties or the
 * environment, with sensible defaults for local use.
 */
@Component
@ConfigurationProperties(prefix = "group-chat.email")
@Getter
@Setter
public class GroupChatEmailProperties {

    /** Turns notification emails on or off for the whole server. */
    private boolean enabled = true;

    /** Public base URL of the Spring app, used to build the unsubscribe button link. */
    private String baseUrl = "https://spring.opencodingsociety.com";

    /** Sender address; when blank, the configured SMTP username is used. */
    private String fromAddress = "";

    /** Domain for the per-member reply address; when blank, taken from the sender address. */
    private String replyDomain = "";

    /** Whether the IMAP poller that turns email replies into chat messages runs. */
    private boolean imapEnabled = true;

    /** IMAP host; when blank, derived from the SMTP host (smtp.gmail.com -> imap.gmail.com). */
    private String imapHost = "";

    private int imapPort = 993;

    private long imapPollMs = 60000L;

    private long imapInitialDelayMs = 60000L;
}
