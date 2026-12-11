# CSEN503 Real-Time Messaging System

A laptop runs the server and phones on the same Wi-Fi use the browser client.

## Running the demo

1. Put the laptop and all phones on the same Wi-Fi (a phone hotspot works).
2. Find the laptop's IPv4 address with `ipconfig`.
3. Start the server from the project root (so the `client/` folder is found):

   ```
   mvn spring-boot:run
   ```

4. On each phone, open `http://<laptop-ip>:8080`.
5. Allow ports 8080 and 9000 through the laptop's firewall.

## Peer-to-peer mode (PeerJS signaling server)

P2P chat uses WebRTC through the PeerJS library. Before the demo, start the
P2P signaling server on the laptop (port 9000 must be reachable, so check the
firewall):

```
npx peerjs --port 9000 --path /peerjs
```

The signaling server only introduces two phones to each other. After that they
exchange messages directly, without going through the Spring server.
