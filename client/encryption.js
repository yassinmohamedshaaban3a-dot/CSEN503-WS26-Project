// encryption.js - AES-256-GCM via Web Crypto. Needs a secure context (https or localhost).
const CAN_CRYPTO = !!(window.crypto && window.crypto.subtle);
const enc = new TextEncoder(), dec = new TextDecoder();
const b64 = buf => { let s = '', b = new Uint8Array(buf);
  for (let i = 0; i < b.length; i += 8192) s += String.fromCharCode.apply(null, b.subarray(i, i + 8192)); // chunked: no stack overflow
  return btoa(s); };
const unb64 = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));

async function deriveKey(secret, userA, userB) {
  if (!CAN_CRYPTO) throw new Error('Encryption needs HTTPS');
  const salt = enc.encode([userA, userB].sort().join('|'));
  const base = await crypto.subtle.importKey('raw', enc.encode(secret), 'PBKDF2', false, ['deriveKey']);
  return crypto.subtle.deriveKey({ name: 'PBKDF2', salt, iterations: 100000, hash: 'SHA-256' },
    base, { name: 'AES-GCM', length: 256 }, false, ['encrypt', 'decrypt']);
}
async function encryptText(key, text) {
  const iv = crypto.getRandomValues(new Uint8Array(12));
  const ct = await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, key, enc.encode(text));
  return { iv: b64(iv), ct: b64(ct) };
}
async function decryptText(key, iv, ct) {   // throws on wrong key / tampering
  return dec.decode(await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, key, unb64(ct)));
}

