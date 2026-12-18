package com.open.spring.mvc.groups;

import java.time.Instant;

import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import com.open.spring.mvc.person.Person;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One group-chat email subscription for one member.
 *
 * The token is the capability used in two places:
 * <ul>
 *   <li>the Reply-To address of notification emails
 *       ({@code local+g-<token>@domain}), so a reply can be matched back to this person and group;</li>
 *   <li>the unsubscribe button link, which sets {@link #enabled} to false.</li>
 * </ul>
 * A member with no row has never been emailed for this group yet; a row with
 * {@code enabled == false} means they clicked "Stop emails" and must not be emailed again.
 */
@Entity
@Table(
    name = "group_chat_email_subscription",
    uniqueConstraints = {
        @UniqueConstraint(columnNames = {"group_id", "person_id"}),
        @UniqueConstraint(columnNames = {"token"})
    })
@Getter
@Setter
@NoArgsConstructor
public class GroupChatEmailSubscription {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "group_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Groups group;

    @ManyToOne
    @JoinColumn(name = "person_id", nullable = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Person person;

    @Column(nullable = false, length = 64)
    private String token;

    @Column(nullable = false)
    private boolean enabled = true;

    private Instant createdAt;

    private Instant updatedAt;

    public GroupChatEmailSubscription(Groups group, Person person, String token) {
        this.group = group;
        this.person = person;
        this.token = token;
        this.enabled = true;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }
}
