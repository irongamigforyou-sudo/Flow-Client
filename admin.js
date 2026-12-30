// Flow's admin website. It has no server and no password: this browser makes a key of its own, and the owner's game signs a pass
// for it. Players' games only believe a key with such a pass, so the page is of no use to anybody else.
import {RELAYS, LIVE, KEPT, hex, unhex, random, shaText, publicKey, genuine, lockKey, unseal, giftTag, giftKey, giftList, note, add} from './notes.mjs';

const $ = id => document.getElementById(id);

// ---- the relays ----

const lines = [], asked = new Map(), sent = new Map();
function connect() {
  for (const url of RELAYS) {
    const line = {socket: null, wait: 2000};
    const open = () => {
      const ws = new WebSocket(url);
      ws.onopen = () => { line.socket = ws; line.wait = 2000; for (const [id, a] of asked) ws.send(JSON.stringify(['REQ', id, a.filter])); };
      ws.onclose = () => { line.socket = null; setTimeout(open, line.wait); line.wait = Math.min(60000, line.wait * 2); };
      ws.onmessage = async e => {
        let m;
        try { m = JSON.parse(e.data); } catch { return; }
        if (m[0] === 'EVENT' && asked.has(m[1]) && await genuine(m[2])) asked.get(m[1])?.each(m[2]);
        if (m[0] === 'OK' && m[2]) sent.get(m[1])?.();
      };
    };
    lines.push(line);
    open();
  }
}
const shout = m => { for (const l of lines) if (l.socket?.readyState === 1) l.socket.send(JSON.stringify(m)); };
function listen(filter, each) {
  const id = hex(random(8));
  asked.set(id, {filter, each});
  shout(['REQ', id, filter]);
  return () => { asked.delete(id); shout(['CLOSE', id]); };
}
let lastTime = 0;
/** Resolves once a relay has it. Newer notes always get a later second, because a relay only keeps the newest list. */
async function send(kind, tags, content) {
  lastTime = Math.max(Math.floor(Date.now() / 1000), lastTime + 1);
  const n = await note(me.secret, lastTime, kind, tags, content);
  return new Promise((done, fail) => {
    const tries = [0, 3000, 8000].map(t => setTimeout(() => shout(['EVENT', n]), t));
    const end = f => { sent.delete(n.id); tries.forEach(clearTimeout); clearTimeout(late); f(); };
    const late = setTimeout(() => end(() => fail(new Error('No relay answered'))), 15000);
    sent.set(n.id, () => end(done));
  });
}

// ---- what this browser remembers ----

const STORE = 'flow-admin';
let me = null, saved = {players: {}};
function load() {
  try {
    const s = JSON.parse(localStorage.getItem(STORE));
    if (s?.secret && s.pass && s.keys && s.players) {
      saved = s;
      me = {secret: s.secret, pub: publicKey(unhex(s.secret))};
    }
  } catch { /* starts locked */ }
}
const save = () => localStorage.setItem(STORE, JSON.stringify(saved));

function toast(s) {
  $('toast').textContent = s;
  $('toast').hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => { $('toast').hidden = true; }, 5000);
}
function show(id) { for (const s of ['locked', 'again', 'waiting', 'open']) $(s).hidden = s !== id; }

// ---- unlocking ----

/** Whether a pass is meant for this key. Who signed it is up to the players' games. */
function passFor(pass, key) {
  try { return JSON.parse(pass.body).key === key; } catch { return false; }
}

async function unlock(code) {
  show('waiting');
  const secret = random(32);
  me = {secret: hex(secret), pub: publicKey(secret)};
  // A second key, for the job that hands out bought coins. Its pass is good for coins and nothing else.
  const sales = hex(random(32));
  const proof = await shaText('Flow admin browser ' + code + ' ' + me.pub) + ' ' + publicKey(unhex(sales)), tag = await shaText('Flow admin website ' + code);
  const key = await lockKey(code, 'Flow admin website');
  let done = false;
  const stop = listen({kinds: [LIVE], '#d': [await shaText('Flow admin answer ' + code)], since: Math.floor(Date.now() / 1000) - 60}, async n => {
    let a;
    try { a = JSON.parse(await unseal(key, n.content, me.pub)); } catch { return; }
    if (done || !passFor(a.pass, me.pub) || !passFor(a.sales, publicKey(unhex(sales))) || !Array.isArray(a.keys) || !a.keys.every(k => /^[0-9a-f]{64}$/.test(k))) return;
    done = true;
    stop();
    // The lists stay, so what was given with the last key is still shown.
    saved = {secret: me.secret, pass: a.pass, name: a.name, keys: a.keys, players: saved.players, sales: {secret: sales, pass: a.sales}};
    save();
    start();
    toast('Unlocked for ' + a.name);
  });
  for (let i = 0; i < 40 && !done; i++) {
    send(LIVE, [['d', tag]], proof).catch(() => { });
    await new Promise(r => setTimeout(r, 2500));
  }
  if (!done) {
    stop();
    $('wait').textContent = 'Your game didn\'t answer. Keep it running and online, then click "Open the admin website" there again.';
  }
}

// ---- players ----

let now = null, taking = false, items = [], stopWatching = () => { };

async function find(name) {
  if (!/^\w{1,16}$/.test(name)) { $('note').textContent = 'Type a Minecraft name.'; return; }
  $('note').textContent = 'Looking...';
  try {
    const r = await fetch('https://playerdb.co/api/player/minecraft/' + encodeURIComponent(name), {credentials: 'omit'});
    const p = (await r.json()).data?.player;
    if (!p?.id || !/^[0-9a-f-]{36}$/.test(p.id) || !/^\w{1,16}$/.test(p.username)) { $('note').textContent = 'No Minecraft account has that name.'; return; }
    $('note').textContent = '';
    choose(p.id, p.username);
  } catch { $('note').textContent = 'The name search didn\'t answer. Try again in a moment.'; }
}

function player(uuid) { return saved.players[uuid] ??= {name: '', given: []}; }

async function choose(uuid, name) {
  now = uuid;
  const p = player(uuid);
  p.name = name;
  p.used = Date.now();
  save();
  draw();
  $('state').textContent = 'Checking...';
  stopWatching();
  const key = await giftKey(uuid), tag = await giftTag(uuid);
  if (now !== uuid) return;
  // Lists from the owner's game and the owner's other browsers count too. The newest word wins.
  let theirs = null;
  const say = () => {
    const mine = p.given.findLast(e => e.what === 'admin'), newest = theirs && (!mine || theirs.time > mine.time) ? theirs : mine;
    if (now === uuid) $('state').textContent = newest?.value === 'yes' ? 'Admin' : 'Not an admin';
  };
  stopWatching = listen({kinds: [KEPT], '#d': [tag], authors: [...new Set([...saved.keys, me.pub])]}, async n => {
    if (!saved.keys.includes(n.pubkey) && n.pubkey !== me.pub) return;
    try {
      const o = JSON.parse(await unseal(key, n.content, 'gifts'));
      if (o.to !== uuid) return;
      for (const e of o.entries) if (e.what === 'admin' && (!theirs || e.time > theirs.time)) theirs = e;
      say();
    } catch { /* not a list */ }
  });
  setTimeout(say, 2500);
}

const queue = {};
/** Adds to a player's list and sends the whole list. Clicks that follow quickly go out one after another. */
function give(what, value, say) {
  const uuid = now, p = player(uuid);
  const time = Math.max(Date.now(), (p.given.at(-1)?.time || 0) + 1);
  if (what === 'admin') p.given = p.given.filter(e => e.what !== 'admin');
  add(p.given, {id: hex(random(12)), time, what, value});
  p.used = Date.now();
  save();
  draw();
  toast('Sending...');
  queue[uuid] = (queue[uuid] || Promise.resolve()).then(async () => {
    await send(KEPT, [['d', await giftTag(uuid)]], await giftList(uuid, saved.pass, p.given));
    toast(say);
  }).catch(() => toast('That didn\'t go out yet. It goes along with the next thing you do for ' + p.name + '.'));
}

function button(label, act) { const b = document.createElement('button'); b.type = 'button'; b.textContent = label; b.onclick = act; return b; }

function draw() {
  const known = Object.entries(saved.players).filter(([, p]) => p.name).sort((a, b) => (b[1].used || 0) - (a[1].used || 0)).slice(0, 12);
  $('recent').hidden = !known.length;
  $('recent').replaceChildren(...known.map(([uuid, p]) => { const b = button(p.name, () => choose(uuid, p.name)); b.setAttribute('aria-pressed', uuid === now); return b; }));
  $('player').hidden = !now;
  if (!now) return;
  const p = player(now);
  $('called').textContent = p.name;
  const about = e => e.what === 'coins' ? (e.value[0] === '-' ? 'Took ' + e.value.slice(1) : 'Gave ' + e.value) + ' coins'
    : e.what === 'admin' ? (e.value === 'yes' ? 'Made admin' : 'Took admin away')
    : (e.what === 'give' ? 'Gave ' : 'Took ') + (items.find(i => i[0] === e.value)?.[1] || e.value);
  const lists = p.given.slice(-20).reverse().map(e => about(e) + ', ' + new Date(e.time).toLocaleString());
  $('log').replaceChildren(...(lists.length ? lists : ['Nothing yet.']).map(s => { const li = document.createElement('li'); li.textContent = s; return li; }));
}

function drawItems() {
  $('mode-give').setAttribute('aria-pressed', !taking);
  $('mode-take').setAttribute('aria-pressed', taking);
  $('all').textContent = taking ? 'Take everything' : 'Give everything';
  const q = $('q').value.toLowerCase();
  $('items').replaceChildren(...items.filter(i => (i[1] + ' ' + i[2]).toLowerCase().includes(q)).map(([id, name, type, x, y]) => {
    const li = document.createElement('li'), pic = document.createElement('div'), h = document.createElement('h3'), kind = document.createElement('p');
    pic.className = 'pic';
    pic.style.setProperty('--at', x + '% ' + y + '%');
    h.textContent = name;
    kind.textContent = type;
    li.append(pic, h, kind, button(taking ? 'Take' : 'Give', () => give(taking ? 'take' : 'give', id, (taking ? 'Took ' + name + ' from ' : 'Gave ' + name + ' to ') + player(now).name)));
    return li;
  }));
}

function coins(sign) {
  const n = Number($('amount').value);
  if (!Number.isInteger(n) || n < 1 || n > 1000000) { toast('Type a whole number up to 1,000,000.'); return; }
  give('coins', String(sign * n), (sign > 0 ? 'Gave ' + n + ' coins to ' : 'Took ' + n + ' coins from ') + player(now).name);
}

function role(on) {
  const p = player(now);
  if (p.name === saved.name) { toast('That\'s you. The owner is always an admin.'); return; }
  give('admin', on ? 'yes' : 'no', on ? p.name + ' is an admin now' : p.name + ' isn\'t an admin anymore');
  $('state').textContent = on ? 'Admin' : 'Not an admin';
}

async function start() {
  show('open');
  $('who').textContent = saved.name;
  $('out').hidden = false;
  draw();
  if (!items.length) {
    try { items = await (await fetch('items.json')).json(); } catch { toast('The cosmetics didn\'t load. Reload the page.'); }
    drawItems();
    draw();
  }
}

$('find').onsubmit = e => { e.preventDefault(); find($('name').value.trim()); };
$('make').onclick = () => role(true);
$('unmake').onclick = () => role(false);
$('give').onclick = () => coins(1);
$('take').onclick = () => coins(-1);
$('mode-give').onclick = () => { taking = false; drawItems(); };
$('mode-take').onclick = () => { taking = true; drawItems(); };
$('all').onclick = () => give(taking ? 'take' : 'give', 'everything', (taking ? 'Took everything from ' : 'Gave everything to ') + player(now).name);
$('q').oninput = drawItems;
$('sales').onclick = async () => {
  try { await navigator.clipboard.writeText(JSON.stringify(saved.sales)); toast('Copied. Paste it only into the secret on GitHub.'); } catch { toast('Chrome didn\'t let the page copy. Click the page and try again.'); }
};
$('out').onclick = () => { localStorage.removeItem(STORE); location.replace(location.pathname); };

if (window.top === window.self) {
  const code = location.hash.slice(1);
  // The code is good once, so it doesn't stay in the address bar or the history.
  if (code) history.replaceState(null, '', location.pathname);
  load();
  connect();
  const good = /^[0-9a-f]{32}$/.test(code);
  // Anybody can make a link that looks like the game's, so it never replaces a working pass by itself.
  if (good && me) {
    show('again');
    $('yes').onclick = () => unlock(code);
    $('no').onclick = start;
  } else if (good) unlock(code);
  else if (me) start();
  else show('locked');
}
