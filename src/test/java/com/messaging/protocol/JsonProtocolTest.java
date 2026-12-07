package com.messaging.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks that a message survives being written as JSON and read back. */
class JsonProtocolTest {

    private final JsonProtocol protocol = new JsonProtocol();

    private Message chatMessage() {
        Message message = new Message(MessageType.MESSAGE);
        message.setId("id-1");
        message.setFrom("alice");
        message.setTo("bob");
        message.setTs(1733600000000L);
        message.setPayload("hello \"bob\" | line\nbreak");
        return message;
    }

    @Test
    void aChatMessageSurvivesEncodeAndDecode() throws Exception {
        Message result = protocol.decode(protocol.encode(chatMessage()));

        assertThat(result.getType()).isEqualTo(MessageType.MESSAGE);
        assertThat(result.getId()).isEqualTo("id-1");
        assertThat(result.getFrom()).isEqualTo("alice");
        assertThat(result.getTo()).isEqualTo("bob");
        assertThat(result.getTs()).isEqualTo(1733600000000L);
        assertThat(result.getPayload()).isEqualTo("hello \"bob\" | line\nbreak");
        assertThat(result.getIv()).isNull();
    }

    @Test
    void theEncryptionIvIsKept() throws Exception {
        Message message = chatMessage();
        message.setIv("aXYxMjM=");

        assertThat(protocol.decode(protocol.encode(message)).getIv()).isEqualTo("aXYxMjM=");
    }

    @Test
    void fieldsThatAreNotSetAreLeftOutOfTheJson() {
        String json = protocol.encode(Message.authOk());

        assertThat(json).isEqualTo("{\"type\":\"AUTH_OK\"}");
    }

    @Test
    void historyIsSentAsAnArrayOfMessages() throws Exception {
        Message history = Message.history(List.of(chatMessage()));

        String json = protocol.encode(history);
        Message result = protocol.decode(json);

        assertThat(json).contains("\"payload\":[{");
        assertThat(result.getHistory()).hasSize(1);
        assertThat(result.getHistory().get(0).getId()).isEqualTo("id-1");
    }

    @Test
    void anEmptyHistoryStaysEmpty() throws Exception {
        Message result = protocol.decode(protocol.encode(Message.history(List.of())));

        assertThat(result.getType()).isEqualTo(MessageType.HISTORY);
        assertThat(result.getHistory()).isEmpty();
    }

    // ----- frames that must be refused -----

    @ParameterizedTest
    @ValueSource(strings = {
            "this is not json",                          // not JSON at all
            "[1, 2, 3]",                                 // JSON, but not an object
            "{\"id\":\"1\"}",                            // no type
            "{\"type\":\"NOT_A_TYPE\"}",                 // unknown type
            "{\"type\":\"MESSAGE\",\"ts\":\"yesterday\"}" // ts is not a number
    })
    void badFramesAreRejected(String frame) {
        assertThatThrownBy(() -> protocol.decode(frame))
                .isInstanceOf(Message.BadFrameException.class);
    }
}
