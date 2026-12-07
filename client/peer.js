// peer.js - PeerJS wrapper for direct browser-to-browser messaging.
// Uses the default PeerJS cloud server for signaling only; messages go peer-to-peer.
const P2P = { peer: null, conns: {}, onData: null, onStatus: null };

function p2pStart(username, onData, onStatus) {
  P2P.onData = onData; P2P.onStatus = onStatus;
  P2P.peer = new Peer('csen503-' + username);          // prefix avoids ID clashes on the public server
  P2P.peer.on('open', () => onStatus('p2p ready'));
  P2P.peer.on('connection', c => p2pWire(c));          // incoming connection
  P2P.peer.on('error', e => onStatus('p2p error: ' + e.type));
}

function p2pWire(conn) {
  conn.on('open', () => { P2P.conns[conn.peer] = conn; });
  conn.on('data', d => P2P.onData(d));
  conn.on('close', () => delete P2P.conns[conn.peer]);
}

function p2pSend(to, msg) {
  return new Promise((resolve, reject) => {
    const id = 'csen503-' + to;
    let c = P2P.conns[id];
    if (c && c.open) { c.send(msg); return resolve(); }
    c = P2P.peer.connect(id, { reliable: true });
    p2pWire(c);
    c.on('open', () => { c.send(msg); resolve(); });
    setTimeout(() => reject(new Error('peer unreachable')), 5000);
  });
}
