// peer.js - PeerJS wrapper. Signaling server runs on the laptop: npx peerjs --port 9000 --path /peerjs
const PEER_CFG = { host: location.hostname, port: 9000, path: '/peerjs', secure: location.protocol === 'https:' };
const P2P = { peer: null, conns: {}, onData: null, onStatus: () => {}, waiting: {} };

// PeerJS ids may not contain '.', so write the name as numbers
const peerId = name => 'csen503-' + [...name].map(c => c.charCodeAt(0)).join('-');
function p2pStart(username, onData, onStatus) {
  if (P2P.peer) return;                                   // start only once
  P2P.onData = onData; P2P.onStatus = onStatus;
  const p = P2P.peer = new Peer(peerId(username), PEER_CFG);
  p.on('open', () => onStatus('p2p ready'));
  p.on('connection', c => p2pWire(c));
  p.on('disconnected', () => { onStatus('p2p reconnecting…');
  setTimeout(() => { if (!p.destroyed) p.reconnect(); }, 5000); });
  p.on('error', e => {
    if (e.type === 'peer-unavailable') {                  // fail the pending send immediately
      for (const id in P2P.waiting) if (String(e.message).includes(id)) { P2P.waiting[id](new Error('user is offline')); delete P2P.waiting[id]; }
    } else onStatus('p2p error: ' + e.type);
  });
}
function p2pStop() { if (P2P.peer) P2P.peer.destroy(); P2P.peer = null; P2P.conns = {}; }

function p2pWire(conn) {
  conn.on('open', () => { P2P.conns[conn.peer] = conn; });
  conn.on('data', d => P2P.onData(d));
  conn.on('close', () => delete P2P.conns[conn.peer]);
}
function p2pSend(to, msg) {
  return new Promise((resolve, reject) => {
    if (!P2P.peer) return reject(new Error('P2P not started'));
    const id = peerId(to), c0 = P2P.conns[id];
    if (c0 && c0.open) { c0.send(msg); return resolve(); }
    const c = P2P.peer.connect(id, { reliable: true });
    if (!c) return reject(new Error('P2P server is not reachable'));
    p2pWire(c);
    P2P.waiting[id] = reject;
    c.on('open', () => { delete P2P.waiting[id]; c.send(msg); resolve(); });
    setTimeout(() => { if (!c.open) { delete P2P.waiting[id]; reject(new Error('peer unreachable')); } }, 5000);
  });
}
