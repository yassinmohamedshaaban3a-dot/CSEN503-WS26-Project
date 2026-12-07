package com.messaging.messaging;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.messaging.protocol.Message;
import com.messaging.protocol.MessageType;

/** No loss, no duplication, correct sync. */
class DeliveryManagerTest {

    private final DeliveryManager delivery = new DeliveryManager();

    private static Message msg(String id, String from, String to) {
        return new Message(MessageType.MESSAGE).setId(id).setFrom(from).setTo(to).setTs(1L).setPayload("p");
    }

    @Test
    void stampsServerTimeInsteadOfClientTime() {
        Message stored = delivery.accept(msg("1", "alice", "bob")).message();
        assertThat(stored.getTs()).isGreaterThan(1L);   // client's ts=1 was replaced
    }

    @Test
    void resendIsRecognisedAsDuplicateAndKeepsTheSameTs() {
        DeliveryManager.Accepted first = delivery.accept(msg("1", "alice", "bob"));
        DeliveryManager.Accepted again = delivery.accept(msg("1", "alice", "bob"));
        assertThat(first.duplicate()).isFalse();
        assertThat(again.duplicate()).isTrue();
        assertThat(again.message().getTs()).isEqualTo(first.message().getTs());
        assertThat(delivery.size()).isEqualTo(1);
    }

    @Test
    void timestampsAreUniqueAndIncreasing() {
        long prev = 0;
        for (int i = 0; i < 1000; i++) {
            long ts = delivery.accept(msg("m" + i, "a", "b")).message().getTs();
            assertThat(ts).isGreaterThan(prev);
            prev = ts;
        }
    }

    @Test
    void historyOnlyContainsTheUsersOwnConversations() {
        delivery.accept(msg("1", "alice", "bob"));
        delivery.accept(msg("2", "bob", "alice"));
        delivery.accept(msg("3", "carol", "dave"));
        assertThat(delivery.historyFor("alice")).extracting(Message::getId).containsExactly("1", "2");
        assertThat(delivery.historyFor("carol")).extracting(Message::getId).containsExactly("3");
    }

    @Test
    void syncReturnsEverythingFromTheGivenTimestampOn() {
        long t1 = delivery.accept(msg("1", "alice", "bob")).message().getTs();
        long t2 = delivery.accept(msg("2", "alice", "bob")).message().getTs();
        delivery.accept(msg("3", "alice", "bob"));
        // ">=": the message exactly at the edge is included again (client de-duplicates by id)
        assertThat(delivery.since("bob", t2)).extracting(Message::getId).containsExactly("2", "3");
        assertThat(delivery.since("bob", t1 - 1)).hasSize(3);
    }

    @Test
    void storedMessagesCannotBeChangedFromOutside() {
        Message stored = delivery.accept(msg("1", "alice", "bob")).message();
        stored.setPayload("changed");
        assertThat(delivery.historyFor("bob").get(0).getPayload()).isEqualTo("p");
    }

    @Test
    void concurrentSendersLoseNothingAndDuplicateNothing() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        List<Runnable> jobs = new ArrayList<>();
        for (int i = 0; i < 2000; i++) {
            String id = "m" + (i % 1000);                // every id is sent twice
            jobs.add(() -> delivery.accept(msg(id, "alice", "bob")));
        }
        jobs.forEach(pool::execute);
        pool.shutdown();
        assertThat(pool.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        assertThat(delivery.size()).isEqualTo(1000);
        assertThat(delivery.historyFor("bob")).extracting(Message::getTs).doesNotHaveDuplicates();
    }
}
