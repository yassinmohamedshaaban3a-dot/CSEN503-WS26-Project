# CSEN503 Real-Time Messaging System

A laptop runs the server and phones on the same Wi-Fi chat through a web page in their browser.
Built with Java 21, Spring Boot (WebSocket), SQLite and plain JavaScript.

## Running the demo

- Laptop and phones on the same Wi-Fi; allow ports **8080** and **9000** through the firewall.
- From the project root: `mvn spring-boot:run` (server) and, for P2P, `npx -p peer peerjs --port 9000 --path /peerjs` (needs Node.js; the first run needs internet).
- On each phone open `http://<laptop-ip>:8080` (find the IP with `ipconfig`).
- Tests: `mvn test`. Live server numbers: `http://<laptop-ip>:8080/stats`.

## Design by network layer

| Layer | Decision |
|---|---|
| Link | Wi-Fi (802.11): every device joins the same access point or hotspot |
| Network | IPv4 local addresses; the server listens on `0.0.0.0` so other devices can reach it |
| Transport | **TCP** (under HTTP and WebSocket) for client-server; **UDP** (under WebRTC) for P2P |
| Application | HTTP loads the page, then WebSocket carries **JSON** or **CSP/1** messages |

- **Why TCP:** bytes arrive complete and in order, which chat needs.
- **Why WebSocket:** browsers support it, the connection stays open, and the server can push messages.
- **Sockets:** Tomcat (inside Spring Boot) accepts the connections; `Server.java` handles connect, frame and disconnect.
- **Many clients:** Tomcat's thread pool serves them; shared data uses `ConcurrentHashMap`, `synchronized` and `AtomicLong`.

## Application-layer protocols

The login screen chooses the protocol. Both carry the same fields, so users of either one can chat.

**JSON** (`/ws`): one object per WebSocket frame, unused fields left out.
```
{"type":"MESSAGE","id":"a1b2","from":"alice","to":"bob","ts":1733600000000,"payload":"hello"}
```

**CSP/1** (`/ws/custom`): "Chat Simple Protocol", designed by us. Fields have fixed positions.
```
CSP1|TYPE|id|from|to|ts|iv|payload
CSP1|MESSAGE|a1b2|alice|bob|1733600000000||hello
```

- Every CSP/1 field is percent-encoded, so `|` or a new line typed by a user cannot break a frame.
- In CSP/1 the old messages of `HISTORY` are frames separated by new lines, inside the payload.

Message types:

- **Client:** `REGISTER`, `LOGIN`, `SYNC` (reconnect, with the login token), `MESSAGE`, `ACK` ("I received it").
- **Server:** `AUTH_OK` (with the token), `AUTH_FAIL`, `HISTORY`, `SERVER_ACK` ("saved"), `SEND_FAIL` ("not saved").

## Reliability

- **No loss:** the server saves a message *before* sending `SERVER_ACK`; the client resends unconfirmed messages when it reconnects.
- **No duplication:** every message has a unique id; the database stores an id once and the client skips ids it already shows.
- **Offline users:** after login or reconnect the server sends the history, so missed messages appear without a refresh.
- **Closed sockets:** only that connection is removed; a failed send does not affect the others.
- **Bad or large frames:** a bad frame is ignored; frames up to 128 KB are accepted.
- **Slow phones:** if a send is stuck for 10 s, or more than 512 KB is waiting, the server stops sending to that phone.

## Server statistics

`/stats` shows live connections, total frames and bytes in and out, their rates per second since the last refresh, stored and duplicate messages, and bad frames.

## Additional feature 1: registration and database

- SQLite file `database/messaging.db` with two tables, `users` and `messages`.
- A username is 1 to 32 letters, digits, `_`, `.` or `-`.
- Passwords are at least 4 characters and are stored as salted PBKDF2-HMAC-SHA256 hashes, never as plain text.
- Full history is available from any device after logging in.
- `SYNC` needs the random token given at login, so nobody can ask for another user's messages.
- More detail: [database/README.md](database/README.md).

## Additional feature 2: peer-to-peer mode

- Uses a WebRTC data channel through the PeerJS library, in reliable mode.
- The signaling server only introduces the two phones; the messages then go directly between them.
- P2P messages do not pass through our server, so they are not saved in the database.

| | Client-server | P2P |
|---|---|---|
| Path | phone, laptop, phone | phone, phone |
| Transport | TCP | UDP |
| Offline receiver | gets it later | send fails |
| Saved history | yes | no |

## Performance evaluation

### 1. Protocol comparison: frame size in bytes

Measured with the server's own encoders (`from` = alice, `to` = bob, 32-character id).

| Message text | JSON | CSP/1 | CSP/1 compared with JSON |
|---|---|---|---|
| `hello` | 121 | 76 | 37% smaller |
| 32-character English sentence | 148 | 117 | 21% smaller |
| 100 characters, no spaces | 216 | 171 | 21% smaller |
| Short Arabic greeting | 142 | 149 | 5% larger |

- CSP/1 is smaller because it does not repeat field names.
- Percent-encoding makes each space 3 bytes and each Arabic letter 6 bytes, so CSP/1 loses for Arabic text.

### 2. Latency: client-server against P2P

Method: send 10 messages in each mode between two phones and average the "Round-trip" time shown under the message box.

| Mode | Average round-trip (ms) |
|---|---|
| Client-server | 193 |
| P2P | 34 |

- Both were measured near the access point. Eight P2P values were 8 to 13 ms; the other two (113 and 140 ms) raise the average.
- P2P was faster because its messages do not go through the server.

### 3. Network conditions: distance from the access point

Method: same test in client-server mode, with the phones near the access point and then far from it.

| Distance | Average round-trip (ms) |
|---|---|
| Near (about 1 m) | 193 |
| Far (another room) | 78 |

- Far was not slower than near in this test, so another room was not enough to add delay. Single values varied a lot (32 to 354 ms), so other Wi-Fi conditions mattered more than distance.

## Known limitations

- Traffic is plain `http`/`ws`, so it is not encrypted on the network.
- Login tokens are kept in memory: after a server restart users must log in again.
- Messages still waiting to be sent are kept by the open page only: they are lost if the page is refreshed or closed, or on logout.

## Code layout (`src/main/java/com/messaging/`)

| File or folder | Job |
|---|---|
| `Server.java`, `config/` | connection events, WebSocket addresses |
| `protocol/` | the message object, JSON and CSP/1 |
| `messaging/ClientManager.java` | open connections and their users |
| `messaging/MessageRouter.java` | what to do with each message |
| `messaging/DeliveryManager.java` | save messages, load history |
| `statistics/`, `database/` | `/stats` counters; accounts and messages |

The web page is in `client/` and the tests in `src/test/`.
