// app.js - UI logic, WebSocket client, mode switching, history and reconnection.
// types: REGISTER, LOGIN, AUTH_OK, AUTH_FAIL, MESSAGE, HISTORY, ACK, SYNC
const WS_URL = `ws://${location.hostname}:8080/ws`;
const $ = id => document.getElementById(id);
const S = { user: null, ws: null, mode: 'server', active: null, chats: {}, seen: new Set(),
            keys: {}, sentAt: {}, retry: 0, lastTs: 0, pending: null };

// ---------- WebSocket with auto-reconnect ----------
function connect() {
  S.ws = new WebSocket(WS_URL);
  S.ws.onopen = () => {
    S.retry = 0; setStatus('online');
    if (S.pending) { wsSend(S.pending); S.pending = null; }
    else if (S.user) wsSend({ type: 'SYNC', from: S.user, ts: S.lastTs }); // fetch what we missed
  };
  S.ws.onmessage = e => handle(JSON.parse(e.data));
  S.ws.onclose = () => { setStatus('offline'); setTimeout(connect, Math.min(1000 * 2 ** S.retry++, 8000)); };
}
const wsSend = o => S.ws && S.ws.readyState === 1 && S.ws.send(JSON.stringify(o));

function setStatus(t) {
  const b = $('status'); b.textContent = t;
  b.className = 'badge ' + (t.startsWith('online') || t === 'p2p ready' ? 'online' : 'offline');
}
// ---------- Auth ----------
function auth(type) {
  const u = $('username').value.trim(), p = $('password').value;
  if (!u || !p) return ($('authError').textContent = 'Enter username and password.');
  S.user = u; S.pending = { type, from: u, payload: p };
  if (S.ws && S.ws.readyState === 1) { wsSend(S.pending); S.pending = null; } else connect();
}
$('btnLogin').onclick = () => auth('LOGIN');
$('btnRegister').onclick = () => auth('REGISTER');

// ---------- Incoming messages ----------
async function handle(m) {
  if (m.type === 'AUTH_OK') {
    $('auth').classList.add('hidden'); $('chat').classList.remove('hidden');
    $('me').textContent = S.user; p2pStart(S.user, onP2P, () => {});
  } else if (m.type === 'AUTH_FAIL') {
    $('authError').textContent = m.payload || 'Login failed.'; S.user = null;
  } else if (m.type === 'HISTORY') {
    for (const x of m.payload) await store(x);          // dedupe makes replays safe
    render();
  } else if (m.type === 'MESSAGE') {
    await store(m); render();
    wsSend({ type: 'ACK', id: m.id, from: S.user, to: m.from });
  } else if (m.type === 'ACK') {
    const t = S.sentAt[m.id];
    if (t) { $('latency').textContent = `Round-trip (${S.mode}): ${(performance.now() - t).toFixed(1)} ms`; delete S.sentAt[m.id]; }
  }
}

function onP2P(m) {
  if (m.type === 'ACK') return handle(m);
  store(m).then(render);
  p2pSend(m.from, { type: 'ACK', id: m.id, from: S.user, to: m.from });
}

// Decrypt (if possible), de-duplicate by id, file under the other party's chat.
async function store(m) {
  if (S.seen.has(m.id)) return;
  S.seen.add(m.id); S.lastTs = Math.max(S.lastTs, m.ts || 0);
  const other = m.from === S.user ? m.to : m.from;
  let text = m.payload;
  if (m.iv) {
    const k = S.keys[other];
    try { text = k ? await decryptText(k, m.iv, m.payload) : '🔒 encrypted (enter chat key)'; }
    catch { text = '🔒 could not decrypt (wrong key?)'; }
  }
  (S.chats[other] ||= []).push({ id: m.id, mine: m.from === S.user, text, ts: m.ts });
}

// ---------- Sending ----------
$('composer').onsubmit = async e => {
  e.preventDefault();
  const text = $('text').value.trim(); if (!text || !S.active) return;
  const m = { type: 'MESSAGE', id: crypto.randomUUID(), from: S.user, to: S.active, ts: Date.now(), payload: text };
  const key = S.keys[S.active];
  if (key) { const c = await encryptText(key, text); m.payload = c.ct; m.iv = c.iv; }   // server only sees ciphertext
  S.sentAt[m.id] = performance.now();
  try {
    if (S.mode === 'p2p') await p2pSend(S.active, m); else wsSend(m);
  } catch (err) { $('latency').textContent = 'Send failed: ' + err.message; return; }
  S.seen.add(m.id); S.lastTs = Math.max(S.lastTs, m.ts);
  (S.chats[S.active] ||= []).push({ id: m.id, mine: true, text, ts: m.ts });
  $('text').value = ''; render();
};

// ---------- UI ----------
$('newChat').onsubmit = e => { e.preventDefault(); openChat($('peerName').value.trim()); $('peerName').value = ''; };
function openChat(name) { if (!name) return; S.chats[name] ||= []; S.active = name; $('chatTitle').textContent = name; render(); }
$('secret').onchange = async () => {
  if (!S.active) return;
  const s = $('secret').value;
  S.keys[S.active] = s ? await deriveKey(s, S.user, S.active) : null;
};
$('mode').onchange = e => { S.mode = e.target.value; setStatus(S.mode === 'p2p' ? 'p2p ready' : (S.ws.readyState === 1 ? 'online' : 'offline')); };

function render() {
  $('contacts').innerHTML = '';
  for (const n of Object.keys(S.chats)) {
    const li = document.createElement('li'); li.textContent = n;
    if (n === S.active) li.className = 'active';
    li.onclick = () => openChat(n); $('contacts').append(li);
  }
  const ul = $('messages'); ul.innerHTML = '';
  for (const m of (S.chats[S.active] || []).sort((a, b) => a.ts - b.ts)) {
    const li = document.createElement('li'); if (m.mine) li.className = 'mine';
    li.textContent = m.text;                              // textContent, never innerHTML (prevents XSS)
    const t = document.createElement('small'); t.textContent = new Date(m.ts).toLocaleTimeString(); li.append(t);
    ul.append(li);
  }
  ul.scrollTop = ul.scrollHeight;
}
