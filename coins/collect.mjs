// Hands out coins that were paid for on Tebex. GitHub runs this every few minutes (.github/workflows/coins.yml), so nothing of
// Flow's has to stay on. It asks Tebex which orders were paid, adds the coins to the player's signed gift list on the public
// relays, and only then tells Tebex that the order is done.
//
// Two secrets are needed: TEBEX_SECRET from Tebex, and FLOW_SALES_KEY from the Admin page in the owner's game. Neither is ever printed.
import {createHash} from 'node:crypto';
import {RELAYS, KEPT, unhex, publicKey, genuine, unseal, giftTag, giftKey, giftList, note, add} from './notes.mjs';

const API = process.env.TEBEX_API || 'https://plugin.tebex.io';
const relays = process.env.FLOW_RELAYS ? process.env.FLOW_RELAYS.split(',') : RELAYS;
/** How many relays have to answer. */
const enough = Math.min(2, relays.length);
const COMMAND = /^flowcoins \S+ (-?\d{1,6})$/;

const secret = (process.env.TEBEX_SECRET || '').trim(), key = (process.env.FLOW_SALES_KEY || '').trim();
if (!secret || !key) {
  console.log('Selling coins is not set up yet: TEBEX_SECRET or FLOW_SALES_KEY is missing.');
  process.exit(0);
}
if (!/^[\x21-\x7e]+$/.test(secret)) {
  // Asking Tebex with it would fail with a message that shows it.
  console.error('TEBEX_SECRET has a space, a line break or a strange letter in it. Copy it again.');
  process.exit(1);
}
let sales, me;
try {
  sales = JSON.parse(key);
  if (!/^[0-9a-f]{64}$/.test(sales.secret)) throw new Error();
  me = publicKey(unhex(sales.secret));
  const pass = JSON.parse(sales.pass.body);
  // Games ignore a key without its own pass, so the coins would never arrive. A key that can do more than coins doesn't belong here.
  if (pass.key !== me || pass.only !== 'coins' || !sales.pass.proof) throw new Error();
} catch {
  // Without the details, which could show the key.
  console.error('FLOW_SALES_KEY is not a key from the Admin page in the game.');
  process.exit(1);
}

// Keys that became known to somebody else (Grants.java has the same list). These are the public halves.
if (["79354a0ffe41c8b6a48de8753e565ab343503e8d60fc6327abb8b94d5168d2b6"].includes(me)) {
  console.error("FLOW_SALES_KEY is blocked because it was shown to somebody. Make a new one on the Admin page in the game.");
  process.exit(1);
}

async function tebex(method, path, body) {
  const r = await fetch(API + path, {method, headers: {'X-Tebex-Secret': secret, 'Content-Type': 'application/json'}, body: body && JSON.stringify(body), signal: AbortSignal.timeout(20000)});
  if (!r.ok) throw new Error('Tebex answered ' + r.status);
  const t = await r.text();
  return t ? JSON.parse(t) : {};
}

/** One relay that sends rubbish must not stop the others. */
function read(data) {
  try { const m = JSON.parse(data); return Array.isArray(m) ? m : []; } catch { return []; }
}

/** Talks to every relay at once and gives up on the slow ones. */
function each(work, seconds) {
  return Promise.all(relays.map(url => new Promise(done => {
    const ws = new WebSocket(url), end = result => { clearTimeout(timer); try { ws.close(); } catch { /* gone */ } done(result); };
    const timer = setTimeout(() => end(null), seconds * 1000);
    ws.onerror = () => end(null);
    work(ws, end);
  })));
}

/** What this key left for a player, from all relays together: one that was away may have an older list. Null when too few answered, which is not the same as an empty list. */
async function current(uuid) {
  const tag = await giftTag(uuid), notes = [];
  const answers = await each((ws, end) => {
    ws.onopen = () => ws.send(JSON.stringify(['REQ', 'list', {kinds: [KEPT], authors: [me], '#d': [tag]}]));
    ws.onmessage = e => {
      const m = read(e.data);
      if (m[0] === 'EVENT') notes.push(m[2]);
      if (m[0] === 'EOSE') end(true);
      if (m[0] === 'CLOSED') end(null);
    };
  }, 10);
  if (answers.filter(Boolean).length < enough) return null;
  const all = new Map();
  let time = 0;
  for (const n of notes) {
    if (n?.pubkey !== me || !await genuine(n)) continue;
    try {
      for (const e of JSON.parse(await unseal(await giftKey(uuid), n.content, 'gifts')).entries) all.set(e.id, e);
      time = Math.max(time, n.created_at);
    } catch { /* not a list */ }
  }
  const entries = [...all.values()].sort((a, b) => a.time - b.time);
  return {entries, time};
}

/** True once enough relays have it. */
async function publish(uuid, entries, after) {
  const time = Math.max(Math.floor(Date.now() / 1000), after + 1);
  const n = await note(sales.secret, time, KEPT, [['d', await giftTag(uuid)]], await giftList(uuid, sales.pass, entries));
  const answers = await each((ws, end) => {
    ws.onopen = () => ws.send(JSON.stringify(['EVENT', n]));
    ws.onmessage = e => { const m = read(e.data); if (m[0] === 'OK' && m[1] === n.id) end(m[2]); };
  }, 15);
  return answers.filter(Boolean).length >= enough;
}

const queue = await tebex('GET', '/queue'), commands = [];
if (queue.meta?.execute_offline) for (const c of (await tebex('GET', '/queue/offline-commands')).commands) commands.push([c, c.player]);
// Coins don't need anybody to be on a server, whatever the package says.
for (const p of queue.players || []) for (const c of (await tebex('GET', '/queue/online-commands/' + Number(p.id))).commands) commands.push([c, p]);

const orders = new Map();
let failed = false;
for (const [c, player] of commands) {
  const amount = COMMAND.exec(String(c.command).trim()), id = String(player?.uuid || '').replaceAll('-', '').toLowerCase();
  if (!amount || !/^[0-9a-f]{32}$/.test(id)) {
    console.error('Left Tebex command ' + Number(c.id) + ' alone: it is not about coins, or the player has no Minecraft account.');
    failed = true;
    continue;
  }
  const uuid = id.replace(/^(.{8})(.{4})(.{4})(.{4})(.{12})$/, '$1-$2-$3-$4-$5');
  if (!orders.has(uuid)) orders.set(uuid, []);
  // The same order always gets the same ID, so a second try after a crash can't pay it out twice.
  orders.get(uuid).push({command: Number(c.id), entry: {id: createHash('sha256').update('Flow order ' + Number(c.id)).digest('hex').slice(0, 24), time: Date.now(), what: 'coins', value: amount[1]}});
}

for (const [uuid, list] of orders) {
  const had = await current(uuid);
  if (had) for (const o of list) if (!had.entries.some(e => e.id === o.entry.id)) add(had.entries, o.entry);
  if (!had || !await publish(uuid, had.entries, had.time)) {
    console.error('The relays did not take an order. It stays at Tebex for the next run.');
    failed = true;
    continue;
  }
  await tebex('DELETE', '/queue', {ids: list.map(o => o.command)});
}
console.log(commands.length ? 'Handled ' + commands.length + ' command(s).' : 'Nothing new.');
process.exit(failed ? 1 : 0);
