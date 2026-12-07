package com.messaging.protocol;

/**
 * Every kind of frame exchanged between the browser client (client/app.js) and the server.
 *
 * <pre>
 * Client -> Server
 *   REGISTER   from, payload=password            create account, then log in
 *   LOGIN      from, payload=password            log in
 *   SYNC       from, ts, payload=session token   resume after reconnect, ask for missed messages
 *   MESSAGE    id, from, to, ts, payload, iv?    chat message (payload is ciphertext when iv is set)
 *   ACK        id, from, to                      "I received message id" (receiver -> original sender)
 *
 * Server -> Client
 *   AUTH_OK    payload=session token             login / register / SYNC accepted
 *   AUTH_FAIL  payload=reason                    login / register / SYNC refused
 *   HISTORY    payload=list of MESSAGE           full history after AUTH_OK, missed messages after SYNC
 *   SERVER_ACK id, ts                            "message id is stored" (ts = server time)
 *   MESSAGE    (forwarded, ts = server time)
 *   ACK        (forwarded to the original sender)
 * </pre>
 */
public enum MessageType {
    REGISTER, LOGIN, AUTH_OK, AUTH_FAIL, SYNC, MESSAGE, SERVER_ACK, ACK, HISTORY
}
