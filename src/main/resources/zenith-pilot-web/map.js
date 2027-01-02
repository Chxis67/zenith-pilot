'use strict';

/** The map itself: tiles, lines and dots on one canvas, moved with mouse, fingers or keys. */
class MapView {
  static TILE = 256;
  static FIRST = 1;
  static LAST = 14;
  static CLOSEST = 0.12;
  static FURTHEST = 20000;
  /** Two more than a browser's connections, so the next ones are ready. They let the state and orders go first. */
  static LOADS = 8;
  /** Device pixels around the picture of the lines and dots, so there is something to move into view. */
  static MARGIN = 256;
  static NONE = [];
  static NO_TRAILS = {lines: [], marks: []};
  /** The usual ones. Those of chunks have to be the same as in SavedWorldMap.ageColor, which draws them into the tiles. */
  static COLORS = {fresh: '#4f8cff', old: '#e5343f', ancient: '#4fb04a', portals: '#e01bff', remembered: '#2dd4bf', likely: '#ff6b74', trails: '#bef264', route: '#ffffff', plan: '#fda4af', job: '#fb923c', goal: '#22d3ee', finds: '#facc15', leads: '#c084fc', bot: '#f43f5e'};

  constructor(canvas, events) {
    this.canvas = canvas;
    this.events = events;
    this.g = canvas.getContext('2d');
    this.x = 0;
    this.z = 0;
    this.scale = 4; // blocks per CSS pixel
    this.dimension = 'overworld';
    this.layers = {terrain: true, fresh: false, old: true, ancient: true, portals: true, remembered: false, likely: true, trails: true, route: true, plan: true, job: true, goal: true, finds: true, leads: true};
    this.account = null;
    this.colors = {...MapView.COLORS};
    this.tint = '';
    this.portals = []; // chunk x, chunk z and the second it was seen, one after the other
    this.remembered = null; // rows of land it knows for flying through the nether, and how many chunks wide a square of it is
    this.likely = [];
    this.trails = MapView.NO_TRAILS;
    this.route = [];
    this.plan = [];
    this.finds = [];
    this.leads = []; // of the dimension in leadsDimension
    this.pin = null;
    this.job = null; // the shape of what it works on, in the dimension of the plan
    this.goal = null; // where the account was sent
    this.box = null;
    this.boxing = false;
    this.tiles = new Map();
    this.lists = new Map();
    this.loading = 0;
    this.about = [];
    this.shown = null; // the picture of the lines and dots, in strips
    this.fresh = [];
    if (window.Worker && window.OffscreenCanvas) {
      this.worker = new Worker('/marks.js');
      this.worker.onmessage = e => {
        this.next = {...this.marksAsked, strips: e.data};
        this.fresh = [...e.data];
        this.draw();
      };
      this.worker.onerror = () => {
        this.worker = null;
        this.draw();
      };
    }
    this.pointers = new Map();
    this.listen();
    new ResizeObserver(() => this.resize()).observe(canvas);
    this.resize();
  }

  resize() {
    const ratio = window.devicePixelRatio || 1, width = this.canvas.clientWidth, height = this.canvas.clientHeight;
    if (ratio === this.ratio && width === this.width && height === this.height) return;
    [this.ratio, this.width, this.height] = [ratio, width, height];
    this.canvas.width = Math.round(width * ratio);
    this.canvas.height = Math.round(height * ratio);
    this.moved();
    this.paint(); // at once, since a canvas that changes size is empty
  }

  // Places

  toX(x) { return (x - this.x) / this.scale + this.width / 2; }
  toY(z) { return (z - this.z) / this.scale + this.height / 2; }
  blockX(px) { return (px - this.width / 2) * this.scale + this.x; }
  blockZ(py) { return (py - this.height / 2) * this.scale + this.z; }

  view() { return {x1: this.blockX(0), z1: this.blockZ(0), x2: this.blockX(this.width), z2: this.blockZ(this.height)}; }

  goTo(x, z, scale) {
    this.x = x;
    this.z = z;
    if (scale) this.scale = scale;
    this.moved();
  }

  /** The room that the buttons take on each side. */
  margins() { return {left: 24, right: 72, top: this.width < 500 ? 116 : 70, bottom: 56}; }

  /** Everything from here to there in view, with room for the buttons. */
  fit(x1, z1, x2, z2) {
    const {left, right, top, bottom} = this.margins();
    const scale = Math.min(MapView.FURTHEST, Math.max((x2 - x1) / Math.max(80, this.width - left - right), (z2 - z1) / Math.max(80, this.height - top - bottom), 1));
    this.goTo((x1 + x2) / 2 + (right - left) / 2 * scale, (z1 + z2) / 2 - (top - bottom) / 2 * scale, scale);
  }

  zoom(by, px = this.width / 2, py = this.height / 2) {
    const x = this.blockX(px), z = this.blockZ(py);
    this.scale = Math.min(MapView.FURTHEST, Math.max(MapView.CLOSEST, this.scale * by));
    this.x = x - (px - this.width / 2) * this.scale;
    this.z = z - (py - this.height / 2) * this.scale;
    this.moved();
  }

  moved() {
    const edge = 30e6;
    this.x = Math.min(edge, Math.max(-edge, this.x));
    this.z = Math.min(edge, Math.max(-edge, this.z));
    this.events.moved?.();
    this.draw();
  }

  /** Chunks get their new colour here and not on the server, so its tiles and the browser's copies of them stay as they are. */
  paintWith(colors) {
    this.colors = {...MapView.COLORS, ...colors};
    this.tint = ['fresh', 'old', 'ancient'].map(name => this.colors[name]).join();
    this.draw();
  }

  // Tiles

  level() { return Math.min(MapView.LAST, Math.max(MapView.FIRST, Math.round(Math.log2(this.scale / this.ratio)))); }

  /** The tiles from here to there on a level. */
  range(level, more = 0) {
    const size = MapView.TILE * 2 ** level, v = this.view();
    return {x1: Math.floor(v.x1 / size) - more, z1: Math.floor(v.z1 / size) - more, x2: Math.ceil(v.x2 / size) - 1 + more, z2: Math.ceil(v.z2 / size) - 1 + more};
  }

  /** Which tiles there are around the view, each with a stamp that changes when the tile does. */
  list(level) {
    const name = this.dimension + '/' + level, now = performance.now(), r = this.range(level);
    let list = this.lists.get(name);
    if (!list) this.lists.set(name, list = {tiles: new Map(), range: {x1: 0, z1: 0, x2: -1, z2: -1}, asked: 0, wait: 0});
    const l = list.range, whole = r.x1 >= l.x1 && r.z1 >= l.z1 && r.x2 <= l.x2 && r.z2 <= l.z2;
    if (!list.busy && now > list.wait && (!whole || now - list.asked > this.patience())) this.loadList(list, level);
    return list;
  }

  /** The ground near the account changes all the time, the rest hardly ever. */
  patience() {
    const a = this.account, v = this.view();
    const near = a && a.online && a.dimension === this.dimension && a.x > v.x1 - 400 && a.x < v.x2 + 400 && a.z > v.z1 - 400 && a.z < v.z2 + 400;
    return near ? 4000 : 60000;
  }

  async loadList(list, level) {
    const seen = this.range(level), more = Math.ceil(Math.max(seen.x2 - seen.x1, seen.z2 - seen.z1) / 4) + 1, r = this.range(level, more);
    list.busy = true;
    list.asked = performance.now();
    try {
      const answer = await fetch(`/api/tiles?dimension=${this.dimension}&level=${level}&x1=${r.x1}&z1=${r.z1}&x2=${r.x2}&z2=${r.z2}`);
      if (answer.status === 401) this.events.loggedOut?.();
      if (!answer.ok) throw new Error();
      const all = (await answer.json()).tiles;
      list.tiles = new Map();
      for (let i = 0; i < all.length; i += 3) list.tiles.set(all[i] + '/' + all[i + 1], all[i + 2]);
      list.range = r;
    } catch {
      list.wait = performance.now() + 2000;
    }
    list.busy = false;
    this.draw();
  }

  name(kind, level, x, z) {
    const show = (this.layers.fresh ? 1 : 0) + (this.layers.old ? 2 : 0) + (this.layers.ancient ? 4 : 0);
    return `/tile/${kind}/${this.dimension}/${level}/${x}/${z}.png?${kind === 'ages' ? `show=${show}&` : ''}v=`;
  }

  async load({name, stamp}) {
    const tile = this.tiles.get(name) ?? {image: null, stamp: null, wait: 0};
    this.tiles.set(name, tile);
    tile.busy = true;
    const tint = this.tint, colors = this.colors;
    this.loading++;
    try {
      const answer = await fetch(name + stamp, {priority: 'low'});
      if (answer.status === 401) this.events.loggedOut?.();
      if (!answer.ok) throw new Error();
      const image = answer.status === 200 ? await createImageBitmap(name.startsWith('/tile/ages/') ? await recolored(answer, colors) : await answer.blob()) : null;
      tile.image?.close();
      tile.image = image;
      tile.stamp = stamp;
      tile.tint = tint;
    } catch {
      tile.wait = performance.now() + 2000;
    }
    tile.busy = false;
    this.loading--;
    const most = Math.max(400, this.inView + 100);
    for (const [other, old] of this.tiles) {
      if (this.tiles.size <= most) break;
      if (old.busy) continue;
      old.image?.close();
      this.tiles.delete(other);
    }
    this.loadNext();
    this.draw();
  }

  /** Only what is in view now is in line, so nothing is loaded for a place already left. */
  loadNext() {
    while (this.loading < MapView.LOADS && this.wanted.length) this.load(this.wanted.shift());
  }

  /** Puts a tile in line if there is a newer one, and gives what is here now. The lowest order goes first, then the middle of the view. */
  want(kind, level, x, z, list, order) {
    const name = this.name(kind, level, x, z), stamp = list.tiles.get(x + '/' + z), tile = this.tiles.get(name);
    this.inView++;
    if (tile) {
      this.tiles.delete(name);
      this.tiles.set(name, tile); // the least used is always first
    }
    if (stamp && (tile?.stamp !== stamp || kind === 'ages' && tile.tint !== this.tint) && !tile?.busy && !(tile?.wait > performance.now())) {
      const size = MapView.TILE * 2 ** level;
      this.wanted.push({name, stamp, order: order * 1e9 + Math.hypot((x + .5) * size - this.x, (z + .5) * size - this.z)});
    }
    return tile;
  }

  drawTiles(kind) {
    const g = this.g, level = this.level(), size = MapView.TILE * 2 ** level, list = this.list(level), l = list.range, r = this.range(level);
    const up = Math.min(MapView.LAST, level + 3);
    if (up > level) { // a few tiles that cover everything, to stand in for the rest
      const rough = this.list(up), all = this.range(up);
      for (let z = all.z1; z <= all.z2; z++) for (let x = all.x1; x <= all.x2; x++) this.want(kind, up, x, z, rough, 0);
    }
    g.imageSmoothingEnabled = false;
    // Whole device pixels, so there are no gaps between tiles.
    const snap = n => Math.round(n * this.ratio) / this.ratio;
    for (let z = r.z1 - 1; z <= r.z2 + 1; z++) for (let x = r.x1 - 1; x <= r.x2 + 1; x++) {
      const seen = x >= r.x1 && z >= r.z1 && x <= r.x2 && z <= r.z2, tile = this.want(kind, level, x, z, list, seen ? 1 : 2);
      if (!seen) continue;
      const nothing = x >= l.x1 && z >= l.z1 && x <= l.x2 && z <= l.z2 && !list.tiles.has(x + '/' + z);
      if (nothing) continue;
      const left = snap(this.toX(x * size)), top = snap(this.toY(z * size));
      const right = snap(this.toX((x + 1) * size)), bottom = snap(this.toY((z + 1) * size));
      if (tile?.image) g.drawImage(tile.image, left, top, right - left, bottom - top);
      else this.drawFrom(kind, level, x, z, left, top, right - left, bottom - top);
    }
  }

  /** Until a tile is here, a part of one from further away or four closer ones stand in for it. */
  drawFrom(kind, level, x, z, left, top, width, height) {
    for (let up = 1; up <= 4 && level + up <= MapView.LAST; up++) {
      const parts = 2 ** up, px = Math.floor(x / parts), pz = Math.floor(z / parts);
      const tile = this.tiles.get(this.name(kind, level + up, px, pz));
      if (!tile?.image) continue;
      const w = tile.image.width / parts, h = tile.image.height / parts;
      this.g.drawImage(tile.image, (x - px * parts) * w, (z - pz * parts) * h, w, h, left, top, width, height);
      return;
    }
    if (level > MapView.FIRST) for (let i = 0; i < 4; i++) {
      const tile = this.tiles.get(this.name(kind, level - 1, x * 2 + i % 2, z * 2 + (i >> 1)));
      if (tile?.image) this.g.drawImage(tile.image, left + i % 2 * width / 2, top + (i >> 1) * height / 2, width / 2, height / 2);
    }
  }

  // Drawing

  draw() {
    if (this.waiting) return;
    this.waiting = true;
    requestAnimationFrame(() => {
      this.waiting = false;
      this.paint();
    });
  }

  paint() {
    const g = this.g;
    if (this.fresh.length) this.takeStrip();
    g.setTransform(this.ratio, 0, 0, this.ratio, 0, 0);
    g.fillStyle = '#111318';
    g.fillRect(0, 0, this.width, this.height);
    this.wanted = [];
    this.inView = 0;
    if (this.layers.terrain) this.drawTiles('terrain');
    if (this.layers.fresh || this.layers.old || this.layers.ancient) this.drawTiles('ages');
    this.wanted.sort((a, b) => a.order - b.order);
    this.loadNext();
    this.drawGrid();
    const a = this.account, here = a && !a.inQueue && a.dimension === this.dimension && a.x !== null;
    this.drawLinesAndFinds(here && a.online ? a : null);
    g.lineJoin = g.lineCap = 'round';
    if (this.box) this.drawBox();
    if (this.pin) drawDot(g, this.place(0), this.pin.x, this.pin.z, 6, '#f43f5e');
    if (this.goal && this.layers.goal) this.drawGoal(a);
    if (here) this.drawAccount(a);
    else this.drawOtherSide(a);
  }

  /** The first time a strip is drawn it goes to the graphics card, which takes a while. So that's one each frame, under all the rest. */
  takeStrip() {
    this.g.drawImage(this.fresh.shift(), 0, 0);
    this.draw();
    if (this.fresh.length) return;
    this.shown?.strips.forEach(strip => strip.close());
    this.shown = this.next;
    this.marksBusy = false;
  }

  place(margin) { return {x: this.x, z: this.z, scale: this.scale, width: this.width, height: this.height, ratio: this.ratio, margin}; }

  /** The worker makes a picture of them. Until the next one is here, the last one moves along with the map. */
  drawLinesAndFinds(a) {
    if (!this.width || !this.height) return;
    const plan = this.layers.plan && this.planDimension === this.dimension;
    const leads = this.shownLeads(), job = this.layers.job && this.planDimension === this.dimension ? this.job : null;
    const about = [job, this.dimension, this.layers.portals && this.portals, this.layers.remembered && this.remembered, this.layers.likely && this.likely, this.layers.trails && this.trails, this.layers.route && this.route, plan && this.plan, plan && a?.x, plan && a?.z, this.layers.finds && this.finds, leads, this.colors];
    const isNew = about.some((one, i) => one !== this.about[i]);
    const marks = () => ({
      colors: this.colors,
      job,
      portals: this.layers.portals ? this.portals : [],
      remembered: this.layers.remembered ? this.remembered : null,
      likely: this.layers.likely ? this.likely : [],
      trails: this.layers.trails ? this.trails : MapView.NO_TRAILS,
      route: this.layers.route ? this.route : [],
      plan: !plan ? [] : a ? this.ahead(a) : this.plan,
      finds: this.layers.finds ? this.finds.filter(f => f.dimension === this.dimension).map(f => ({x: f.x, z: f.z, big: f.big})) : [],
      leads: leads.map(l => ({x: l.x, z: l.z, yaw: l.yaw, good: l.good})),
    });
    if (!this.worker) return drawMarks(this.g, this.place(0), marks());
    const view = this.place(MapView.MARGIN), asked = this.marksAsked;
    if (!this.marksBusy && (isNew || Object.keys(view).some(k => view[k] !== asked[k]))) {
      this.worker.postMessage(isNew ? {view, marks: marks()} : {view});
      this.marksBusy = true;
      this.marksAsked = {...view, dimension: this.dimension};
      this.about = about;
    }
    const m = this.shown, g = this.g;
    if (m?.dimension !== this.dimension) return;
    const grow = m.scale / this.scale * this.ratio / m.ratio;
    const left = this.toX(m.x) * this.ratio - (m.width / 2 * m.ratio + m.margin) * grow, top = this.toY(m.z) * this.ratio - (m.height / 2 * m.ratio + m.margin) * grow;
    g.setTransform(1, 0, 0, 1, 0, 0);
    g.imageSmoothingEnabled = grow !== 1;
    let y = 0;
    for (const strip of m.strips) {
      const from = Math.round(top + y * grow), to = Math.round(top + (y += strip.height) * grow);
      g.drawImage(strip, Math.round(left), from, strip.width * grow, to - from);
    }
    g.setTransform(this.ratio, 0, 0, this.ratio, 0, 0);
  }

  /** How sure it is that a trail runs here between the flights, or null. */
  likelyAt(x, z) {
    let best = 12 * this.scale, kind = null;
    if (this.layers.likely) for (const [x1, z1, x2, z2, one] of this.likely) {
      const dx = x2 - x1, dz = z2 - z1, t = Math.min(1, Math.max(0, ((x - x1) * dx + (z - z1) * dz) / (dx * dx + dz * dz || 1)));
      const far = Math.hypot(x1 + t * dx - x, z1 + t * dz - z);
      if (far < best) [best, kind] = [far, one];
    }
    return kind;
  }

  /** The nearest chunk with a nether portal, when that is on or right beside this place, or null. */
  portalAt(x, z) {
    const all = this.portals;
    let best = 8 * this.scale, found = null;
    if (this.layers.portals) for (let i = 0; i < all.length; i += 3) {
      const west = all[i] * 16, north = all[i + 1] * 16;
      const far = Math.hypot(Math.max(west - x, 0, x - west - 16), Math.max(north - z, 0, z - north - 16));
      if (far < best) [best, found] = [far, {x: west + 8, z: north + 8, seen: all[i + 2] * 1000}];
    }
    return found;
  }

  shownLeads() { return this.layers.leads && this.leadsDimension === this.dimension ? this.leads : MapView.NONE; }

  /** The plan is asked for now and then, so its first part may be flown already. */
  ahead(a) {
    const p = this.plan;
    let best = Infinity, from = 0, x = a.x, z = a.z;
    for (let i = 0; i + 3 < p.length && i < 80; i += 2) {
      const dx = p[i + 2] - p[i], dz = p[i + 3] - p[i + 1], t = Math.min(1, Math.max(0, ((a.x - p[i]) * dx + (a.z - p[i + 1]) * dz) / (dx * dx + dz * dz || 1)));
      const far = Math.hypot(p[i] + t * dx - a.x, p[i + 1] + t * dz - a.z);
      if (far < best) [best, from, x, z] = [far, i + 2, p[i] + t * dx, p[i + 1] + t * dz];
    }
    return best < 300 ? [a.x, a.z, x, z, ...p.slice(from)] : p;
  }

  /** How much a place of that dimension has to be multiplied by here, or NaN when the two have nothing to do with each other. */
  factor(dimension) {
    const scales = {overworld: 1, the_nether: 8};
    return dimension === this.dimension ? 1 : scales[dimension] / scales[this.dimension];
  }

  /** A target, a line to it from the account, and how far it is. */
  drawGoal(a) {
    const g = this.g, to = this.goal, by = this.factor(to.dimension), from = a && !a.inQueue && a.x !== null ? this.factor(a.dimension) : NaN;
    if (!by) return;
    const x = to.x * by, z = to.z * by, px = this.toX(x), py = this.toY(z), color = this.colors.goal;
    if (from && !to.there) drawLine(g, this.place(0), [a.x * from, a.z * from, x, z], color, 1.5);
    if (px < -200 || py < -60 || px > this.width + 200 || py > this.height + 60) return;
    for (const [style, width] of [['rgba(0,0,0,.7)', 6], [color, 3]]) {
      g.strokeStyle = style;
      g.lineWidth = width;
      g.beginPath();
      g.arc(px, py, 11, 0, 7);
      g.stroke();
    }
    drawDot(g, this.place(0), x, z, 4, color);
    g.font = '600 13px system-ui, sans-serif';
    g.textAlign = 'center';
    g.lineWidth = 4;
    g.strokeStyle = 'rgba(0,0,0,.8)';
    g.fillStyle = '#fff';
    const text = to.text || 'Goal', y = py + (py > this.height - 60 ? -20 : 30), half = g.measureText(text).width / 2 + 8;
    const middle = px > 0 && px < this.width ? Math.max(half, Math.min(this.width - half, px)) : px;
    g.strokeText(text, middle, y);
    g.fillText(text, middle, y);
    g.textAlign = 'left';
  }

  /** Faint, where it would be on the other side of a portal. */
  drawOtherSide(a) {
    const by = this.factor(a?.dimension);
    if (!by || a.inQueue || a.x === null) return;
    this.g.globalAlpha = .55;
    this.drawAccount({...a, x: a.x * by, z: a.z * by});
    this.g.globalAlpha = 1;
  }

  /** Where an account outside the map is shown: at the edge, on the way to it. Null when it is in view. */
  edge(px, py) {
    if (px >= 0 && py >= 0 && px <= this.width && py <= this.height) return null;
    const {left, right, top, bottom} = this.margins();
    const x = (left + this.width - right) / 2, y = (top + this.height - bottom) / 2, dx = px - x, dy = py - y;
    const wide = Math.max(10, (this.width - left - right) / 2), high = Math.max(10, (this.height - top - bottom) / 2);
    const part = Math.min(wide / Math.abs(dx || 1e-9), high / Math.abs(dy || 1e-9));
    return {x: x + dx * part, y: y + dy * part, turn: Math.atan2(dx, -dy)};
  }

  drawAccount(a) {
    const g = this.g, px = this.toX(a.x), py = this.toY(a.z), edge = this.edge(px, py);
    g.save();
    g.translate(edge ? edge.x : px, edge ? edge.y : py);
    if (edge) {
      g.beginPath();
      g.arc(0, 0, 21, 0, 7);
      g.fillStyle = 'rgba(22,24,31,.92)';
      g.fill();
      g.lineWidth = 2;
      g.strokeStyle = this.colors.bot;
      g.stroke();
    }
    // Yaw 0 looks south, and the arrow is drawn looking north. At the edge it points to where the account is.
    g.rotate(edge ? edge.turn : (a.yaw + 180) * Math.PI / 180);
    g.beginPath();
    g.moveTo(0, -13);
    g.lineTo(9, 10);
    g.lineTo(0, 5);
    g.lineTo(-9, 10);
    g.closePath();
    g.lineJoin = 'round';
    g.lineWidth = 6;
    g.strokeStyle = 'rgba(0,0,0,.6)';
    g.stroke();
    g.lineWidth = 3;
    g.strokeStyle = '#fff';
    g.stroke();
    g.fillStyle = a.online ? this.colors.bot : '#8a90a0';
    g.fill();
    g.restore();
  }

  drawBox() {
    const g = this.g, b = this.box;
    const x = this.toX(Math.min(b.x1, b.x2)), y = this.toY(Math.min(b.z1, b.z2));
    const w = Math.abs(b.x2 - b.x1) / this.scale, h = Math.abs(b.z2 - b.z1) / this.scale;
    g.fillStyle = 'rgba(244,63,94,.16)';
    g.fillRect(x, y, w, h);
    g.lineWidth = 2;
    g.strokeStyle = '#f43f5e';
    g.strokeRect(x, y, w, h);
  }

  drawGrid() {
    const g = this.g, v = this.view(), rough = this.scale * 160, ten = 10 ** Math.floor(Math.log10(rough));
    const step = [1, 2, 5, 10].map(n => n * ten).find(n => n >= rough);
    g.font = '11px system-ui, sans-serif';
    g.lineWidth = 1;
    const label = (text, x, y) => {
      g.strokeStyle = 'rgba(0,0,0,.75)';
      g.lineWidth = 3;
      g.strokeText(text, x, y);
      g.lineWidth = 1;
      g.fillStyle = 'rgba(236,238,244,.75)';
      g.fillText(text, x, y);
    };
    const color = n => n === 0 ? 'rgba(253,164,175,.45)' : 'rgba(255,255,255,.09)';
    const xs = [], zs = [];
    for (let x = Math.ceil(v.x1 / step) * step; x < v.x2; x += step) xs.push(x);
    for (let z = Math.ceil(v.z1 / step) * step; z < v.z2; z += step) zs.push(z);
    for (const x of xs) {
      g.strokeStyle = color(x);
      g.beginPath();
      g.moveTo(this.toX(x), 0);
      g.lineTo(this.toX(x), this.height);
      g.stroke();
    }
    for (const z of zs) {
      g.strokeStyle = color(z);
      g.beginPath();
      g.moveTo(0, this.toY(z));
      g.lineTo(this.width, this.toY(z));
      g.stroke();
    }
    g.textAlign = 'center';
    for (const x of xs) if (this.toX(x) > 40) label('X ' + short(x), this.toX(x), this.height - 40);
    g.textAlign = 'left';
    for (const z of zs) if (this.toY(z) > 70 && this.toY(z) < this.height - 60) label('Z ' + short(z), 6, this.toY(z) - 4);
  }

  // Hands

  listen() {
    const c = this.canvas, at = e => ({x: e.offsetX, y: e.offsetY});
    c.addEventListener('pointerdown', e => {
      if (e.button > 0) return;
      c.setPointerCapture(e.pointerId);
      this.pointers.set(e.pointerId, at(e));
      if (this.pointers.size === 1) {
        this.start = {...at(e), boxing: this.boxing || e.shiftKey};
        this.dragged = false;
      } else {
        this.dragged = true;
        if (this.start?.boxing) this.box = null;
        this.start = null;
      }
    });
    c.addEventListener('pointermove', e => {
      const now = at(e);
      this.events.cursor?.(this.blockX(now.x), this.blockZ(now.y));
      const before = this.pointers.get(e.pointerId);
      if (!before) return;
      if (this.pointers.size === 2) {
        const other = [...this.pointers].find(([id]) => id !== e.pointerId)[1];
        const was = Math.hypot(before.x - other.x, before.y - other.y), is = Math.hypot(now.x - other.x, now.y - other.y);
        const mx = (now.x + other.x) / 2, my = (now.y + other.y) / 2;
        this.pointers.set(e.pointerId, now);
        // While it follows the account, two fingers only zoom and the account stays in the middle.
        if (this.events.following?.()) {
          this.zoom(was / Math.max(is, 1));
          return;
        }
        this.x -= (now.x - before.x) / 2 * this.scale;
        this.z -= (now.y - before.y) / 2 * this.scale;
        this.events.dragged?.();
        this.zoom(was / Math.max(is, 1), mx, my);
        return;
      }
      if (!this.start) {
        this.pointers.set(e.pointerId, now);
        return;
      }
      if (!this.dragged && Math.hypot(now.x - this.start.x, now.y - this.start.y) < 6) return;
      this.dragged = true;
      if (this.start.boxing) {
        this.box = {x1: this.blockX(this.start.x), z1: this.blockZ(this.start.y), x2: this.blockX(now.x), z2: this.blockZ(now.y)};
        this.draw();
        return;
      }
      c.classList.add('dragging');
      this.pointers.set(e.pointerId, now);
      this.x -= (now.x - before.x) * this.scale;
      this.z -= (now.y - before.y) * this.scale;
      this.events.dragged?.();
      this.moved();
    });
    const up = e => {
      if (!this.pointers.delete(e.pointerId)) return;
      c.classList.remove('dragging');
      if (this.pointers.size || !this.start) return;
      const start = this.start;
      this.start = null;
      if (e.type === 'pointercancel') return;
      if (this.dragged) {
        if (start.boxing && this.box) this.events.boxed?.(this.box);
      } else if (!start.boxing) this.pick(start.x, start.y);
    };
    c.addEventListener('pointerup', up);
    c.addEventListener('pointercancel', up);
    c.addEventListener('wheel', e => {
      e.preventDefault();
      const lines = e.deltaMode === 1 ? 30 : 1;
      this.zoom(Math.exp(Math.max(-300, Math.min(300, e.deltaY * lines)) * 0.0016), e.offsetX, e.offsetY);
    }, {passive: false});
    c.addEventListener('keydown', e => {
      const step = 80 * this.scale;
      const move = {ArrowLeft: [-step, 0], ArrowRight: [step, 0], ArrowUp: [0, -step], ArrowDown: [0, step]}[e.key];
      if (move) {
        this.events.dragged?.();
        this.goTo(this.x + move[0], this.z + move[1]);
      } else if (e.key === '+' || e.key === '=') this.zoom(1 / 1.5);
      else if (e.key === '-') this.zoom(1.5);
      else if (e.key === 'Enter') this.pick(this.width / 2, this.height / 2);
      else return;
      e.preventDefault();
    });
  }

  pick(px, py) {
    let find = null, lead = null, mark = null, best = 16;
    if (this.layers.finds) for (const f of this.finds) {
      if (f.dimension !== this.dimension) continue;
      const far = Math.hypot(this.toX(f.x) - px, this.toY(f.z) - py);
      if (far < best) [find, best] = [f, far];
    }
    for (const l of this.shownLeads()) {
      const far = Math.hypot(this.toX(l.x) - px, this.toY(l.z) - py);
      if (far < best) [find, lead, best] = [null, l, far];
    }
    if (this.layers.trails) for (const m of this.trails.marks) {
      const far = Math.hypot(this.toX(m.x) - px, this.toY(m.z) - py);
      if (far < best) [find, lead, mark, best] = [null, null, m, far];
    }
    if (mark) return this.events.pickedTrail?.(mark);
    if (lead) return this.events.pickedLead?.(lead);
    // From far away beside it can be thousands of blocks, so the place is the portal itself.
    const at = find ?? this.portalAt(this.blockX(px), this.blockZ(py)) ?? {x: Math.round(this.blockX(px)), z: Math.round(this.blockZ(py))};
    this.events.picked?.(at.x, at.z, find);
  }
}

const CRC = Uint32Array.from({length: 256}, (_, n) => {
  for (let i = 0; i < 8; i++) n = n & 1 ? n >>> 1 ^ 0xedb88320 : n >>> 1;
  return n;
});

/** A tile of chunk ages has a list of at most 16 colours near its start. Only that is changed, which takes no time. */
async function recolored(answer, colors) {
  const bytes = new Uint8Array(await answer.arrayBuffer()), view = new DataView(bytes.buffer), rgb = color => parseInt(color.slice(1), 16);
  const changed = new Map(['fresh', 'old', 'ancient'].filter(name => colors[name] !== MapView.COLORS[name]).map(name => [rgb(MapView.COLORS[name]), rgb(colors[name])]));
  const PLTE = 0x504c5445;
  for (let at = 8; changed.size && at + 12 <= bytes.length;) {
    const length = view.getUint32(at), from = at + 8, end = from + length;
    if (view.getUint32(at + 4) === PLTE && end + 4 <= bytes.length) {
      for (let i = from; i + 2 < end; i += 3) {
        const to = changed.get(bytes[i] << 16 | bytes[i + 1] << 8 | bytes[i + 2]);
        if (to !== undefined) bytes.set([to >> 16, to >> 8 & 255, to & 255], i);
      }
      let sum = -1;
      for (let i = at + 4; i < end; i++) sum = CRC[(sum ^ bytes[i]) & 255] ^ sum >>> 8;
      view.setUint32(end, ~sum >>> 0);
      break;
    }
    at = end + 4;
  }
  return new Blob([bytes], {type: 'image/png'});
}

function short(n) {
  const far = Math.abs(n);
  if (far >= 1e6) return +(n / 1e6).toFixed(2) + 'M';
  if (far >= 1e4) return +(n / 1e3).toFixed(1) + 'k';
  return String(Math.round(n * 10) / 10);
}
