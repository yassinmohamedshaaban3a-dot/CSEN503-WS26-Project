package com.messaging.protocol;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** Encapsulation tests: every message must survive encode -> decode unchanged in both protocols. */
class ProtocolTest {

    private final Message.Codec json = new JsonProtocol();
    private final Message.Codec custom = new CustomProtocol();

    private static Message chat() {
        // payload deliberately contains the CSP/1 separator, a newline, % and non-ASCII text
        return new Message(MessageType.MESSAGE).setId("id-1").setFrom("alice").setTo("bob")
                .setTs(1733600000000L).setPayload("hi | there\nnew line 100% مرحبا");
    }

    private static void assertSame(Message a, Message b) {
        assertThat(b.getType()).isEqualTo(a.getType());
        assertThat(b.getId()).isEqualTo(a.getId());
        assertThat(b.getFrom()).isEqualTo(a.getFrom());
        assertThat(b.getTo()).isEqualTo(a.getTo());
        assertThat(b.getTs()).isEqualTo(a.getTs());
        assertThat(b.getIv()).isEqualTo(a.getIv());
        assertThat(b.getPayload()).isEqualTo(a.getPayload());
        assertThat(b.getHistory()).hasSameSizeAs(a.getHistory());
    }

    @Test
    void jsonRoundTrip() throws Exception {
        Message m = chat();
        assertSame(m, json.decode(json.encode(m)));
    }

    @Test
    void customRoundTrip() throws Exception {
        Message m = chat().setIv("aXYxMjM=");
        assertSame(m, custom.decode(custom.encode(m)));
    }

    @Test
    void customFrameHasEightFieldsAndNoRawSeparatorInFields() {
        String frame = custom.encode(chat());
        assertThat(frame).startsWith("CSP1|MESSAGE|");
        assertThat(frame.split("\\|", -1)).hasSize(8);
        assertThat(frame).doesNotContain("\n");
        assertThat(frame).contains("%20");          // spaces as %20 like JavaScript, never '+'
    }

    @Test
    void customMatchesTheJavaScriptClient() throws Exception {
        // exact frame produced by cspEncode() in client/app.js
        Message m = custom.decode("CSP1|MESSAGE|a%7Cb|alice|bob|123||hi%20%7C%20there%0Anew%25%20line");
        assertThat(m.getId()).isEqualTo("a|b");
        assertThat(m.getPayload()).isEqualTo("hi | there\nnew% line");
        assertThat(m.getIv()).isNull();
    }

    @Test
    void historyRoundTripsInBothProtocols() throws Exception {
        Message h = Message.history(List.of(chat(), chat().setId("id-2").setIv("iv")));
        for (Message.Codec codec : List.of(json, custom)) {
            Message back = codec.decode(codec.encode(h));
            assertThat(back.getType()).isEqualTo(MessageType.HISTORY);
            assertThat(back.getHistory()).hasSize(2);
            assertSame(h.getHistory().get(1), back.getHistory().get(1));
        }
    }

    @Test
    void emptyHistory() throws Exception {
        for (Message.Codec codec : List.of(json, custom))
            assertThat(codec.decode(codec.encode(Message.history(List.of()))).getHistory()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = { "not json", "[1,2]", "{\"type\":\"NOPE\"}", "{\"payload\":\"x\"}", "{\"type\":\"MESSAGE\",\"ts\":\"abc\"}" })
    void jsonRejectsMalformedFrames(String frame) {
        assertThatThrownBy(() -> json.decode(frame)).isInstanceOf(Message.ProtocolException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = { "CSP1|MESSAGE|x", "XXX1|MESSAGE|a|b|c|1||p", "CSP1|NOPE|a|b|c|1||p", "CSP1|MESSAGE|a|b|c|abc||p", "CSP1|MESSAGE|a|b|c|1||%zz" })
    void customRejectsMalformedFrames(String frame) {
        assertThatThrownBy(() -> custom.decode(frame)).isInstanceOf(Message.ProtocolException.class);
    }
}
