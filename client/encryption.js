// encryption.js - symmetric AES-256-GCM using the Web Crypto API.
// NOTE: crypto.subtle only exists in secure contexts (https or localhost).
const enc = new TextEncoder(), dec = new TextDecoder();
const b64 = buf => btoa(String.fromCharCode(...new Uint8Array(buf)));
const unb64 = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));
