package com.messaging.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Checks that a message survives being written as a CSP/1 frame and read back. */
class CustomProtocolTest {

    private final CustomProtocol protocol = new CustomProtocol();

    private Message chatMessage() {
        Message message = new Message(MessageType.MESSAGE);
        message.setId("id-1");
        message.setFrom("alice");
        message.setTo("bob");
        message.setTs(1733600000000L);
        // the payload contains the separator, a line break, a percent sign, a plus and Arabic text
        message.setPayload("hi | there\nnew 100% a+b مرحبا");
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
        assertThat(result.getPayload()).isEqualTo("hi | there\nnew 100% a+b مرحبا");
        assertThat(result.getIv()).isNull();
    }

    @Test
    void aFrameHasExactlyEightFieldsAndOneLine() {
        String frame = protocol.encode(chatMessage());

        assertThat(frame).startsWith("CSP1|MESSAGE|id-1|alice|bob|1733600000000||");
        assertThat(frame.split("\\|", -1)).hasSize(8);
        assertThat(frame).doesNotContain("\n");
    }

    @Test
    void spacesAreWrittenAsPercent20LikeTheBrowserDoes() {
        Message message = chatMessage();
        message.setPayload("a b");

        assertThat(protocol.encode(message)).endsWith("|a%20b");
    }

    @Test
    void aFrameWrittenByTheBrowserCanBeRead() throws Exception {
        // exactly what cspEncode() in client/app.js produces for this message
        String frame = "CSP1|MESSAGE|a%7Cb|alice|bob|123||hi%20%7C%20there%0Anew%25%20line";

        Message result = protocol.decode(frame);

        assertThat(result.getId()).isEqualTo("a|b");
        assertThat(result.getPayload()).isEqualTo("hi | there\nnew% line");
    }

    @Test
    void historyIsSentAsOneFramePerLineInThePayload() throws Exception {
        Message history = Message.history(List.of(chatMessage(), chatMessage()));

        Message result = protocol.decode(protocol.encode(history));

        assertThat(result.getType()).isEqualTo(MessageType.HISTORY);
        assertThat(result.getHistory()).hasSize(2);
        assertThat(result.getHistory().get(1).getPayload()).isEqualTo("hi | there\nnew 100% a+b مرحبا");
    }

    @Test
    void anEmptyHistoryStaysEmpty() throws Exception {
        Message result = protocol.decode(protocol.encode(Message.history(List.of())));

        assertThat(result.getHistory()).isEmpty();
    }

    // ----- frames that must be refused -----

    @ParameterizedTest
    @ValueSource(strings = {
            "hello",                                  // not a frame at all
            "CSP1|MESSAGE|only|four",                 // too few fields
            "CSP1|MESSAGE|a|b|c|1||p|extra",          // too many fields
            "XXX1|MESSAGE|a|b|c|1||p",                // wrong protocol name
            "CSP1|NOT_A_TYPE|a|b|c|1||p",             // unknown type
            "CSP1|MESSAGE|a|b|c|yesterday||p",        // ts is not a number
            "CSP1|MESSAGE|a|b|c|1||%zz"               // broken percent-code
    })
    void badFramesAreRejected(String frame) {
        assertThatThrownBy(() -> protocol.decode(frame))
                .isInstanceOf(Message.BadFrameException.class);
    }
}
