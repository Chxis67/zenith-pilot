'use strict';

const $ = id => document.getElementById(id);
const digits = new Intl.NumberFormat('en-US');
const number = n => digits.format(Math.round(n)).replaceAll(',', '\u00a0');
let bag, map, state = null, gap = 0, ownGap = 20, findsKey = '', card = null, asking = 0, following = true, first = true;

// Talking to the plugin

class LoggedOut extends Error {}

async function ask(path, body) {
  const options = body ? {method: 'POST', headers: {'Content-Type': 'application/json', 'X-Zenith-Pilot': '1'}, body: JSON.stringify(body)} : {};
  const answer = await fetch(path, options);
  const out = await answer.json();
  if (answer.status === 401 && path !== '/api/login') {
    showLogin();
    throw new LoggedOut();
  }
  if (!answer.ok && !('ok' in out)) throw new Error('The server answered ' + answer.status);
  return out;
}

async function order(body) {
  try {
    const answer = await ask('/api/do', body);
    toast(answer.text || (answer.ok ? 'Done.' : 'That didn\u2019t work.'), !answer.ok);
    if (answer.ok) {
      loadState();
      setTimeout(loadPlan, 600);
    }
    return answer.ok;
  } catch (e) {
    if (!(e instanceof LoggedOut)) toast('No contact with the server. Nothing was sent.', true);
    return false;
  }
}

let toastTimer;
function toast(text, bad = false) {
  $('toast').textContent = text;
  $('toast').className = bad ? 'bad' : '';
  $('toast').hidden = false;
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => $('toast').hidden = true, bad ? 8000 : 5000);
}

// Logging in

function showLogin() {
  state = null;
  $('site').hidden = true;
  $('login').hidden = false;
  $('password').focus();
}

$('login-form').addEventListener('submit', async e => {
  e.preventDefault();
  const button = e.submitter ?? $('login-form').querySelector('button');
  button.disabled = true;
  $('login-text').textContent = '';
  try {
    const answer = await ask('/api/login', {password: $('password').value});
    if (answer.ok) {
      $('password').value = '';
      await enter();
      if (answer.text) toast(answer.text);
    } else $('login-text').textContent = answer.text;
  } catch {
    $('login-text').textContent = 'No contact with the server.';
  }
  button.disabled = false;
});

$('sign-out').addEventListener('click', async () => {
  try { await ask('/api/logout', {}); } catch { /* then it's shown below anyway */ }
  showLogin();
});

// What it is doing

async function loadState() {
  const mine = ++asking;
  try {
    const now = await ask('/api/state');
    if (mine !== asking) return;
    state = now;
    showState();
  } catch (e) {
    if (!(e instanceof LoggedOut)) chip('No contact', 'bad');
  }
}

function chip(text, kind) {
  $('chip').textContent = text;
  $('chip').className = 'chip ' + kind;
}

function time(seconds) {
  if (seconds < 60) return 'under a minute';
  const minutes = Math.round(seconds / 60), hours = Math.floor(minutes / 60), days = Math.floor(hours / 24);
  if (days) return `${days} d ${hours % 24} h`;
  return hours ? `${hours} h ${minutes % 60} min` : `${minutes} min`;
}

function stat(id, value, unit, low) {
  const at = $(id);
  at.textContent = value;
  if (unit) {
    const small = document.createElement('small');
    small.textContent = ' ' + unit;
    at.append(small);
  }
  at.className = low ? 'low' : '';
}

function showState() {
  const s = state;
  $('account').textContent = s.account || 'Zenith Pilot';
  document.title = (s.account ? s.account + ' \u2013 ' : '') + 'Zenith Pilot';
  showAccounts(s);
  if (!s.known) return chip('Starting', 'wait');
  if (s.inQueue) chip('In the queue', 'wait');
  else if (!s.online) chip('Offline', '');
  else if (s.playerInControl) chip('You\u2019re playing', 'wait');
  else if (s.paused) chip('Paused', 'wait');
  else if (s.gliding) chip('Flying', 'good');
  else chip('Online', 'good');
  $('doing').textContent = s.doing || (s.online ? 'Nothing to do right now.' : 'Not logged in.');
  $('warning').textContent = s.warning || '';
  $('warning').hidden = !s.warning;
  $('queue').hidden = !s.inQueue;
  $('stats').hidden = s.inQueue || !s.online;
  $('queue-place').textContent = s.queuePosition > 0 ? number(s.queuePosition) : 'Not known yet';
  $('queue-time').textContent = s.queueSeconds >= 0 ? time(s.queueSeconds) : 'Not known yet';
  stat('s-health', s.health === null ? '\u2013' : Math.round(s.health), 'of 20', s.health !== null && s.health < 10);
  stat('s-speed', s.speed === null ? '\u2013' : s.speed.toFixed(1), 'b/s');
  stat('s-elytras', s.elytras, s.elytraDurability > 0 ? `${s.elytraDurability} left` : '', s.elytras < 1);
  stat('s-rockets', s.rockets, '', s.rockets < 16);
  stat('s-height', s.y === null ? '\u2013' : Math.round(s.y), 'Y');
  stat('s-totems', s.totems, '', s.totems < 1);
  $('pause').textContent = s.paused ? 'Resume' : 'Pause';
  $('pause').disabled = $('trail').disabled = !s.online;
  const on = s.online || s.inQueue;
  $('power').textContent = on ? 'Log out' : 'Start';
  $('power').className = on ? '' : 'main';
  if (!on) $('power-sure').hidden = true;
  $('disk').textContent = s.mapFull ? 'The map is out of space. Only the age of new chunks is kept.' : `Map: ${number(s.mapMegabytes)} MB`;
  $('disk').className = s.mapFull ? 'bad' : '';

  map.account = s;
  // The queue is another world, so its position means nothing here.
  if (s.x !== null && !s.inQueue && (first || following)) {
    if (s.dimension !== map.dimension && s.dimension) setDimension(s.dimension);
    map.goTo(s.x, s.z);
  }
  if (!s.inQueue) first = false;
  map.draw();
  const key = s.finds + ' ' + s.lastFind;
  if (key !== findsKey) loadFinds(key);
}

function showAccounts(s) {
  const several = s.accounts.length > 0;
  $('account').hidden = several;
  $('accounts').hidden = !several;
  const key = JSON.stringify([s.account, s.accounts]);
  if (!several || $('accounts').dataset.key === key) return;
  $('accounts').dataset.key = key;
  const others = s.accounts.filter(a => a.name !== s.account);
  $('accounts').replaceChildren(new Option(s.account || 'This account', '', true, true), ...others.map(a => new Option(a.name, a.address)));
}

$('accounts').addEventListener('change', e => {
  if (e.target.value) location.href = e.target.value;
});

async function quietly(what) {
  try { await what(); } catch { /* the state shows when there is no contact */ }
}

const loadItems = () => quietly(async () => bag.update(await ask('/api/items')));

const loadPlan = () => quietly(async () => {
  const answer = await ask('/api/plan');
  map.plan = answer.line;
  map.planDimension = answer.dimension;
  map.draw();
});

let routeTimer, routeAsked = 0;
function routeSoon() {
  clearTimeout(routeTimer);
  routeTimer = setTimeout(() => {
    loadRoute();
    loadLikely();
  }, 250);
}
/** What is in view and a bit around it, for a question to the server. */
function aroundView() {
  const v = map.view(), w = v.x2 - v.x1, h = v.z2 - v.z1, limit = n => Math.max(-6e7, Math.min(6e7, Math.round(n)));
  return `dimension=${map.dimension}&x1=${limit(v.x1 - w / 2)}&z1=${limit(v.z1 - h / 2)}&x2=${limit(v.x2 + w / 2)}&z2=${limit(v.z2 + h / 2)}`;
}
const loadRoute = () => quietly(async () => {
  if (!state || !map.layers.route) return;
  const mine = ++routeAsked, answer = await ask(`/api/route?${aroundView()}&step=${(map.scale * 2).toFixed(1)}`);
  if (mine !== routeAsked) return;
  map.route = answer.lines;
  map.draw();
});

let likelyAsked = 0, lastLikely = '';
const loadLikely = () => quietly(async () => {
  if (!state || !map.layers.likely) return;
  // From far away they would only be specks.
  const mine = ++likelyAsked, answer = await ask(`/api/likely?${aroundView()}&shortest=${(map.scale * 6).toFixed(1)}`);
  if (mine !== likelyAsked) return;
  const now = JSON.stringify(answer.trails);
  if (now === lastLikely) return;
  lastLikely = now;
  map.likely = answer.trails;
  map.draw();
});

const loadFinds = key => quietly(async () => {
  const answer = await ask('/api/finds');
  findsKey = key;
  map.finds = answer.finds;
  map.draw();
  $('find-count').textContent = answer.finds.length || '';
  const none = document.createElement('li');
  none.className = 'none';
  none.textContent = 'Nothing yet. Stashes and bases show up here.';
  $('finds').replaceChildren(...(answer.finds.length ? answer.finds.slice(-200).reverse().map(findRow) : [none]));
});

const FEW_LEADS = 5;
let leadsAsked = 0, allLeads = false, lastLeads = null;
const loadLeads = () => quietly(async () => {
  const mine = ++leadsAsked, answer = await ask(`/api/leads?dimension=${map.dimension}`);
  if (mine !== leadsAsked) return;
  map.leads = answer.leads;
  map.leadsDimension = answer.dimension;
  map.draw();
  lastLeads = answer;
  showLeads();
});

function showLeads() {
  const {leads, ready, hidden, dimension} = lastLeads;
  // Only when something changed, so nothing moves away under a finger.
  const key = JSON.stringify([allLeads, ready, hidden, dimension, elsewhere(), leads.map(l => [l.id, l.good, l.why])]);
  if ($('leads').dataset.key !== key) {
    $('leads').dataset.key = key;
    const none = make('li', ready ? 'Nothing yet. Old trails that go on into unseen land show up here.' : 'Looking through the map. This takes a few minutes after a start.', {className: 'none'});
    $('leads').replaceChildren(...(leads.length ? leads.slice(0, allLeads ? leads.length : FEW_LEADS).map(leadRow) : [none]));
    $('leads-more').hidden = leads.length <= FEW_LEADS;
    $('leads-more').textContent = allLeads ? 'Show fewer' : `Show all ${leads.length}`;
    $('leads-hidden').hidden = !hidden;
    $('leads-hidden').textContent = `Show ${hidden} hidden again`;
  }
  for (const at of $('leads').querySelectorAll('[data-lead]')) at.textContent = leadText(leads.find(l => l.id === at.dataset.lead));
}

const leadText = l => (l.good ? 'Good' : 'Maybe') + (l.away === null ? '' : `, ${number(l.away)} blocks away`);
const elsewhere = () => Boolean(state?.online && state.dimension !== map.dimension);

function leadRow(l) {
  const row = make('li', '', {className: l.good ? 'good' : ''}), to = make('button', '', {className: 'to'}), about = make('span');
  about.dataset.lead = l.id;
  to.append(make('b', l.title), about, make('span', l.why));
  to.addEventListener('click', () => {
    follow(false);
    map.goTo(l.x, l.z, 8);
    openPanel(false);
    leadCard(l);
  });
  row.append(to, leadButtons(l));
  return row;
}

function leadButtons(l) {
  const x = l.x, z = l.z;
  const once = (text, body) => {
    const button = make('button', text, {disabled: elsewhere()});
    button.addEventListener('click', async () => {
      button.disabled = true;
      if (await order(body()) && card?.lead === l.id) closeCard();
      button.disabled = elsewhere();
    });
    return button;
  };
  const hide = make('button', 'Hide');
  hide.addEventListener('click', async () => {
    hide.disabled = true;
    if (await order({do: 'hide', id: l.id}) && card?.lead === l.id) closeCard();
    hide.disabled = false;
    loadLeads();
  });
  // A trail has a direction, and a place that is open all around has none.
  const go = l.yaw === null ? once('Fly there', () => ({do: 'fly', x, z, after: 'CIRCLE'})) : once('Follow it', () => ({do: 'trail', x, z, yaw: l.yaw}));
  return row(go, once('Spiral here', () => ({do: 'spiral', x, z, gap})), hide);
}

function leadCard(l) {
  map.box = null;
  boxing(false);
  map.pin = {x: l.x, z: l.z};
  map.draw();
  card = {x: l.x, z: l.z, lead: l.id};
  show(l.title, make('p', leadText(l)), make('p', l.why),
    elsewhere() && make('p', `The account is in the ${NAMES[state.dimension] ?? 'other dimension'}, so it can\u2019t fly here.`), leadButtons(l));
}

const NAMES = {overworld: 'Overworld', the_nether: 'Nether', the_end: 'End'};

function findRow(f) {
  const row = document.createElement('li'), button = document.createElement('button');
  const title = document.createElement('b'), where = document.createElement('span'), when = document.createElement('span');
  title.textContent = f.title;
  where.textContent = `${NAMES[f.dimension] ?? ''} ${number(f.x)}, ${number(f.z)}`;
  when.textContent = new Date(f.time).toLocaleString('en-GB', {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'});
  button.className = f.big ? 'big' : '';
  button.append(title, where, when);
  button.addEventListener('click', () => {
    follow(false);
    setDimension(f.dimension);
    map.goTo(f.x, f.z, Math.min(map.scale, 1.5));
    openPanel(false);
    place(f.x, f.z, f);
  });
  row.append(button);
  return row;
}

// Cards on the map

function make(tag, text, more = {}) {
  const at = document.createElement(tag);
  if (text) at.textContent = text;
  return Object.assign(at, more);
}

function show(title, ...parts) {
  const top = make('div', '', {className: 'top'}), close = make('button', '\u00d7', {onclick: closeCard});
  close.setAttribute('aria-label', 'Close');
  top.append(make('h2', title), close);
  $('card').replaceChildren(top, ...parts.filter(Boolean));
  $('card').hidden = false;
}

function closeCard() {
  $('card').hidden = true;
  card = null;
  map.pin = map.box = null;
  boxing(false);
  map.draw();
}

function row(...buttons) {
  const at = make('div', '', {className: 'row'});
  at.append(...buttons);
  return at;
}

function field(text, input) {
  const label = make('label', text);
  label.append(input);
  return label;
}

/** A gap of 0 lets the pilot choose. */
function gapFields(changed) {
  const input = make('input', '', {type: 'number', min: 1, max: 256, step: 1, value: ownGap, inputMode: 'numeric', required: true, disabled: gap === 0});
  const auto = make('input', '', {type: 'checkbox', checked: gap === 0}), check = make('label', '', {className: 'check'});
  check.append(auto, 'Choose the gap for me');
  const read = () => {
    input.disabled = auto.checked;
    if (!auto.checked && !input.checkValidity()) return;
    setGap(auto.checked ? 0 : +input.value);
    changed?.();
  };
  input.addEventListener('input', read);
  auto.addEventListener('change', read);
  return [check, field('Gap, in chunks', input)];
}

function choice(options) {
  const at = make('select');
  at.append(...options.map(([value, text]) => new Option(text, value)));
  return at;
}

function goButton(text, body) {
  const button = make('button', text, {className: 'main'});
  button.addEventListener('click', async () => {
    const bad = $('card').querySelector('input:invalid');
    if (bad) return bad.focus();
    button.disabled = true;
    if (await order(body())) closeCard();
    button.disabled = false;
  });
  return button;
}

const LIKELY = {
  LIKELY: 'A trail of old chunks likely runs here. We haven\u2019t seen this land yet.',
  MAYBE: 'Only a guess: a trail of old chunks may run here. About half of these are right.',
  GOES_ON: 'Only a guess: a trail of old chunks goes out here, and leads this way if it stays straight.',
  EITHER: 'Only a guess: a trail of old chunks goes one of two ways here, and both fit about as well.',
};

function place(x, z, find) {
  map.box = null;
  boxing(false);
  map.pin = {x, z};
  map.draw();
  card = {x, z};
  const title = find ? find.title : `${number(x)}, ${number(z)}`;
  const elsewhere = state?.online && state.dimension !== map.dimension;
  const buttons = [
    make('button', 'Fly here', {onclick: () => flyCard(x, z)}),
    make('button', 'Spiral here', {onclick: () => spiralCard(x, z)}),
    make('button', 'Lanes here', {onclick: () => lanesCard(x, z)})];
  // It only counts, so it works from another dimension too.
  const nether = map.dimension === 'overworld' && make('button', 'Nether trip', {onclick: () => netherCard(x, z)});
  if (elsewhere) for (const b of buttons) b.disabled = true;
  const likely = !find && LIKELY[map.likelyAt(x, z)];
  show(title, likely && make('p', likely), find && make('p', `${number(find.x)}, ${number(find.y)}, ${number(find.z)}`), find && make('p', find.why),
    elsewhere && make('p', `The account is in the ${NAMES[state.dimension] ?? 'other dimension'}, so it can\u2019t fly here.`), row(...buttons, ...(nether ? [nether] : [])));
}

/** What a trip through the nether takes, and what the account has of it. */
async function netherCard(x, z) {
  const title = `Nether trip to ${number(x)}, ${number(z)}`, buttons = row(back(x, z)), mine = card;
  show(title, make('p', 'Counting\u2026'), buttons);
  let t;
  try { t = await ask(`/api/nether?x=${x}&z=${z}`); } catch { t = null; }
  // Another card may be open by now.
  if (card !== mine || !buttons.isConnected) return;
  if (!t?.known) return show(title, make('p', t ? 'The account has to be online, in the overworld or the nether, to work this out.' : 'No contact with the server.'), buttons);
  const list = make('ul', '', {className: 'needs'});
  list.append(...t.needs.map(n => {
    const at = make('li', '', {className: n.enough ? 'good' : 'bad'}), count = make('b', `has ${number(n.have)}, needs ${number(n.need)}`);
    at.append(make('span', n.name), count);
    if (!n.enough) at.append(make('small', `${number(n.need - n.have)} missing` + (n.boxed ? `, ${number(n.boxed)} in shulker boxes` : '')));
    return at;
  }));
  show(title, make('p', `${number(t.blocks)} blocks. About ${time(t.seconds)}, or ${time(t.overworldSeconds)} through the overworld.` + (t.worth ? '' : ' That is too short to be worth it.')),
    make('p', t.enough ? 'It has enough for this trip.' : 'Something is missing for this trip.', {className: t.enough ? 'yes' : 'no'}), list,
    make('p', `Its rockets and elytras are enough for about ${number(t.reach)} blocks.`),
    make('p', 'This only counts. It can\u2019t fly through the nether yet, and the numbers are from a simulator.'), buttons);
}

function away(x, z) {
  if (!state?.online || state.x === null) return null;
  const far = Math.hypot(x - state.x, z - state.z);
  return make('p', `${number(far)} blocks away` + (state.speed > 5 ? `, about ${time(far / state.speed)}` : ''));
}

const back = (x, z) => make('button', 'Back', {onclick: () => place(x, z)});

function flyCard(x, z) {
  const after = choice([['CIRCLE', 'Circle there'], ['SPIRAL', 'Start a spiral'], ['LANES', 'Start lanes'], ['STRAIGHT', 'Fly straight on']]);
  show(`Fly to ${number(x)}, ${number(z)}`, away(x, z), field('When it\u2019s there', after),
    row(goButton('Fly', () => ({do: 'fly', x, z, after: after.value})), back(x, z)));
}

function spiralCard(x, z) {
  show(`Spiral around ${number(x)}, ${number(z)}`, away(x, z), ...gapFields(), row(goButton('Start the spiral', () => ({do: 'spiral', x, z, gap})), back(x, z)));
}

function lanesCard(x, z) {
  const length = make('input', '', {type: 'number', min: 100, max: 1600000, value: 10000, inputMode: 'numeric', required: true});
  const way = choice([['180', 'North'], ['-90', 'East'], ['0', 'South'], ['90', 'West']]);
  show(`Lanes from ${number(x)}, ${number(z)}`, away(x, z), ...gapFields(), field('Length, in blocks', length), field('First lane goes', way),
    row(goButton('Start the lanes', () => ({do: 'lanes', x, z, gap, length: Math.max(1, Math.round(length.value / 16)), yaw: +way.value})), back(x, z)));
}

function boxCard(b) {
  const box = {x1: Math.round(Math.min(b.x1, b.x2)), z1: Math.round(Math.min(b.z1, b.z2)), x2: Math.round(Math.max(b.x1, b.x2)), z2: Math.round(Math.max(b.z1, b.z2))};
  const text = make('p', 'Working out the time\u2026');
  let mine = 0, timer;
  const estimate = async () => {
    const now = ++mine;
    try {
      const answer = await ask(`/api/estimate?x1=${box.x1}&z1=${box.z1}&x2=${box.x2}&z2=${box.z2}&gap=${gap}`);
      if (now === mine) text.textContent = answer.seconds == null ? 'The time can\u2019t be worked out.' : `Takes about ${time(answer.seconds)}.`;
    } catch { text.textContent = 'The time can\u2019t be worked out right now.'; }
  };
  const elsewhere = state?.online && state.dimension !== map.dimension;
  const go = goButton('Search this box', () => ({do: 'box', ...box, gap}));
  go.disabled = elsewhere;
  show('Search a box', make('p', `${number(box.x2 - box.x1)} by ${number(box.z2 - box.z1)} blocks`), make('p', `From ${number(box.x1)}, ${number(box.z1)} to ${number(box.x2)}, ${number(box.z2)}`),
    ...gapFields(() => { clearTimeout(timer); timer = setTimeout(estimate, 300); }), text,
    elsewhere && make('p', `The account is in the ${NAMES[state.dimension] ?? 'other dimension'}, so it can\u2019t fly here.`),
    row(go, make('button', 'Cancel', {onclick: closeCard})));
  estimate();
}

function boxing(on) {
  map.boxing = on;
  $('map').classList.toggle('boxing', on);
  $('box-button').setAttribute('aria-pressed', on);
  $('hint').hidden = !on;
}

// Buttons

function follow(on) {
  following = on;
  $('follow').setAttribute('aria-pressed', on);
  if (on && state?.x != null) {
    if (state.dimension) setDimension(state.dimension);
    map.goTo(state.x, state.z);
  }
}

function setDimension(name) {
  if (!NAMES[name] || map.dimension === name) return;
  map.dimension = name;
  map.route = [];
  map.likely = [];
  lastLikely = '';
  $('dimension').value = name;
  loadLeads();
  if (map.box || map.pin) closeCard();
  map.moved();
}

function setGap(value) {
  gap = value;
  if (value) ownGap = value;
  $('gap').value = ownGap;
  $('gap').disabled = $('gap-auto').checked = value === 0;
  localStorage.setItem('gap', gap);
}

function openPanel(open) {
  $('panel').classList.toggle('open', open);
  $('more').setAttribute('aria-expanded', open);
  $('more').textContent = open ? 'Less' : 'More';
}

function listen() {
  $('more').addEventListener('click', () => openPanel(!$('panel').classList.contains('open')));
  $('zoom-in').addEventListener('click', () => map.zoom(0.5));
  $('zoom-out').addEventListener('click', () => map.zoom(2));
  $('follow').addEventListener('click', () => follow(!following));
  $('dimension').addEventListener('change', e => {
    follow(false);
    setDimension(e.target.value);
  });
  $('box-button').addEventListener('click', () => {
    const on = !map.boxing;
    closeCard();
    boxing(on);
  });
  $('layers-button').addEventListener('click', () => {
    $('layers').hidden = !$('layers').hidden;
    $('layers-button').setAttribute('aria-expanded', !$('layers').hidden);
  });
  for (const box of document.querySelectorAll('[data-layer]')) {
    box.checked = map.layers[box.dataset.layer];
    box.addEventListener('change', () => {
      map.layers[box.dataset.layer] = box.checked;
      localStorage.setItem('layers', JSON.stringify(map.layers));
      if (box.dataset.layer === 'route') loadRoute();
      if (box.dataset.layer === 'likely') loadLikely();
      map.draw();
    });
  }
  $('pause').addEventListener('click', () => order({do: state?.paused ? 'resume' : 'pause'}));
  $('leads-more').addEventListener('click', () => {
    allLeads = !allLeads;
    showLeads();
  });
  $('leads-hidden').addEventListener('click', async () => {
    await order({do: 'show-hidden'});
    loadLeads();
  });
  $('trail').addEventListener('click', () => order({do: 'trail'}));
  $('power').addEventListener('click', () => {
    if (!state?.online && !state?.inQueue) return order({do: 'start'});
    $('power-text').textContent = state.inQueue ? 'It loses its place in the queue, and stays out until you press Start.' : 'It stays out until you press Start.';
    $('power-sure').hidden = false;
    $('power-yes').focus();
  });
  $('power-yes').addEventListener('click', () => {
    $('power-sure').hidden = true;
    order({do: 'logout'});
  });
  $('power-no').addEventListener('click', () => $('power-sure').hidden = true);
  $('gap-form').addEventListener('submit', e => {
    e.preventDefault();
    setGap($('gap-auto').checked ? 0 : +$('gap').value);
    order({do: 'gap', gap});
  });
  $('gap-auto').addEventListener('change', () => $('gap').disabled = $('gap-auto').checked);
  $('height-form').addEventListener('submit', e => {
    e.preventDefault();
    order({do: 'height', y: +$('height').value});
  });
  document.addEventListener('keydown', e => {
    if (e.key === 'Escape') closeCard();
  });
  document.addEventListener('visibilitychange', () => { if (!document.hidden) tick(); });
}

// Starting

let ticks = 0;
function tick() {
  if (document.hidden || $('site').hidden) return;
  loadState();
  if (ticks % 5 === 0) loadPlan();
  if (ticks % 2 === 0) loadItems();
  if (ticks % 5 === 2) loadRoute();
  if (ticks % 15 === 0) loadLeads();
  if (ticks % 15 === 1) loadToday();
  if (ticks % 15 === 3) loadLikely();
  ticks++;
}

/** What the day gave and cost so far. */
async function loadToday() {
  let t;
  try { t = await ask('/api/today'); } catch { return; }
  $('today').hidden = !t.known;
  if (!t.known) return;
  const from = new Date(t.from);
  $('today-text').textContent = `Since ${from.toLocaleDateString([], {weekday: 'long'})} ${from.toLocaleTimeString([], {hour: '2-digit', minute: '2-digit'})}, ${time(t.seconds)} in the world.`;
  const lines = [['Flown', `${number(t.blocks)} blocks`], ['Stashes and bases', number(t.finds)], ['Durability lost', number(t.wear) + (t.elytras ? `, ${t.elytras} used up` : '')], ['Rockets used', number(t.rockets)], ['Left the server', `${number(t.left)} ${t.left === 1 ? 'time' : 'times'}`]];
  if (t.lasts != null) lines.push(['Elytras last about', `${time(t.lasts)} more`]);
  $('today-list').replaceChildren(...lines.map(([name, value]) => {
    const at = make('li', '');
    at.append(make('span', name), make('b', value));
    return at;
  }));
}

let shownScale;
function showScale() {
  if (map.scale === shownScale) return;
  shownScale = map.scale;
  const rough = map.scale * 110, ten = 10 ** Math.floor(Math.log10(rough)), blocks = [5, 2, 1].map(n => n * ten).find(n => n <= rough);
  $('scale').style.width = blocks / map.scale + 'px';
  $('scale').textContent = short(blocks);
}

async function enter() {
  $('login').hidden = true;
  $('site').hidden = false;
  if (!map) {
    bag = new BagView($('bag-window'), $('item-text'));
    map = new MapView($('map'), {
      moved: () => { if (map) { showScale(); routeSoon(); } },
      dragged: () => { if (following) follow(false); },
      cursor: (x, z) => $('cursor').textContent = `${number(x)}, ${number(z)}`,
      picked: place,
      pickedLead: leadCard,
      boxed: b => { boxing(false); boxCard(b); },
      loggedOut: showLogin,
    });
    try { Object.assign(map.layers, JSON.parse(localStorage.getItem('layers') ?? '{}')); } catch { /* the usual ones then */ }
    setGap(Math.min(256, Math.max(0, Math.round(+localStorage.getItem('gap') || 0))));
    listen();
    showScale();
    setInterval(tick, 2000);
  }
  tick();
}

ask('/api/state').then(enter, e => {
  if (e instanceof LoggedOut) return;
  showLogin();
  $('login-text').textContent = 'No contact with the server.';
});
