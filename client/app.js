// app.js - UI, WebSocket client (JSON or CSP1), outbox, resume, E2E keys, P2P mode.
const $ = id => document.getElementById(id);
const S = { user: null, token: null, ws: null, mode: 'server', proto: 'json', active: null, chats: {}, seen: new Set(),
  keys: {}, sentAt: {}, retry: 0, lastTs: 0, pending: null, outbox: new Map(), unread: {}, wsOnline: false, p2pStatus: 'p2p starting…' };

// id works on plain http too (randomUUID needs a secure context)
const newId = () => [...crypto.getRandomValues(new Uint8Array(16))].map(b => b.toString(16).padStart(2, '0')).join('');

// ---------- Codecs: JSON and CSP1|TYPE|id|from|to|ts|iv|payload (fields URI-escaped) ----------
const F = ['type', 'id', 'from', 'to', 'ts', 'iv', 'payload'];
function encode(m) {
  if (S.proto === 'json') return JSON.stringify(m);
  const p = typeof m.payload === 'object' ? JSON.stringify(m.payload) : m.payload;
  return 'CSP1|' + F.map(k => encodeURIComponent((k === 'payload' ? p : m[k]) ?? '')).join('|');
}
function decode(s) {
  if (S.proto === 'json') return JSON.parse(s);
  const a = s.split('|'); if (a[0] !== 'CSP1') throw new Error('bad frame');
  const m = {}; F.forEach((k, i) => m[k] = decodeURIComponent(a[i + 1] || ''));
  m.ts = Number(m.ts) || 0; if (!m.iv) delete m.iv;
  if (m.type === 'HISTORY') m.payload = m.payload ? m.payload.split('\n').map(decode) : [];
  return m;
}

// ---------- WebSocket ----------
function wsUrl() { return `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}${S.proto === 'csp1' ? '/ws/custom' : '/ws'}`; }
function connect() {
clearTimeout(S.timer); // only one reconnect loop
if (S.ws) { S.ws.onclose = null; S.ws.close(); }
  S.ws = new WebSocket(wsUrl());
  S.ws.onopen = () => {
    S.retry = 0; S.wsOnline = true; updateStatus();
    if (S.pending) { wsSend(S.pending); S.pending = null; }
    else if (S.user) { wsSend({ type: 'SYNC', from: S.user, ts: S.lastTs, payload: S.token }); flushOutbox(); }
  };
  S.ws.onmessage = e => handle(decode(e.data));
  S.ws.onclose = () => { S.wsOnline = false; updateStatus(); if (S.user || S.pending) S.timer = setTimeout(connect, Math.min(1000 * 2 ** S.retry++, 8000)); };
}
const wsOpen = () => S.ws && S.ws.readyState === 1;
const wsSend = o => wsOpen() && S.ws.send(encode(o));
const flushOutbox = () => S.outbox.forEach(m => { if (m.from === S.user) wsSend(m); }); // resend unconfirmed; server de-duplicates by id

function updateStatus() {
  const t = S.mode === 'p2p' ? S.p2pStatus : (S.wsOnline ? 'online' : 'offline');
  const b = $('status'); b.textContent = t; b.className = 'badge ' + (t === 'online' || t === 'p2p ready' ? 'online' : 'offline');
}

// ---------- Auth ----------
function showScreen(name) { $('auth').classList.toggle('hidden', name !== 'auth'); $('chat').classList.toggle('hidden', name !== 'chat'); }
function auth(type) {
  const u = $('username').value.trim(), p = $('password').value;
  if (!u || !p) return ($('authError').textContent = 'Enter username and password.');
  S.proto = $('proto').value; S.user = u; S.pending = { type, from: u, payload: p };
  if (wsOpen()) { S.ws.onclose = null; S.ws.close(); } connect();
}
$('btnLogin').onclick = () => auth('LOGIN');
$('btnRegister').onclick = () => auth('REGISTER');
function logout() {
clearTimeout(S.timer); S.loaded = false;
$('chatTitle').textContent = 'Select or open a chat'; $('latency').textContent = '';
 S.user = S.token = S.active = null; S.pending = null; S.chats = {}; S.seen = new Set(); S.keys = {}; S.outbox.clear(); S.unread = {}; S.lastTs = 0;
  if (S.ws) { S.ws.onclose = null; S.ws.close(); } S.wsOnline = false; p2pStop(); showScreen('auth');
}
$('btnLogout').onclick = logout;

// ---------- Incoming ----------
async function handle(m) {
  if (m.type === 'AUTH_OK') {
    S.token = m.token || m.payload; $('password').value = ''; $('authError').textContent = '';
    showScreen('chat'); $('me').textContent = S.user; flushOutbox();
    p2pStart(S.user, onP2P, t => { S.p2pStatus = t; updateStatus(); });
  } else if (m.type === 'AUTH_FAIL') {
    const waiting = new Map(S.outbox); logout(); S.outbox = waiting; // keep unsent messages
    $('authError').textContent = m.payload || 'Login failed';
  } else if (m.type === 'HISTORY') {
    for (const x of m.payload) await store(x, true);
    for (const x of S.outbox.values()) if (x.from === S.user && !S.seen.has(x.id)) { await store(x, false); S.chats[x.to].at(-1).pending = true; }
    if (!S.loaded) S.unread = {}; // old messages are not "unread" at login
    S.loaded = true; render();
  } else if (m.type === 'MESSAGE') {
    await store(m, true); render(); wsSend({ type: 'ACK', id: m.id, from: S.user, to: m.from });
  } else if (m.type === 'SERVER_ACK') {
    S.outbox.delete(m.id);
    for (const c of Object.values(S.chats)) c.forEach(x => { if (x.id === m.id) x.pending = false; }); render();
    } else if (m.type === 'SEND_FAIL') {
    S.outbox.delete(m.id);
    for (const c of Object.values(S.chats)) c.forEach(x => { if (x.id === m.id) { x.pending = false; x.text += ' (not sent: ' + m.payload + ')'; } }); render();
  } else if (m.type === 'ACK') {
    for (const c of Object.values(S.chats)) c.forEach(x => { if (x.id === m.id) x.pending = false; }); render();
    const t = S.sentAt[m.id];
    if (t) { $('latency').textContent = `Round-trip (${S.mode}): ${(performance.now() - t).toFixed(1)} ms`; delete S.sentAt[m.id]; }
  }
}
function onP2P(m) {
  if (m.type === 'ACK') return handle(m);
  store(m, false).then(render);
  p2pSend(m.from, { type: 'ACK', id: m.id, from: S.user, to: m.from }).catch(() => {});
}

async function tryDecrypt(it, other) {
  const k = S.keys[other];
  if (!k) { it.text = '🔒 encrypted (enter chat key)'; return; }
  try { it.text = await decryptText(k, it.iv, it.ct); it.locked = false; } catch { it.text = '🔒 wrong key?'; }
}
async function store(m, fromServer) {
  if (S.seen.has(m.id)) return;
  S.seen.add(m.id);
  if (fromServer) S.lastTs = Math.max(S.lastTs, m.ts || 0);       // server clock only
  const other = m.from === S.user ? m.to : m.from;
  const it = { id: m.id, mine: m.from === S.user, ts: m.ts, text: m.payload };
  if (m.iv) { it.iv = m.iv; it.ct = m.payload; await tryDecrypt(it, other); }   // keep ciphertext for later
  (S.chats[other] ||= []).push(it);
  if (!it.mine && other !== S.active) S.unread[other] = (S.unread[other] || 0) + 1;
}

// ---------- Sending ----------
$('composer').onsubmit = async e => {
  e.preventDefault();
  const text = $('text').value.trim(), to = S.active; if (!text || !to) return;
  $('text').value = ''; // clear first, so a second tap cannot send it twice
  const m = { type: 'MESSAGE', id: newId(), from: S.user, to, ts: Date.now(), payload: text };
  const item = { id: m.id, mine: true, text, ts: m.ts, pending: true };
  S.seen.add(m.id); (S.chats[to] ||= []).push(item);
  render();
  const key = S.keys[to];
  if (key) { const c = await encryptText(key, text); m.payload = c.ct; m.iv = c.iv; }
  S.sentAt[m.id] = performance.now();
  if (S.mode === 'p2p') {
  try { await p2pSend(to, m); }
  catch (err) { item.pending = false; item.text += ' (not sent: ' + err.message + ')'; render(); }
  } else { S.outbox.set(m.id, m); wsSend(m); } // kept until SERVER_ACK
};

// ---------- UI ----------
$('newChat').onsubmit = e => { e.preventDefault(); openChat($('peerName').value.trim()); $('peerName').value = ''; };
function openChat(name) {
  if (!name || name === S.user) return;
  S.chats[name] ||= []; S.active = name; S.unread[name] = 0; $('chatTitle').textContent = name;
  $('secret').value = ''; keyHint(); render();
}
function keyHint() {
  $('secret').disabled = !CAN_CRYPTO;
  $('secret').placeholder = CAN_CRYPTO ? 'Shared chat key (this chat only)' : 'Encryption needs HTTPS';
  $('keyState').textContent = !CAN_CRYPTO ? '⚠ Encryption unavailable on plain http' : (S.keys[S.active] ? '🔑 key set for this chat' : 'No key: messages are sent unencrypted');
}
$('secret').onchange = async () => {
  if (!S.active || !CAN_CRYPTO) return;
  const s = $('secret').value;
  S.keys[S.active] = s ? await deriveKey(s, S.user, S.active) : null;
  for (const it of S.chats[S.active]) if (it.iv) await tryDecrypt(it, S.active);   // re-decrypt old messages
  $('secret').value = ''; keyHint(); render();
};
$('mode').onchange = e => { S.mode = e.target.value; updateStatus(); };

function render() {
  const ct = $('contacts'); ct.innerHTML = '';
  for (const n of Object.keys(S.chats)) {
    const li = document.createElement('li'); li.textContent = n + (S.unread[n] ? ` (${S.unread[n]})` : '');
    if (n === S.active) li.className = 'active'; if (S.unread[n]) li.style.fontWeight = '700';
    li.onclick = () => openChat(n); ct.append(li);
  }
  const ul = $('messages'); ul.innerHTML = '';
  for (const m of S.chats[S.active] || []) { // arrival order: phone clocks may differ
    const li = document.createElement('li'); if (m.mine) li.className = 'mine';
    li.textContent = m.text;                                       // textContent: no HTML injection
    const t = document.createElement('small'); t.textContent = new Date(m.ts).toLocaleTimeString() + (m.pending ? ' ⏳' : ''); li.append(t);
    ul.append(li);
  }
  ul.scrollTop = ul.scrollHeight;
}
