package com.messaging.protocol;

/**
 * The kinds of messages the client and the server send to each other.
 */
public enum MessageType {

    // ----- sent by the client -----

    /** Create an account. from = username, payload = password. */
    REGISTER,

    /** Log in. from = username, payload = password. */
    LOGIN,

    /** After a reconnect: "send me what I missed". from = username. */
    SYNC,

    /** A chat message. id, from, to and payload are set; iv is set when the payload is encrypted. */
    MESSAGE,

    /** "I received message id". The server passes it on to the sender of that message. */
    ACK
}
