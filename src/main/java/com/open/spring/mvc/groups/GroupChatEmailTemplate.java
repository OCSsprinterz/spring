package com.open.spring.mvc.groups;

import org.springframework.web.util.HtmlUtils;

/**
 * Builds the subject, plain-text body and HTML body for a group-chat notification email.
 * Kept apart from delivery and subscription logic so the template can be read and changed
 * in one place, and every user-supplied value is escaped before it enters the HTML.
 *
 * <p>Colors are the OCS palette: the dark site background (#121212), panel (#1F2020),
 * surface (#2A2D2D), the coral red from the OCS logo (#E06666), the site accent blue
 * (#4CAFEF), text (#F0F0F0) and muted text (#AAAAAA). Styles are inline because many
 * email clients strip {@code <style>} blocks.
 */
public final class GroupChatEmailTemplate {

    private static final int SUBJECT_PREVIEW_LENGTH = 80;

    /** Official OCS logo served from the Pages site. */
    public static final String OCS_LOGO_URL =
            "https://pages.opencodingsociety.com/assets/images/ocs-logo.png";

    private static final String PLAIN_TEMPLATE = """
            OPEN CODING SOCIETY · GROUP CHAT

            {{author}} sent a message in {{group}}:

            {{message}}

            {{image}}Reply to this email to respond in the group chat.

            To stop receiving emails from this group chat, click:
            {{unsubscribeUrl}}

            You received this email because you are a member of {{group}} on Open Coding Society.
            """;

    private static final String HTML_TEMPLATE = """
            <!doctype html>
            <html lang="en">
            <head>
              <meta charset="utf-8">
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <title>{{subject}}</title>
            </head>
            <body style="margin:0;padding:0;background:#121212;font-family:Arial,Helvetica,sans-serif;color:#F0F0F0;line-height:1.5;">
              <div style="display:none;max-height:0;overflow:hidden;opacity:0;color:transparent;">{{preheader}}</div>
              <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="background:#121212;">
                <tr>
                  <td align="center" style="padding:28px 16px;">
                    <table role="presentation" width="100%" cellpadding="0" cellspacing="0" border="0" style="width:100%;max-width:600px;background:#1F2020;border:1px solid #2A2D2D;border-top:4px solid #E06666;border-radius:12px;">
                      <tr>
                        <td style="padding:22px 28px 18px;border-bottom:1px solid #2A2D2D;">
                          <table role="presentation" cellpadding="0" cellspacing="0" border="0">
                            <tr>
                              <td width="56" valign="middle">
                                <a href="https://pages.opencodingsociety.com/" style="text-decoration:none;">
                                  <img src="https://pages.opencodingsociety.com/assets/images/ocs-logo.png" width="56" height="56" alt="Open Coding Society" style="display:block;width:56px;height:56px;border:0;border-radius:12px;">
                                </a>
                              </td>
                              <td valign="middle" style="padding-left:14px;">
                                <div style="font-size:18px;font-weight:bold;color:#F0F0F0;letter-spacing:0.2px;">Open Coding Society</div>
                                <div style="font-size:11px;font-weight:bold;letter-spacing:1.6px;text-transform:uppercase;color:#4CAFEF;padding-top:3px;">Group Chat</div>
                              </td>
                            </tr>
                          </table>
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:24px 28px 8px;">
                          <p style="margin:0 0 14px;font-size:16px;color:#F0F0F0;"><strong>{{author}}</strong> sent a message in <strong style="color:#E06666;">{{group}}</strong>:</p>
                          <div style="margin:0 0 18px;padding:14px 16px;background:#121212;border-left:4px solid #4CAFEF;border-radius:6px;font-size:16px;color:#F0F0F0;white-space:pre-wrap;">{{message}}</div>
                          {{image}}<p style="margin:0 0 20px;font-size:14px;color:#AAAAAA;">&#8617; Reply to this email to respond in the group chat.</p>
                        </td>
                      </tr>
                      <tr>
                        <td style="padding:0 28px 26px;">
                          <table role="presentation" cellpadding="0" cellspacing="0" border="0">
                            <tr>
                              <td style="border-radius:8px;background:#2A2D2D;border:1px solid #E06666;">
                                <a href="{{unsubscribeUrl}}" style="display:inline-block;padding:11px 16px;color:#F0F0F0;text-decoration:none;font-size:13px;font-weight:bold;">Stop emails from this group chat</a>
                              </td>
                            </tr>
                          </table>
                        </td>
                      </tr>
                    </table>
                    <p style="margin:18px auto 0;max-width:600px;font-size:12px;line-height:1.5;color:#8A8A8A;text-align:center;">You received this email because you are a member of {{group}} on Open Coding Society.</p>
                  </td>
                </tr>
              </table>
            </body>
            </html>
            """;

    private GroupChatEmailTemplate() {
    }

    /** The finished email content for one recipient. */
    public record EmailContent(String subject, String plainText, String htmlBody) {
    }

    public static EmailContent render(String groupName, String authorName, String message,
                                      String image, String unsubscribeUrl) {
        String group = blankToDefault(groupName, "Group chat");
        String author = blankToDefault(authorName, "Someone");
        String messageText = message == null ? "" : message.trim();
        String safeUnsubscribeUrl = unsubscribeUrl == null ? "" : unsubscribeUrl;

        String subject = buildSubject(group, author, messageText);
        String plain = renderPlain(author, group, messageText, image, safeUnsubscribeUrl);
        String html = renderHtml(author, group, messageText, image, safeUnsubscribeUrl, subject);
        return new EmailContent(subject, plain, html);
    }

    private static String buildSubject(String groupName, String authorName, String message) {
        String preview = message.replaceAll("\\s+", " ").trim();
        if (preview.length() > SUBJECT_PREVIEW_LENGTH) {
            preview = preview.substring(0, SUBJECT_PREVIEW_LENGTH - 1).trim() + "…";
        }
        return "[" + groupName + "] " + authorName
                + (preview.isEmpty() ? " sent a message" : ": " + preview);
    }

    private static String renderPlain(String author, String group, String message,
                                      String image, String unsubscribeUrl) {
        String imageLine = hasImage(image) ? "[An image was shared]\n\n" : "";
        return PLAIN_TEMPLATE
                .replace("{{author}}", author)
                .replace("{{group}}", group)
                .replace("{{message}}", message)
                .replace("{{image}}", imageLine)
                .replace("{{unsubscribeUrl}}", unsubscribeUrl);
    }

    private static String renderHtml(String author, String group, String message,
                                     String image, String unsubscribeUrl, String subject) {
        String safeAuthor = HtmlUtils.htmlEscape(author);
        String safeGroup = HtmlUtils.htmlEscape(group);
        String messageHtml = HtmlUtils.htmlEscape(message)
                .replace("\r\n", "\n")
                .replace("\r", "\n")
                .replace("\n", "<br>");
        String preview = message.replaceAll("\\s+", " ").trim();
        if (preview.isEmpty()) {
            preview = "sent a message";
        }
        String preheader = HtmlUtils.htmlEscape(author + " in " + group + ": " + preview);
        String imageHtml = hasImage(image)
                ? "<p style=\"margin:0 0 16px;font-size:14px;color:#AAAAAA;\">An image was shared in this message.</p>\n                          "
                : "";
        return HTML_TEMPLATE
                .replace("{{subject}}", HtmlUtils.htmlEscape(subject))
                .replace("{{preheader}}", preheader)
                .replace("{{author}}", safeAuthor)
                .replace("{{group}}", safeGroup)
                .replace("{{message}}", messageHtml)
                .replace("{{image}}", imageHtml)
                .replace("{{unsubscribeUrl}}", HtmlUtils.htmlEscape(unsubscribeUrl));
    }

    private static String blankToDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private static boolean hasImage(String image) {
        return image != null && !image.isBlank();
    }
}
