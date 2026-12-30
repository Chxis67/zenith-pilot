'use strict';

/** The map itself: tiles, lines and dots on one canvas, moved with mouse, fingers or keys. */
class MapView {
  static TILE = 256;
  static FIRST = 1;
  static LAST = 14;
  static CLOSEST = 0.12;
  static FURTHEST = 20000;

  constructor(canvas, events) {
    this.canvas = canvas;
    this.events = events;
    this.g = canvas.getContext('2d');
    this.x = 0;
    this.z = 0;
    this.scale = 4; // blocks per CSS pixel
    this.dimension = 'overworld';
    this.layers = {terrain: true, fresh: false, old: true, ancient: true, route: true, plan: true, finds: true};
    this.account = null;
    this.route = [];
    this.plan = [];
    this.finds = [];
    this.pin = null;
    this.box = null;
    this.boxing = false;
    this.tiles = new Map();
    this.loading = 0;
    this.pointers = new Map();
    this.listen();
    new ResizeObserver(() => this.resize()).observe(canvas);
    this.resize();
  }

  resize() {
    this.ratio = window.devicePixelRatio || 1;
    this.width = this.canvas.clientWidth;
    this.height = this.canvas.clientHeight;
    this.canvas.width = Math.round(this.width * this.ratio);
    this.canvas.height = Math.round(this.height * this.ratio);
    this.moved();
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

  // Tiles

  level() { return Math.min(MapView.LAST, Math.max(MapView.FIRST, Math.round(Math.log2(this.scale / this.ratio)))); }

  tile(kind, level, x, z) {
    const show = (this.layers.fresh ? 1 : 0) + (this.layers.old ? 2 : 0) + (this.layers.ancient ? 4 : 0);
    const url = `/tile/${kind}/${this.dimension}/${level}/${x}/${z}.png` + (kind === 'ages' ? `?show=${show}` : '');
    let tile = this.tiles.get(url);
    if (!tile) {
      tile = {url, image: null, asked: 0, busy: false, level, x, z};
      this.tiles.set(url, tile);
    } else {
      this.tiles.delete(url);
      this.tiles.set(url, tile); // the least used is always first
    }
    if (!tile.busy && this.loading < 8 && performance.now() - tile.asked > this.patience(tile)) this.load(tile);
    return tile;
  }

  /** The ground near the account changes all the time, the rest hardly ever. */
  patience(tile) {
    if (!tile.asked) return -1;
    const size = MapView.TILE * 2 ** tile.level, a = this.account;
    const near = a && a.online && a.dimension === this.dimension && a.x > tile.x * size - 400 && a.x < (tile.x + 1) * size + 400
      && a.z > tile.z * size - 400 && a.z < (tile.z + 1) * size + 400;
    return near ? 4000 : 120000;
  }

  async load(tile) {
    tile.busy = true;
    tile.asked = performance.now();
    this.loading++;
    try {
      const answer = await fetch(tile.url, {cache: 'no-cache'});
      if (answer.status === 401) this.events.loggedOut?.();
      if (answer.status === 200) {
        const image = await createImageBitmap(await answer.blob());
        tile.image?.close();
        tile.image = image;
      }
    } catch { /* tried again later */ }
    tile.busy = false;
    this.loading--;
    for (const [url, old] of this.tiles) {
      if (this.tiles.size <= 500) break;
      if (old.busy) continue;
      old.image?.close();
      this.tiles.delete(url);
    }
    this.draw();
  }

  drawTiles(kind) {
    const g = this.g, level = this.level(), size = MapView.TILE * 2 ** level, v = this.view();
    g.imageSmoothingEnabled = false;
    for (let z = Math.floor(v.z1 / size); z * size < v.z2; z++) for (let x = Math.floor(v.x1 / size); x * size < v.x2; x++) {
      const tile = this.tile(kind, level, x, z);
      // Whole device pixels, so there are no gaps between tiles.
      const snap = n => Math.round(n * this.ratio) / this.ratio;
      const left = snap(this.toX(x * size)), top = snap(this.toY(z * size));
      const right = snap(this.toX((x + 1) * size)), bottom = snap(this.toY((z + 1) * size));
      if (tile.image) g.drawImage(tile.image, left, top, right - left, bottom - top);
      else this.drawFrom(kind, level, x, z, left, top, right - left, bottom - top);
    }
  }

  /** Until a tile is here, a part of one from further away stands in for it. */
  drawFrom(kind, level, x, z, left, top, width, height) {
    const show = (this.layers.fresh ? 1 : 0) + (this.layers.old ? 2 : 0) + (this.layers.ancient ? 4 : 0);
    for (let up = 1; up <= 4 && level + up <= MapView.LAST; up++) {
      const parts = 2 ** up, px = Math.floor(x / parts), pz = Math.floor(z / parts);
      const tile = this.tiles.get(`/tile/${kind}/${this.dimension}/${level + up}/${px}/${pz}.png` + (kind === 'ages' ? `?show=${show}` : ''));
      if (!tile?.image) continue;
      const w = tile.image.width / parts, h = tile.image.height / parts;
      this.g.drawImage(tile.image, (x - px * parts) * w, (z - pz * parts) * h, w, h, left, top, width, height);
      return;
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
    g.setTransform(this.ratio, 0, 0, this.ratio, 0, 0);
    g.fillStyle = '#111318';
    g.fillRect(0, 0, this.width, this.height);
    if (this.layers.terrain) this.drawTiles('terrain');
    if (this.layers.fresh || this.layers.old || this.layers.ancient) this.drawTiles('ages');
    this.drawGrid();
    g.lineJoin = g.lineCap = 'round';
    if (this.layers.route) for (const line of this.route) this.line(line, '#ffffff', 2);
    const a = this.account, here = a && !a.inQueue && a.dimension === this.dimension && a.x !== null;
    if (this.layers.plan && this.planDimension === this.dimension) this.line(here && a.online ? this.ahead(a) : this.plan, '#fda4af', 2.5, [8, 7]);
    if (this.layers.finds) for (const f of this.finds) if (f.dimension === this.dimension) this.dot(f.x, f.z, f.big ? 7 : 4.5, '#facc15');
    if (this.box) this.drawBox();
    if (this.pin) this.dot(this.pin.x, this.pin.z, 6, '#f43f5e');
    if (here) this.drawAccount(a);
  }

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

  line(points, color, width, dash = []) {
    if (points.length < 4) return;
    const g = this.g;
    g.beginPath();
    for (let i = 0; i < points.length; i += 2) {
      const x = this.toX(points[i]), y = this.toY(points[i + 1]);
      i ? g.lineTo(x, y) : g.moveTo(x, y);
    }
    g.strokeStyle = 'rgba(0,0,0,.5)';
    g.lineWidth = width + 2.5;
    g.stroke();
    g.setLineDash(dash);
    g.strokeStyle = color;
    g.lineWidth = width;
    g.stroke();
    g.setLineDash([]);
  }

  dot(x, z, radius, color) {
    const g = this.g, px = this.toX(x), py = this.toY(z);
    if (px < -20 || py < -20 || px > this.width + 20 || py > this.height + 20) return;
    g.beginPath();
    g.arc(px, py, radius, 0, 7);
    g.lineWidth = 4;
    g.strokeStyle = 'rgba(0,0,0,.7)';
    g.stroke();
    g.lineWidth = 1.5;
    g.strokeStyle = '#fff';
    g.fillStyle = color;
    g.fill();
    g.stroke();
  }

  drawAccount(a) {
    const g = this.g;
    g.save();
    g.translate(this.toX(a.x), this.toY(a.z));
    // Yaw 0 looks south, and the arrow is drawn looking north.
    g.rotate((a.yaw + 180) * Math.PI / 180);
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
    g.fillStyle = a.online ? '#f43f5e' : '#8a90a0';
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
    let find = null, best = 16;
    if (this.layers.finds) for (const f of this.finds) {
      if (f.dimension !== this.dimension) continue;
      const far = Math.hypot(this.toX(f.x) - px, this.toY(f.z) - py);
      if (far < best) [find, best] = [f, far];
    }
    this.events.picked?.(find ? find.x : Math.round(this.blockX(px)), find ? find.z : Math.round(this.blockZ(py)), find);
  }
}

function short(n) {
  const far = Math.abs(n);
  if (far >= 1e6) return +(n / 1e6).toFixed(2) + 'M';
  if (far >= 1e4) return +(n / 1e3).toFixed(1) + 'k';
  return String(Math.round(n * 10) / 10);
}
