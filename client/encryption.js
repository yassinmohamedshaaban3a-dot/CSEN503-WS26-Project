// encryption.js - symmetric AES-256-GCM using the Web Crypto API.
// NOTE: crypto.subtle only exists in secure contexts (https or localhost).
const enc = new TextEncoder(), dec = new TextDecoder();
const b64 = buf => btoa(String.fromCharCode(...new Uint8Array(buf)));
const unb64 = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));

// Key = PBKDF2(shared chat key, salt = sorted usernames). Both sides derive the same key.
async function deriveKey(secret, userA, userB) {
  const salt = enc.encode([userA, userB].sort().join('|'));
  const base = await crypto.subtle.importKey('raw', enc.encode(secret), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt, iterations: 100000, hash: 'SHA-256' },
    base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}

// Returns {iv, ct} as base64 strings; a fresh random 12-byte IV per message.
async function encryptText(key, text) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode(text));
  return { iv: b64(iv), ct: b64(ct) };
}

// Throws if the key is wrong or data was tampered with (GCM authentication).
async function decryptText(key, iv, ct) {
  const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, key, unb64(ct));
  return dec.decode(pt);
}
