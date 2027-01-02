'use strict';

const $ = id => document.getElementById(id);
const digits = new Intl.NumberFormat('en-US');
/** Big numbers in the server's sentences, written like the others here. */
const spaced = text => text.replace(/(\d),(?=\d{3})/g, '$1\u00a0');
const number = n => digits.format(Math.round(n)).replaceAll(',', '\u00a0');
let bag, map, state = null, gap = 0, ownGap = 20, findsKey = '', card = null, asking = 0, following = true, first = true, followed = null;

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

/** Only for numbers that aren't exact. */
const about = seconds => seconds < 60 ? 'under a minute' : 'about ' + time(seconds);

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
  $('doing').hidden = !!s.job && !s.online && !s.inQueue; // the job says it then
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
  if (document.activeElement !== $('nether-from') && $('nether-from').dataset.now !== String(s.netherFrom)) $('nether-from').value = $('nether-from').dataset.now = s.netherFrom;
  if (document.activeElement !== $('searched-for') && $('searched-for').dataset.now !== String(s.searchedFor)) $('searched-for').value = $('searched-for').dataset.now = s.searchedFor;
  if (document.activeElement !== $('discord-from') && $('discord-from').dataset.now !== String(s.discordFrom)) $('discord-from').value = $('discord-from').dataset.now = s.discordFrom;
  s['skip-now'] = Boolean(s.job?.skips);
  $('job-skip').hidden = Boolean(s.trip) || !['SPIRAL', 'LANES', 'BOX'].includes(s.job?.kind);
  for (const one of document.querySelectorAll('[data-switch]')) if (!one.dataset.sent) {
    one.checked = s[one.dataset.switch];
    one.disabled = false;
  }
  $('bad-count').textContent = s.badMoments ? number(s.badMoments) : '';
  $('bad-text').textContent = s.lastBad ? `The newest, ${new Date(s.lastBad.time).toLocaleString('en-GB', {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'})}: ${s.lastBad.text}` : 'None is recorded.';
  $('disk').textContent = s.mapFull ? 'The map is out of space. Only the age of new chunks is kept.' : `Map: ${number(s.mapMegabytes)} MB`;
  $('disk').className = s.mapFull ? 'bad' : '';

  map.account = s;
  showGoal(s);
  showJob(s);
  showKept(s);
  // The queue is another world, so its position means nothing here.
  if (s.x !== null && !s.inQueue && (first || following)) {
    // Going through a portal takes the map along. Otherwise it stays in the dimension that was chosen.
    const moved = s.dimension && s.dimension !== followed, scale = moved ? sameArea(s.dimension) : map.scale;
    if (moved) setDimension(s.dimension);
    followed = s.dimension;
    const at = botIn(map.dimension);
    if (at) map.goTo(at.x, at.z, scale);
  }
  if (!s.inQueue) first = false;
  map.draw();
  const key = s.findsStamp;
  if (key !== findsKey) loadFinds(key);
}

/** The place it was sent to, on the map. */
function showGoal(s) {
  const g = s.goal ?? null;
  map.goal = g && {...g, text: g.there ? 'It is here' : g.blocks === null ? '' : `${number(g.blocks)} blocks` + (g.seconds === null ? '' : `, ${about(g.seconds)}`)};
  $('trip').hidden = !s.trip;
  if (!s.trip) $('trip-sure').hidden = true;
  $('trip-text').textContent = s.tripInNether ? 'In the air in the nether it can\u2019t wait, so this logs the account out. When you start it again, it goes on with the trip. On the ground the trip ends, and it stays there.'
    : 'The trip ends. In the air it flies on through the overworld, and on the ground it stays there.';
}

const JOBS = {NONE: 'No job', BOX: 'Searching a box', SPIRAL: 'Spiral', LANES: 'Lanes', TRAIL: 'Following a trail', CIRCLE: 'Circling at a place', STRAIGHT: 'Flying straight on'};

/** Why it doesn't work on it just now, or an empty text. */
function jobNote(s, j) {
  const none = j.kind === 'NONE', on = none ? '' : ' It goes on with this ';
  if (s.inQueue) return 'Waiting in the queue.' + (on && on + 'when it is in.');
  if (!s.online) {
    const why = s.doing && s.doing !== 'Offline' ? s.doing.replace(/\.?$/, '.') : s.loggedOut ? 'Logged out.' : 'Offline.';
    if (s.loggedOut && s.backAt) return `${why} It comes back by itself at ${new Date(s.backAt).toLocaleTimeString('en-GB', {hour: '2-digit', minute: '2-digit'})}.`;
    return why + (s.loggedOut ? ' It stays out until you start it.' : on && on + 'when it is back.');
  }
  if (s.playerInControl) return 'Someone is playing on the account.' + (on && on + 'afterwards.');
  if (s.paused) return 'Paused.' + (on && on + 'when you resume it.');
  if (!none && !s.trip && j.dimension !== s.dimension) return `Waiting. This belongs to the ${NAMES[j.dimension] ?? 'other dimension'}, and the bot is in the ${NAMES[s.dimension] ?? 'other dimension'}.`;
  if (s.round) return s.round + '.' + (none ? '' : ' Then it goes on with this.');
  return none ? s.gliding ? 'It flies straight on until you give it one.' : 'It waits until you give it one.' : '';
}

/** What is known about it, as names and texts. Those with more are less important. */
function jobFacts(s, j) {
  const g = s.goal, t = j.times ?? {}, blocks = n => `${number(n)} blocks`, at = p => `${number(p.x)}, ${number(p.z)}`, facts = [], known = n => n !== null && n !== undefined;
  const add = (name, text, wide) => facts.push({name, text, wide}), more = (name, text, wide) => facts.push({name, text, wide, more: true});
  if (s.trip) add('Step', s.trip[0].toUpperCase() + s.trip.slice(1), true);
  if (g && j.kind !== 'BOX') add(g.there ? 'Place' : 'Goal', at(g), g.there);
  if (g && !g.there && g.blocks !== null) {
    if (j.kind === 'BOX') add('Flying to where it begins', map.goal.text, true);
    else {
      add('To go', blocks(g.blocks));
      if (g.seconds !== null) add('Time left', about(g.seconds));
    }
  }
  if (j.back) add(j.over ? 'Flying to the next piece' : 'Flying back to where it stopped', at(j.back), true);
  if (s.trip || j.arriving && j.kind !== 'BOX') {
    add('After that', {SPIRAL: `A spiral with gap ${j.gap}`, LANES: `Lanes of ${blocks(j.length)}, gap ${j.gap}`, CIRCLE: 'Circle there', STRAIGHT: 'Fly straight on'}[j.kind], true);
    return facts;
  }
  const line = () => { if (known(t.line)) add(j.kind === 'SPIRAL' ? 'This side' : t.turning ? 'To the next lane' : 'This lane', `${about(t.line)} left`); };
  if (j.kind === 'BOX') {
    if (known(j.percent)) add('Done', `${j.percent} %`);
    if (j.seconds !== null) add(t.on ? 'Time left' : 'Still to fly', about(j.seconds));
    add('Lanes done', `${number(j.done)} of ${number(j.lanes)}`);
    line();
    more('Size', `${number(j.width)} \u00d7 ${blocks(j.depth)}`, true);
  }
  if (j.kind === 'LANES') {
    add('Lane', number(j.lane));
    line();
  }
  if (known(t.lane)) (j.kind === 'LANES' ? add : more)('One lane, with the turn', about(t.lane));
  if (j.kind === 'LANES') more('Each lane', blocks(j.length));
  if (j.kind === 'SPIRAL') {
    line();
    if (known(t.round)) add(`This round, number ${number(Math.ceil(j.lane / 4))}`, known(t.roundLeft) ? `${about(t.roundLeft)} left of ${time(t.round)}` : about(t.round));
    if (known(t.nextRound)) add('The next round', about(t.nextRound));
    if (known(j.out)) add('From the centre', blocks(j.out));
    more('Searched', `about ${blocks(j.across)} across`);
    if (known(t.reachIn) && known(t.reach)) more(`${blocks(t.reach)} to each side`, `in ${about(t.reachIn)}`);
    more('Side', number(j.lane));
  }
  if (j.gap) more('Gap', `${j.gap} chunks`);
  if (j.besideBox) add('Before this', 'The box is done. These lanes go on beside it.', true);
  if (known(t.flown)) more('Flown on this job', `about ${blocks(rough(t.flown))}`);
  if (known(t.chunks)) more('Land searched', `about ${number(rough(t.chunks))} chunks`);
  if (known(t.anHour)) more('Land in an hour', `about ${number(rough(t.anHour))} chunks`);
  if (j.kind === 'TRAIL') {
    add('Now', j.doing, true);
    if (j.followed !== null) add('Followed', blocks(j.followed));
    add('Splits saved', number(j.splits));
    if (j.at) more('Last on it at', at(j.at));
  }
  if (j.gap || j.kind === 'TRAIL') if (j.since) more('Started', new Date(j.since).toLocaleString('en-GB', {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'}));
  return facts;
}

/** Three digits are enough for something that is only about right. */
const rough = n => n < 1000 ? Math.round(n) : +n.toPrecision(3);

/** What it works on, in words. Pressing it shows all of it on the map. */
function showJob(s) {
  const j = s.job;
  $('job').hidden = !j;
  if (!j) return;
  const note = jobNote(s, j), facts = jobFacts(s, j);
  $('job-title').textContent = s.trip ? 'Trip through the nether' : j.arriving && j.kind !== 'BOX' ? 'Flying to a place' : JOBS[j.kind];
  $('job-note').textContent = note;
  $('job-note').hidden = !note;
  $('job-bar').hidden = j.kind !== 'BOX';
  $('job-bar').firstElementChild.style.width = (j.percent ?? 0) + '%';
  const list = some => some.map(f => {
    const one = make('span', '', {className: f.wide ? 'wide' : ''});
    one.append(make('small', f.name), f.text);
    return one;
  });
  $('job-facts').replaceChildren(...list(facts.filter(f => !f.more)));
  $('job-rest').replaceChildren(...list(facts.filter(f => f.more)));
  $('job-more').hidden = !facts.some(f => f.more);
}

/** What something else replaced. It only goes on when someone presses that. */
function showKept(s) {
  const all = s.kept ?? [], list = $('kept-list'), key = all.map(k => k.at).join(' ');
  $('kept').hidden = !all.length;
  $('kept-title').textContent = `Kept to go on with: ${all.length}`;
  $('kept-this').hidden = !s.keepsThis;
  // New rows only for other ones, so nothing moves away under a finger.
  if (list.dataset.key !== key) {
    list.dataset.key = key;
    list.replaceChildren(...all.map(keptRow));
  }
  all.forEach((k, i) => {
    const [what, where, nether] = list.children[i].querySelectorAll('b, span'), here = k.blocks !== null, known = s.online && !s.inQueue;
    what.textContent = spaced(k.text);
    where.textContent = here ? `${number(k.blocks)} blocks away, ${about(k.seconds)}` : `In the ${NAMES[k.dimension] ?? 'other dimension'}` + (known ? ', so the bot has to be there first' : '');
    nether.textContent = spaced(k.nether ?? '');
    nether.hidden = !k.nether;
    list.children[i].querySelector('.go').disabled = known && !here;
  });
}

function keptRow(k) {
  const one = make('li'), to = make('button', '', {className: 'to'}), go = make('button', 'Go on with it', {className: 'go'});
  const when = new Date(k.at).toLocaleString('en-GB', {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'});
  to.append(make('b'), make('span'), make('span'), make('small', 'Kept ' + when));
  to.addEventListener('click', () => {
    follow(false);
    setDimension(k.dimension);
    map.pin = {x: k.x, z: k.z};
    map.goTo(k.x, k.z, 8);
    openPanel(false);
  });
  go.addEventListener('click', async () => {
    go.disabled = true;
    // On a phone the answer needs the room.
    if (await order({do: 'continue', at: k.at}) && window.innerWidth <= 760) $('kept').open = false;
    go.disabled = false;
  });
  one.append(to, go);
  return one;
}

/** The whole job in view, with the bot, its goal and what is done so far. */
function toJob() {
  const s = state, j = s?.job, shape = map.job, xs = [], zs = [];
  if (!j) return;
  // A way to a place can be seen on both sides of a portal. The rest only where it is.
  const by = map.factor(j.dimension), here = j.kind === 'NONE' || j.arriving && j.kind !== 'BOX' || j.kind === 'CIRCLE';
  const where = here && by ? map.dimension : j.dimension ?? s.dimension;
  follow(false);
  setDimension(where);
  openPanel(false);
  map.resize();
  const add = (x, z, from) => {
    const by = map.factor(from);
    if (!by || x === null) return;
    xs.push(x * by);
    zs.push(z * by);
  };
  if (!s.inQueue) add(s.x, s.z, s.dimension);
  if (s.goal) add(s.goal.x, s.goal.z, s.goal.dimension);
  if (j.back) add(j.back.x, j.back.z, j.dimension);
  // The next lanes too, since there is little to see of one that has just begun.
  const next = j.kind === 'LANES' || j.kind === 'SPIRAL' && !j.arriving ? map.plan.slice(0, 6) : [];
  if (shape) for (const points of [shape.outline, next, ...shape.searched, ...shape.path]) for (let i = 0; i < points.length; i += 2) add(points[i], points[i + 1], map.planDimension);
  if (xs.length) map.fit(Math.min(...xs), Math.min(...zs), Math.max(...xs), Math.max(...zs));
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
  // On the way to a spiral or lanes only their first rounds, or from far away they are one big patch over the goal.
  const job = state?.job;
  map.plan = job?.arriving && job.kind !== 'BOX' ? answer.line.slice(0, 84) : answer.line;
  map.planDimension = answer.dimension;
  // The same one as before doesn't have to be drawn again.
  if (JSON.stringify(map.job) !== JSON.stringify(answer.job ?? null)) map.job = answer.job ?? null;
  map.draw();
});

let routeTimer, routeAsked = 0;
function routeSoon() {
  clearTimeout(routeTimer);
  routeTimer = setTimeout(() => {
    loadRoute();
    loadLikely();
    loadPortals();
    loadTrails();
    loadRemembered();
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

/** Following the bot moves the map all the time, so they are only asked for again after a while or when the view leaves what is here. */
let portalsAsked = {};
const loadPortals = () => quietly(async () => {
  if (!state || !map.layers.portals) return;
  const v = map.view(), was = portalsAsked, w = (v.x2 - v.x1) / 2, h = (v.z2 - v.z1) / 2;
  // In steps, so the same ones stay while zooming. Closer than three pixels they would only be a patch.
  const apart = 16 * 2 ** Math.max(0, Math.ceil(Math.log2(map.scale * 3 / 16)));
  if (was.dimension === map.dimension && was.apart === apart && performance.now() - was.at < 20000 && v.x1 >= was.x1 && v.z1 >= was.z1 && v.x2 <= was.x2 && v.z2 <= was.z2) return;
  const mine = portalsAsked = {dimension: map.dimension, apart, at: performance.now(), x1: v.x1 - w, z1: v.z1 - h, x2: v.x2 + w, z2: v.z2 + h};
  try {
    const answer = await ask(`/api/portals?${aroundView()}&apart=${apart}`);
    if (mine !== portalsAsked || answer.dimension !== map.dimension) return;
    // The same ones as before don't have to be drawn again.
    if (answer.portals.join() === map.portals.join()) return;
    map.portals = answer.portals;
    map.draw();
  } catch (e) {
    if (mine === portalsAsked) portalsAsked = {};
    throw e;
  }
});

let trailsAsked = {}, lastTrails = '';
const loadTrails = () => quietly(async () => {
  if (!state || !map.layers.trails) return;
  // In steps, so the same marks stay while zooming.
  const v = map.view(), was = trailsAsked, w = (v.x2 - v.x1) / 2, h = (v.z2 - v.z1) / 2, step = 2 ** Math.floor(Math.log2(map.scale));
  if (was.dimension === map.dimension && was.step === step && performance.now() - was.at < 9000 && v.x1 >= was.x1 && v.z1 >= was.z1 && v.x2 <= was.x2 && v.z2 <= was.z2) return;
  const mine = trailsAsked = {dimension: map.dimension, step, at: performance.now(), x1: v.x1 - w, z1: v.z1 - h, x2: v.x2 + w, z2: v.z2 + h};
  try {
    const {lines, marks, dimension} = await ask(`/api/trails?${aroundView()}&step=${step}`);
    if (mine !== trailsAsked || dimension !== map.dimension) return;
    // Everything but how far away they are, which doesn't have to be drawn again.
    const now = JSON.stringify([lines, marks], (name, value) => name === 'blocks' || name === 'seconds' ? undefined : value);
    if (now === lastTrails) {
      marks.forEach((m, i) => Object.assign(map.trails.marks[i], m));
    } else {
      lastTrails = now;
      map.trails = {lines, marks};
      map.draw();
    }
    card?.trail?.();
  } catch (e) {
    if (mine === trailsAsked) trailsAsked = {};
    throw e;
  }
});

let rememberedAsked = 0;
const loadRemembered = () => quietly(async () => {
  if (!state || !map.layers.remembered || map.dimension !== 'the_nether') return;
  const mine = ++rememberedAsked, apart = 16 * 2 ** Math.max(0, Math.ceil(Math.log2(map.scale * 3 / 16)));
  const {chunks, rows} = await ask(`/api/remembered?${aroundView()}&apart=${apart}`);
  if (mine !== rememberedAsked || map.remembered?.chunks === chunks && map.remembered.rows.join() === rows.join()) return;
  map.remembered = {chunks, rows};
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
  none.textContent = 'Nothing yet. Stashes, bases and the like show up here.';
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

const COMPASS = ['south', 'southwest', 'west', 'northwest', 'north', 'northeast', 'east', 'southeast'];
const SOME_SPLITS = 10;
let allSplits = false;
/** Ways at a split that it didn't take, and trails that it left. Nearest first. */
const loadSplits = () => quietly(async () => {
  const {splits, all} = await ask('/api/splits'), list = $('splits-list'), known = state?.online && !state.inQueue;
  $('splits-title').textContent = `Saved splits: ${number(all)}`;
  if (!$('splits').open) return;
  const some = allSplits ? splits : splits.slice(0, SOME_SPLITS), key = some.map(s => s.number).join(' ');
  // New rows only for other ones, so nothing moves away under a finger.
  if (list.dataset.key !== key) {
    list.dataset.key = key;
    list.replaceChildren(...some.map(splitRow));
  }
  some.forEach((s, i) => {
    const [, where, note] = list.children[i].querySelectorAll('b, span'), here = s.blocks !== null;
    where.textContent = here ? `${number(s.blocks)} blocks away, ${about(s.seconds)}` : `In the ${NAMES[s.dimension] ?? 'other dimension'}` + (known ? ', so the bot has to be there first' : '');
    note.textContent = s.going ? 'It is on the way there.' : s.own ? 'Of the trail it follows now, so it goes there by itself later.' : '';
    note.hidden = !note.textContent;
    list.children[i].querySelector('.go').disabled = s.going || known && !here;
  });
  $('splits-text').textContent = !all ? 'None. When a trail splits, the way it doesn\u2019t take is kept here, and so is a trail that it leaves for something else.'
    : some.length < all ? `The closest ${number(some.length)} of ${number(all)}.` : '';
  $('splits-more').hidden = splits.length <= SOME_SPLITS;
  $('splits-more').textContent = allSplits ? 'Show fewer' : `Show ${number(splits.length)}`;
});

function splitRow(s) {
  const one = make('li'), to = make('button', '', {className: 'to'}), go = make('button', 'Follow it', {className: 'go'});
  const when = s.seen ? (s.left ? 'Left ' : 'Seen ') + dated(s.seen) : 'It isn\u2019t known when it was seen';
  to.append(make('b', `${s.left ? 'A trail it left here' : 'A split'}, going ${compass(s.yaw)}`), make('span'), make('span'), make('small', `${when}. Number ${s.number}`));
  to.addEventListener('click', () => {
    follow(false);
    setDimension(s.dimension);
    map.pin = {x: s.x, z: s.z};
    map.goTo(s.x, s.z, 8);
    openPanel(false);
  });
  go.addEventListener('click', async () => {
    go.disabled = true;
    await order({do: 'split', number: s.number});
    loadSplits();
  });
  one.append(to, go);
  return one;
}

const compass = yaw => COMPASS[((Math.round(yaw / 45) % 8) + 8) % 8];
const dated = at => new Date(at).toLocaleString('en-GB', {day: 'numeric', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit'});

const TRAIL_MARKS = {
  SPLIT: ['A split, still open', () => 'It hasn\u2019t followed this way yet.', 'Seen'],
  LEFT: ['A trail it left, still open', () => 'It was on this trail and left it here for something else.', 'Left'],
  END: ['The trail ended here', m => m.followed ? `${number(m.followed)} blocks followed until here.` : '', 'Ended'],
  NOTHING: ['Looked here', m => (m.begin === 'SPLIT' ? 'It went to this split' : 'It was sent here') + ', but found no trail to follow.', 'Looked'],
  TAKEN: ['A split, done', () => 'It has followed this way.', 'Taken'],
  WENT_ON: ['Went on here', () => 'It had left this trail here, and followed it from here later.', 'Went on'],
  FOUND: ['Trail found here', () => '', 'Found'],
  PORTAL: ['A nether portal at a trail', m => m.leads ? 'A trail that it followed leads to this portal.' : 'A trail that it followed passes close to this portal.', 'Portal seen'],
};

/** What is known about a place on a followed trail, and for one that is still open the button that follows it. */
function trailCard(m) {
  map.box = null;
  boxing(false);
  map.pin = {x: m.x, z: m.z};
  map.draw();
  const mine = card = {x: m.x, z: m.z}, [title, what, when] = TRAIL_MARKS[m.kind], open = m.number !== undefined;
  const going = {SPLIT: 'It goes', LEFT: 'It goes on', TAKEN: 'It went', WENT_ON: 'It went', FOUND: 'It went'}[m.kind], where = make('p'), note = make('p'), go = make('button', 'Follow it', {className: 'main'});
  show(title, make('p', `${number(m.x)}, ${number(m.z)}`), what(m) && make('p', what(m)), going && m.yaw != null && make('p', `${going} ${compass(m.yaw)}.`),
    make('p', m.time ? `${when} ${dated(m.time)}.` : 'It isn\u2019t known when that was.'), open && where, open && note, open && row(go));
  if (!open) return;
  mine.trail = () => {
    const now = map.trails.marks.find(one => one.number === m.number) ?? m, away = elsewhere();
    where.textContent = away ? `The account is in the ${NAMES[state.dimension] ?? 'other dimension'}, so it can\u2019t fly here.` : now.blocks === null ? '' : `${number(now.blocks)} blocks away, ${about(now.seconds)}.`;
    where.hidden = !where.textContent;
    note.textContent = now.going ? 'It is on the way there.' : now.own ? 'Of the trail it follows now, so it goes there by itself later.' : '';
    note.hidden = !note.textContent;
    go.disabled = Boolean(mine.sent) || now.going || away;
  };
  go.addEventListener('click', async () => {
    mine.sent = go.disabled = true;
    const went = await order({do: 'split', number: m.number});
    mine.sent = false;
    trailsAsked = {};
    loadTrails();
    loadSplits();
    if (card !== mine) return;
    if (went) closeCard();
    else mine.trail();
  });
  mine.trail();
}

const NAMES = {overworld: 'Overworld', the_nether: 'Nether', the_end: 'End'};

function findRow(f) {
  const row = document.createElement('li'), button = document.createElement('button');
  const title = document.createElement('b'), where = document.createElement('span'), when = document.createElement('span');
  title.textContent = f.title;
  where.textContent = `${NAMES[f.dimension] ?? ''} ${number(f.x)}, ${number(f.z)}`;
  when.textContent = new Date(f.time).toLocaleString('en-GB', {day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit'}) + (f.score ? `, score ${f.score}` : '');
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

/** Whether to leave out land that is already searched. It begins as in the settings. */
function skipField(changed) {
  const input = make('input', '', {type: 'checkbox', checked: state?.skip !== false}), check = make('label', '', {className: 'check'});
  check.append(input, 'Leave out what is already searched');
  if (changed) input.addEventListener('change', changed);
  return {input, check};
}

function choice(options) {
  const at = make('select');
  at.append(...options.map(([value, text]) => new Option(text, value)));
  return at;
}

/** @param refused when nothing was started */
function goButton(text, body, refused) {
  const button = make('button', text, {className: 'main'});
  button.addEventListener('click', async () => {
    const bad = $('card').querySelector('input:invalid');
    if (bad) return bad.focus();
    button.disabled = true;
    const went = await order(body());
    button.disabled = false;
    if (went) closeCard();
    else refused?.();
  });
  return button;
}

const LIKELY = {
  LIKELY: 'A trail of old chunks likely runs here. We haven\u2019t seen this land yet.',
  MAYBE: 'Only a guess: a trail of old chunks may run here. About half of these are right.',
  GOES_ON: 'Only a guess: a trail of old chunks goes out here, and leads this way if it stays straight.',
  EITHER: 'Only a guess: a trail of old chunks goes one of two ways here, and both fit about as well.',
};

/** What was chosen last, so the next place begins with it. */
const plans = {after: 'SPIRAL', length: 10000, yaw: '180', list: false};

/** The travel menu: how to get there, what to do there, what it takes, and Start. Nothing flies before that is pressed. */
function place(x, z, find) {
  map.box = null;
  boxing(false);
  map.pin = {x, z};
  map.draw();
  const mine = card = {x, z}, away = elsewhere(), here = NAMES[state?.dimension] ?? 'other dimension';
  const likely = !find && LIKELY[map.likelyAt(x, z)], portal = !find && map.portalAt(x, z);
  let by = map.dimension === 'overworld' ? 'auto' : 'overworld', answer = null, failed = false;

  const ways = make('div', '', {className: 'ways'}), takes = make('div', '', {className: 'takes'}), more = make('div', '', {className: 'more'});
  ways.setAttribute('role', 'group');
  ways.setAttribute('aria-label', 'How to get there');
  // The nether is only a way to somewhere else.
  const names = map.dimension === 'overworld' ? [['auto', 'Automatic'], ['overworld', 'Overworld'], ['nether', 'Nether']] : [];
  const buttons = names.map(([name, text]) => {
    const button = make('button'), time = make('small');
    button.append(make('b', text), time);
    button.addEventListener('click', () => {
      by = name;
      draw();
    });
    ways.append(button);
    return {name, button, time};
  });

  const after = choice([['SPIRAL', 'Spiral'], ['CIRCLE', 'Circle and wait'], ['STRAIGHT', 'Fly straight on'], ['LANES', 'Lanes']]);
  after.value = plans.after;
  const length = make('input', '', {type: 'number', min: 100, max: 1600000, value: plans.length, inputMode: 'numeric', required: true});
  const way = choice([['180', 'North'], ['-90', 'East'], ['0', 'South'], ['90', 'West']]);
  way.value = plans.yaw;
  const gaps = gapFields(), skip = skipField(), lanes = [field('Length, in blocks', length), field('First lane goes', way)];
  more.append(...gaps, ...lanes, skip.check);
  length.addEventListener('input', () => { if (length.checkValidity()) plans.length = +length.value; });
  way.addEventListener('change', () => plans.yaw = way.value);
  after.addEventListener('change', () => {
    plans.after = after.value;
    draw();
  });

  const start = goButton('Start', () => {
    const body = {do: 'fly', x, z, by, after: after.value};
    if (by === 'auto') body.expect = answer.auto.by;
    if (after.value === 'SPIRAL' || after.value === 'LANES') Object.assign(body, {gap, all: !skip.input.checked});
    if (after.value === 'LANES') Object.assign(body, {length: Math.max(1, Math.round(length.value / 16)), yaw: +way.value});
    return body;
  }, () => mine.load());

  function draw() {
    // Which way it would take comes from the server, which looks again at Start.
    const taken = by === 'auto' ? answer?.auto.by : by, t = answer?.[taken], why = by === 'auto' && answer?.auto.why;
    for (const one of buttons) {
      const a = answer?.[one.name === 'auto' ? answer.auto.by : one.name];
      one.button.setAttribute('aria-pressed', one.name === by);
      one.time.textContent = a?.known ? one.name === 'auto' ? NAMES[answer.auto.by === 'nether' ? 'the_nether' : 'overworld'] : about(a.seconds) : answer || failed ? '\u2013' : '\u2026';
    }
    const pattern = after.value === 'SPIRAL' || after.value === 'LANES';
    more.hidden = !pattern;
    for (const one of lanes) one.hidden = after.value !== 'LANES';
    // Hidden fields that are wrong would hold Start back.
    length.disabled = after.value !== 'LANES';
    start.disabled = taken === 'overworld' ? away : !t || Boolean(t.refused);
    takes.replaceChildren(...(map.dimension === 'overworld' ? [why && make('p', spaced(why), {className: 'why'}), ...supplies(t, taken, failed)] : []).filter(Boolean));
  }

  mine.load = async () => {
    if (map.dimension !== 'overworld') return;
    let now = null;
    try { now = await ask(`/api/travel?x=${x}&z=${z}`); } catch { /* said below */ }
    // Another card may be open by now.
    if (card !== mine) return;
    failed = !now;
    answer = now ?? answer;
    draw();
  };

  show(find ? find.title : `${number(x)}, ${number(z)}`, portal && make('p', `Nether portal, seen ${new Date(portal.seen).toLocaleDateString([], {day: 'numeric', month: 'long', year: 'numeric'})}`), likely && make('p', likely), find && make('p', `${number(find.x)}, ${number(find.y)}, ${number(find.z)}`), find && make('p', find.why),
    names.length > 0 && ways, away && make('p', `The account is in the ${here}, so it can\u2019t fly here.`), field('When it\u2019s there', after), more, takes, make('div', '', {className: 'start'}));
  $('card').querySelector('.start').append(start);
  draw();
  mine.load();
}

/** What a way takes, next to what the account has. */
function supplies(t, by, failed) {
  if (!t) return [make('p', failed ? 'No contact with the server.' : 'Counting\u2026')];
  const nether = by === 'nether';
  const verdict = nether && t.refused && !t.refused.startsWith('Something is missing') ? make('p', spaced(t.refused), {className: 'no'})
    : t.known && t.needs.length ? make('p', t.enough ? 'It has enough for this.' : nether ? 'Something is missing for this trip.' : 'That probably won\u2019t last.', {className: t.enough ? 'yes' : 'no'}) : null;
  if (!t.known) return [verdict ?? make('p', 'What it takes can be worked out when the account is in the overworld.')];
  return [make('p', `${number(t.blocks)} blocks. ${spaced(t.text)}`), verdict, nether && !t.refused && t.careful && make('p', 'Careful: ' + t.careful), needsList(t.needs),
    nether && t.noBlocks && make('p', 'It has no plain blocks. When the obsidian is gone down there, it can\u2019t build a way back. Bring a stack of cobblestone.'),
    nether && make('small', `\u201cUsually\u201d is from four real trips, the longest ${number(t.tried)} blocks.`)];
}

const ALWAYS = ['Rockets', 'Elytra durability', 'Elytras, counted as new ones'];
/** What is missing and what flying takes. The rest opens with a press. */
function needsList(needs) {
  const at = make('div', '', {className: 'takes'}), first = n => !n.enough || n.chests || ALWAYS.includes(n.name), rest = needs.filter(n => !first(n));
  if (!needs.length) return null;
  const list = some => {
    const ul = make('ul', '', {className: 'needs'});
    ul.append(...some.map(n => {
      const li = make('li', '', {className: n.enough ? 'good' : 'bad'});
      li.append(make('span', n.name), make('b', `has ${number(n.have)}, needs ${number(n.need)}`));
      if (n.chests) li.append(make('small', `and ${number(n.chests)} ender chests for ${number(n.mined)} more. It lands and mines some of them first`));
      if (!n.enough) li.append(make('small', `${number(n.need - n.have)} missing` + (n.boxed ? `, ${number(n.boxed)} in shulker boxes` : '')));
      return li;
    }));
    return ul;
  };
  at.append(list(needs.filter(first)));
  if (rest.length) {
    const more = make('details', '', {open: plans.list});
    more.append(make('summary', `${rest.length} more that it has enough of`), list(rest));
    more.addEventListener('toggle', () => plans.list = more.open);
    at.append(more);
  }
  return at;
}

function boxCard(b) {
  const box = {x1: Math.round(Math.min(b.x1, b.x2)), z1: Math.round(Math.min(b.z1, b.z2)), x2: Math.round(Math.max(b.x1, b.x2)), z2: Math.round(Math.max(b.z1, b.z2))};
  const text = make('p', 'Working out the time\u2026'), takes = make('div', '', {className: 'takes'});
  let mine = 0, timer;
  const later = () => { clearTimeout(timer); timer = setTimeout(estimate, 300); }, skip = skipField(later);
  const estimate = async () => {
    const now = ++mine;
    try {
      const answer = await ask(`/api/estimate?x1=${box.x1}&z1=${box.z1}&x2=${box.x2}&z2=${box.z2}&gap=${gap}&all=${!skip.input.checked}`);
      if (now !== mine) return;
      const left = Math.round(answer.left * 100), known = answer.left > 0.999 ? 'All of it is already searched, so there is nothing to fly.' : left > 0 ? `Searched land is left out, ${left} % of the way.` : '';
      text.textContent = answer.seconds == null ? 'The time can\u2019t be worked out.' : answer.left > 0.999 ? known : `Takes ${about(answer.seconds)}, without the way there. ${known} ${answer.reading ? 'It is still reading the map, so that can become less.' : ''} ${spaced(answer.text ?? '')}`.replace(/ +/g, ' ');
      takes.replaceChildren(...[answer.left <= 0.999 && answer.needs && needsList(answer.needs)].filter(Boolean));
    } catch { text.textContent = 'The time can\u2019t be worked out right now.'; }
  };
  const away = elsewhere();
  const go = goButton('Search this box', () => ({do: 'box', ...box, gap, all: !skip.input.checked}));
  go.disabled = away;
  show('Search a box', make('p', `${number(box.x2 - box.x1)} by ${number(box.z2 - box.z1)} blocks`), make('p', `From ${number(box.x1)}, ${number(box.z1)} to ${number(box.x2)}, ${number(box.z2)}`),
    ...gapFields(later), skip.check, text, takes,
    away && make('p', `The account is in the ${NAMES[state.dimension] ?? 'other dimension'}, so it can\u2019t fly here.`),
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
    const scale = sameArea(state.dimension);
    if (state.dimension) setDimension(state.dimension);
    followed = state.dimension;
    map.goTo(state.x, state.z, scale);
  }
}

const SCALES = {overworld: 1, the_nether: 8};
/** Where the bot is in this dimension, or the matching place on the other side of a portal. Null when neither is known. */
function botIn(dimension) {
  const s = state;
  if (!s || s.inQueue || s.x == null || s.z == null) return null;
  if (s.dimension === dimension) return {x: s.x, z: s.z};
  const by = SCALES[s.dimension] / SCALES[dimension];
  return by ? {x: s.x * by, z: s.z * by} : null;
}

/** Blocks for each pixel that show as much of the world in another dimension. */
const sameArea = name => map.scale * (SCALES[map.dimension] ?? 1) / (SCALES[name] ?? 1);

/** Chosen by hand: the same area in the other dimension, with the bot in the middle. */
function pickDimension(name) {
  const at = botIn(name);
  // Not so far out or close that the bot is lost in a whole world or in one chunk.
  const by = SCALES[name] ?? 1, scale = Math.min(40 / by, Math.max(1 / by, sameArea(name)));
  setDimension(name);
  if (at) map.goTo(at.x, at.z, scale);
}

function setDimension(name) {
  if (!NAMES[name] || map.dimension === name) return;
  map.dimension = name;
  map.route = [];
  map.likely = [];
  map.portals = [];
  map.trails = MapView.NO_TRAILS;
  map.remembered = null;
  rememberedAsked++;
  portalsAsked = {};
  trailsAsked = {};
  lastLikely = lastTrails = '';
  for (const one of document.querySelectorAll('[data-dimension]')) one.setAttribute('aria-pressed', one.dataset.dimension === name);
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

let colorTimer;
/** The list and the dots beside it. */
function showColors(colors) {
  for (const [name, color] of Object.entries(colors)) document.documentElement.style.setProperty('--on-map-' + name, color);
  for (const input of document.querySelectorAll('[data-color]')) if (input.value !== colors[input.dataset.color]) input.value = colors[input.dataset.color];
  $('colors-reset').disabled = Object.keys(colors).every(name => colors[name] === MapView.COLORS[name]);
}

/** Only what differs from the usual is kept, in this browser. */
function setColors(wanted) {
  const own = Object.fromEntries(Object.entries(wanted ?? {}).filter(([name, color]) => MapView.COLORS[name] && /^#[0-9a-f]{6}$/.test(color) && color !== MapView.COLORS[name]));
  map.paintWith(own);
  showColors(map.colors);
  localStorage.setItem('colors', JSON.stringify(own));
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
  for (const one of document.querySelectorAll('[data-dimension]')) one.addEventListener('click', () => pickDimension(one.dataset.dimension));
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
      if (box.dataset.layer === 'portals') loadPortals();
      if (box.dataset.layer === 'trails') loadTrails();
      if (box.dataset.layer === 'remembered') loadRemembered();
      map.draw();
    });
  }
  for (const input of document.querySelectorAll('[data-color]')) input.addEventListener('input', () => {
    const colors = Object.fromEntries([...document.querySelectorAll('[data-color]')].map(one => [one.dataset.color, one.value]));
    // The picker sends many while it is dragged, and each of them draws the map again.
    clearTimeout(colorTimer);
    showColors(colors);
    colorTimer = setTimeout(() => setColors(colors), 120);
  });
  $('colors-reset').addEventListener('click', () => {
    clearTimeout(colorTimer);
    setColors({});
  });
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
  $('job-show').addEventListener('click', toJob);
  // Open from the start where there is room for it.
  $('job-more').open = (localStorage.getItem('job-more') ?? String(window.innerWidth > 760)) === 'true';
  $('job-more').addEventListener('toggle', () => localStorage.setItem('job-more', $('job-more').open));
  $('kept').open = localStorage.getItem('kept') === 'true';
  $('kept').addEventListener('toggle', () => localStorage.setItem('kept', $('kept').open));
  $('days').addEventListener('toggle', loadDays);
  $('splits').addEventListener('toggle', loadSplits);
  $('splits-more').addEventListener('click', () => {
    allSplits = !allSplits;
    loadSplits();
  });
  $('trip-stop').addEventListener('click', () => {
    $('trip-sure').hidden = false;
    $('trip-no').focus();
  });
  $('trip-yes').addEventListener('click', () => {
    $('trip-sure').hidden = true;
    order({do: 'stop-trip'});
  });
  $('trip-no').addEventListener('click', () => $('trip-sure').hidden = true);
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
  $('nether-form').addEventListener('submit', e => {
    e.preventDefault();
    order({do: 'nether-from', blocks: +$('nether-from').value});
  });
  $('searched-form').addEventListener('submit', e => {
    e.preventDefault();
    order({do: 'searched-for', months: +$('searched-for').value});
  });
  $('discord-form').addEventListener('submit', e => {
    e.preventDefault();
    order({do: 'discord-from', score: +$('discord-from').value});
  });
  for (const one of document.querySelectorAll('[data-switch]')) one.addEventListener('change', async () => {
    one.dataset.sent = '1'; // what the site asked before this doesn't change it back
    if (!await order({do: one.dataset.switch, on: one.checked})) one.checked = !one.checked;
    setTimeout(() => delete one.dataset.sent, 500);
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
  if (ticks % 5 === 4) card?.load?.();
  if (ticks % 15 === 0) loadLeads();
  if (ticks % 15 === 1) {
    loadToday();
    loadDays();
  }
  if (ticks % 5 === 1) loadSplits();
  if (ticks % 15 === 3) loadLikely();
  if (ticks % 5 === 3) loadPortals();
  if (ticks % 5 === 4) loadTrails();
  if (ticks % 15 === 7) loadRemembered();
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
  const lines = [['Flown', `${number(t.blocks)} blocks`], ['Finds', number(t.finds)], ['Durability lost', number(t.wear) + (t.elytras ? `, ${t.elytras} used up` : '')], ['Rockets used', number(t.rockets)], ['Left the server', `${number(t.left)} ${t.left === 1 ? 'time' : 'times'}`]];
  if (t.lasts != null) lines.push(['Elytras last about', `${time(t.lasts)} more`]);
  $('today-list').replaceChildren(...lines.map(([name, value]) => {
    const at = make('li', '');
    at.append(make('span', name), make('b', value));
    return at;
  }));
}

/** Only when they are open, and then once with each look at today. */
const loadDays = () => quietly(async () => {
  if (!$('days').open) return;
  const {days} = await ask('/api/days');
  $('days-list').hidden = !days.length;
  const day = (at, more) => new Date(at).toLocaleString('en-GB', {day: 'numeric', month: 'short', ...more});
  $('days-rows').replaceChildren(...days.map(d => {
    const row = make('tr');
    row.append(...[day(d.from, {hour: '2-digit', minute: '2-digit'}), number(d.blocks), number(d.finds), number(d.elytras), number(d.rockets)].map(text => make('td', text)));
    return row;
  }));
  $('days-text').textContent = days.length ? `Elytras are those used up. Nothing is known from before ${day(days.at(-1).from, {year: 'numeric'})}. Days are kept for a year.`
    : 'None yet. Days are kept from now on, for a year. Today is the first one, and shows up here when it is over.';
});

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
      following: () => following,
      cursor: (x, z) => $('cursor').textContent = `${number(x)}, ${number(z)}`,
      picked: place,
      pickedLead: leadCard,
      pickedTrail: trailCard,
      boxed: b => { boxing(false); boxCard(b); },
      loggedOut: showLogin,
    });
    try { Object.assign(map.layers, JSON.parse(localStorage.getItem('layers') ?? '{}')); } catch { /* the usual ones then */ }
    let colors = {};
    try { colors = JSON.parse(localStorage.getItem('colors') ?? '{}'); } catch { /* the usual ones then */ }
    setColors(colors);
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
