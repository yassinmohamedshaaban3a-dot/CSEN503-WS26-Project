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

    /** After a reconnect: "send me what I missed". from = username, payload = token from AUTH_OK. */
    SYNC,

    /** A chat message. id, from, to and payload are set; iv is set when the payload is encrypted. */
    MESSAGE,

    /** "I received message id". The server passes it on to the sender of that message. */
    ACK,

    // ----- sent by the server only -----

    /** Login or registration worked. payload = session token. */
    AUTH_OK,

    /** Login, registration or sync was refused. payload = the reason. */
    AUTH_FAIL,

    /** The old messages of a user. The list is in Message.getHistory(). */
    HISTORY,

    /** "Message id is stored on the server". Sent back to the sender of that message. */
    SERVER_ACK,

    /** "Message id was not saved and will not be delivered". payload = the reason. */
    SEND_FAIL
}
