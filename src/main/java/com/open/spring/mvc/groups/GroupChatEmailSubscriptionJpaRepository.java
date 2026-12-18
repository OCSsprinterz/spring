package com.open.spring.mvc.groups;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

import com.open.spring.mvc.person.Person;

public interface GroupChatEmailSubscriptionJpaRepository
        extends JpaRepository<GroupChatEmailSubscription, Long> {

    Optional<GroupChatEmailSubscription> findByGroupAndPerson(Groups group, Person person);

    Optional<GroupChatEmailSubscription> findByToken(String token);

    /** Every subscription row for a group, used to notify all its members in one query. */
    List<GroupChatEmailSubscription> findByGroup(Groups group);
}
