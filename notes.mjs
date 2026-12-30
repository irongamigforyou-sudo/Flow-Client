// Signed and locked notes, exactly as the game makes them (shared/.../net: Relays, Schnorr, Box and Grants). Used by the admin
// website and by coins/collect.mjs.
export const RELAYS = ['wss://nos.lol', 'wss://relay.primal.net', 'wss://offchain.pub', 'wss://relay.snort.social', 'wss://purplerelay.com', 'wss://nostr.mom', 'wss://relay.nostr.net'];
export const LIVE = 21078, KEPT = 30078;
/** How many gifts one list keeps. */
export const MOST = 120;
const text = new TextEncoder(), words = new TextDecoder();
export const hex = b => [...b].map(x => x.toString(16).padStart(2, '0')).join('');
export const unhex = s => Uint8Array.from(s.match(/.{2}/g) || [], x => parseInt(x, 16));
const b64 = b => { let s = ''; for (const x of b) s += String.fromCharCode(x); return btoa(s); };
const unb64 = s => Uint8Array.from(atob(s), c => c.charCodeAt(0));
export const random = n => crypto.getRandomValues(new Uint8Array(n));
const join = (...parts) => { const out = new Uint8Array(parts.reduce((n, p) => n + p.length, 0)); let at = 0; for (const p of parts) { out.set(p, at); at += p.length; } return out; };
const sha = async (...parts) => new Uint8Array(await crypto.subtle.digest('SHA-256', join(...parts)));
export const shaText = async s => hex(await sha(text.encode(s)));

// ---- signing notes (BIP 340 on secp256k1) ----

const P = 2n ** 256n - 2n ** 32n - 977n, N = 0xFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFFEBAAEDCE6AF48A03BBFD25E8CD0364141n;
const G = [0x79BE667EF9DCBBAC55A06295CE870B07029BFCDB2DCE28D959F2815B16F81798n, 0x483ADA7726A3C4655DA4FBFC0E1108A8FD17B448A68554199C47D08FFB10D4B8n, 1n];
const mod = (a, m = P) => { const r = a % m; return r < 0n ? r + m : r; };
const power = (a, e) => { let r = 1n; for (a = mod(a); e; e >>= 1n) { if (e & 1n) r = r * a % P; a = a * a % P; } return r; };
const number = b => BigInt('0x' + (hex(b) || '0'));
const bytes = n => unhex(n.toString(16).padStart(64, '0'));
function twice([x, y, z]) {
  if (!z || !y) return [1n, 1n, 0n];
  const yy = y * y % P, s = 4n * x * yy % P, m = 3n * x * x % P, nx = mod(m * m - 2n * s);
  return [nx, mod(m * (s - nx) - 8n * yy * yy), 2n * y * z % P];
}
function plus(a, b) {
  if (!a[2]) return b;
  if (!b[2]) return a;
  const za = a[2] * a[2] % P, zb = b[2] * b[2] % P, u = a[0] * zb % P, h = mod(b[0] * za - u), s = a[1] * zb * b[2] % P, r = mod(b[1] * za * a[2] - s);
  if (!h) return r ? [1n, 1n, 0n] : twice(a);
  const hh = h * h % P, hhh = hh * h % P, v = u * hh % P, x = mod(r * r - hhh - 2n * v);
  return [x, mod(r * (v - x) - s * hhh), h * a[2] * b[2] % P];
}
function times(p, k) { let r = [1n, 1n, 0n]; for (; k; k >>= 1n) { if (k & 1n) r = plus(r, p); p = twice(p); } return r; }
function flat([x, y, z]) { const i = power(z, P - 2n), ii = i * i % P; return [x * ii % P, y * ii * i % P, 1n]; }
const tagged = async (tag, ...parts) => { const t = await sha(text.encode(tag)); return sha(t, t, ...parts); };
export const publicKey = secret => hex(bytes(flat(times(G, number(secret)))[0]));

async function sign(secret, hash) {
  let d = number(secret);
  const p = flat(times(G, d));
  if (p[1] & 1n) d = N - d;
  const pub = bytes(p[0]), mask = await tagged('BIP0340/aux', random(32)), t = bytes(d).map((x, i) => x ^ mask[i]);
  let k = mod(number(await tagged('BIP0340/nonce', t, pub, hash)), N);
  const r = flat(times(G, k));
  if (r[1] & 1n) k = N - k;
  const rx = bytes(r[0]), e = mod(number(await tagged('BIP0340/challenge', rx, pub, hash)), N);
  return hex(join(rx, bytes(mod(k + e * d, N))));
}
async function verify(pub, hash, sig) {
  const x = number(unhex(pub)), r = number(sig.slice(0, 32)), s = number(sig.slice(32));
  if (sig.length !== 64 || x >= P || r >= P || s >= N) return false;
  const yy = mod(x * x * x + 7n), y = power(yy, (P + 1n) / 4n);
  if (y * y % P !== yy) return false;
  const e = mod(number(await tagged('BIP0340/challenge', bytes(r), unhex(pub), hash)), N);
  const sum = plus(times(G, s), times([x, y & 1n ? y : P - y, 1n], e));
  if (!sum[2]) return false;
  const f = flat(sum);
  return !(f[1] & 1n) && f[0] === r;
}
const noteHash = n => sha(text.encode(JSON.stringify([0, n.pubkey, n.created_at, n.kind, n.tags, n.content])));
export async function genuine(n) {
  try { const h = await noteHash(n); return hex(h) === n.id && await verify(n.pubkey, h, unhex(n.sig)); } catch { return false; }
}

// ---- locking lists, the same way the game does ----

export async function lockKey(secret, purpose) {
  const base = await crypto.subtle.importKey('raw', text.encode(secret), 'HKDF', false, ['deriveKey']);
  return crypto.subtle.deriveKey({name: 'HKDF', hash: 'SHA-256', salt: new Uint8Array(32), info: text.encode(purpose)}, base, {name: 'AES-GCM', length: 256}, false, ['encrypt', 'decrypt']);
}
export async function seal(key, data, about) {
  const iv = random(12);
  return b64(join(iv, new Uint8Array(await crypto.subtle.encrypt({name: 'AES-GCM', iv, additionalData: text.encode(about)}, key, text.encode(data)))));
}
export async function unseal(key, data, about) {
  const all = unb64(data);
  return words.decode(await crypto.subtle.decrypt({name: 'AES-GCM', iv: all.slice(0, 12), additionalData: text.encode(about)}, key, all.slice(12)));
}
export const giftTag = uuid => shaText('Flow gifts for ' + uuid);
export const giftKey = uuid => lockKey(uuid, 'Flow gifts key');

export const giftList = async (uuid, pass, entries) => seal(await giftKey(uuid), JSON.stringify({to: uuid, pass, entries}), 'gifts');

/** A note signed with this secret, ready for the relays. */
export async function note(secret, time, kind, tags, content) {
  const n = {pubkey: publicKey(unhex(secret)), created_at: time, kind, tags, content}, h = await noteHash(n);
  return {id: hex(h), ...n, sig: await sign(unhex(secret), h)};
}

/** Adds to a list and drops the oldest when it gets too long. Who is an admin has to stay known. */
export function add(entries, entry) {
  entries.push(entry);
  while (entries.length > MOST) entries.splice(entries[0].what === 'admin' ? 1 : 0, 1);
}
