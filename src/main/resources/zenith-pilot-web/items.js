'use strict';

// The inventory, only for looking. It's drawn like the game's own, with the pictures from the owner's game if they are on the server.
// Without them, or for something they don't have, there are simple shapes of our own.

const ITEM_SHAPES = {
  elytra: ['M11 3C5 4 3 10 3 20l5-3 3-5zM13 3c6 1 8 7 8 17l-5-3-3-5z', '#a99ac4'],
  rocket: ['M12 2l4 5v9H8V7zM8 16l-3 4h14l-3-4z', '#e5484d'],
  totem: ['M8 2h8v7h5v4h-5v5l-2 4h-4l-2-4v-5H3V9h5z', '#f2c94c'],
  helmet: ['M4 18V11a8 8 0 0116 0v7h-5v-5H9v5z'],
  chestplate: ['M3 5l5-2 4 3 4-3 5 2v6h-3v10H6V11H3z'],
  leggings: ['M5 3h14v18h-5l-2-10-2 10H5z'],
  boots: ['M4 5h6v14H2v-4l2-2zM14 5h6v8l2 2v4h-8z'],
  sword: ['M20 2l2 2-11 13-4-4zM5 13l6 6-2 1-2-2-3 4-2-2 4-3-2-2z'],
  pickaxe: ['M8 2c7 0 14 7 14 14l-3-1c-1-3-3-5-4-6L4 22l-2-2L15 9c-1-1-4-3-6-4z'],
  axe: ['M12 3l8 5-2 8-5-3-9 9-2-2 10-10z'],
  shovel: ['M16 2l6 6-4 5-3-1-11 10-2-2L12 9l-1-3z'],
  hoe: ['M10 3h9l2 3-5 1L4 22l-2-2L13 6h-4z'],
  box: ['M3 5l9-3 9 3v5H3zM3 12h7v3h4v-3h7v7l-9 3-9-3z', '#9a6fb0'],
  chest: ['M3 5h18v6h-7v-1h-4v1H3zM3 13h7v2h4v-2h7v7H3z', '#a8743a'],
  pearl: ['M12 3a9 9 0 100 18 9 9 0 000-18zm-3 4a3 3 0 110 5 3 3 0 010-5z', '#2f9e8f'],
  bottle: ['M9 2h6v5l4 6v8H5v-8l4-6z', '#a3d65c'],
  food: ['M12 6c5-4 9 0 9 5s-4 10-9 10S3 16 3 11s4-9 9-5zM12 5l2-4 2 1-2 4z', '#e8a33d'],
  block: ['M12 2l9 5v10l-9 5-9-5V7z', '#8a90a2'],
};
const ITEM_METALS = {netherite: '#7a6f78', diamond: '#5fd9d0', golden: '#f5cf4a', iron: '#d5d8de', chainmail: '#a9adb8', stone: '#9a9da6', copper: '#d98058', wooden: '#a8743a', leather: '#a5683f', turtle: '#4fb04a'};
const ITEM_DYES = {white: '#e9ecec', orange: '#f07613', magenta: '#bd44b3', light_blue: '#3aafd9', yellow: '#f8c627', lime: '#70b919', pink: '#ed8dac', gray: '#5d666a', light_gray: '#8e8e86', cyan: '#158991', purple: '#8a35b5', blue: '#4a52b8', brown: '#8a5a35', green: '#64812a', red: '#c93a30', black: '#3c3c46'};
const ITEM_BLOCKS = {obsidian: '#4a3a70', netherrack: '#8a3a3a', cobblestone: '#8a8a8a', dirt: '#8a6243', crafting_table: '#b07b45'};
const ITEM_FOODS = /apple|carrot|potato|bread|cooked_|beef|pork|mutton|chicken|melon_slice|cookie|pie|stew|kelp$/;

function itemShape(name) {
  const first = name.split('_')[0], last = name.slice(name.lastIndexOf('_') + 1), of = (kind, color) => [ITEM_SHAPES[kind][0], color ?? ITEM_SHAPES[kind][1] ?? '#b9bfcd'];
  if (name === 'elytra') return of('elytra');
  if (name === 'firework_rocket') return of('rocket');
  if (name === 'totem_of_undying') return of('totem');
  if (name === 'ender_pearl' || name === 'ender_eye') return of('pearl');
  if (name.endsWith('shulker_box')) return of('box', known(ITEM_DYES, name.slice(0, -12)));
  if (name === 'ender_chest') return of('chest', '#3f6b62');
  if (last === 'chest' || name === 'barrel') return of('chest');
  if (['helmet', 'chestplate', 'leggings', 'boots', 'sword', 'pickaxe', 'axe', 'shovel', 'hoe'].includes(last)) return of(last, known(ITEM_METALS, first));
  if (last === 'bottle' || last === 'potion') return of('bottle', last === 'potion' ? '#d85fae' : undefined);
  if (ITEM_FOODS.test(name)) return of('food', name.includes('golden') ? '#f5cf4a' : undefined);
  if (known(ITEM_BLOCKS, name)) return of('block', ITEM_BLOCKS[name]);
  return null;
}


const ITEM_RENAMED = {chain: 'iron_chain'};
const RARITIES = ['#ffffff', '#ffff55', '#55ffff', '#ff55ff'];
const GRAY = '#aaaaaa', GOOD = '#5555ff', BAD = '#ff5555';

// Potion: what it's called, then for each effect its name, color, seconds, seconds of the long one, seconds and level of the strong one, and whether it's bad.
const POTIONS = {
  night_vision: ['Night Vision', ['Night Vision', 0xc2ff66, 180, 480]],
  invisibility: ['Invisibility', ['Invisibility', 0xf6f6f6, 180, 480]],
  leaping: ['Leaping', ['Jump Boost', 0xfdff84, 180, 480, 90, 2]],
  fire_resistance: ['Fire Resistance', ['Fire Resistance', 0xff9900, 180, 480]],
  swiftness: ['Swiftness', ['Speed', 0x33ebff, 180, 480, 90, 2]],
  slowness: ['Slowness', ['Slowness', 0x8bafe0, 90, 240, 20, 4, true]],
  turtle_master: ['the Turtle Master', ['Slowness', 0x8bafe0, 20, 40, 20, 6, true, 4], ['Resistance', 0x9146f0, 20, 40, 20, 4, false, 3]],
  water_breathing: ['Water Breathing', ['Water Breathing', 0x98dac0, 180, 480]],
  healing: ['Healing', ['Instant Health', 0xf82423, 0, 0, 0, 2]],
  harming: ['Harming', ['Instant Damage', 0xa9656a, 0, 0, 0, 2, true]],
  poison: ['Poison', ['Poison', 0x87a363, 45, 90, 21, 2, true]],
  regeneration: ['Regeneration', ['Regeneration', 0xcd5cab, 45, 90, 22, 2]],
  strength: ['Strength', ['Strength', 0xffc700, 180, 480, 90, 2]],
  weakness: ['Weakness', ['Weakness', 0x484d48, 90, 240, 0, 1, true]],
  luck: ['Luck', ['Luck', 0x59c106, 300]],
  slow_falling: ['Slow Falling', ['Slow Falling', 0xf3cfb9, 90, 240]],
  wind_charged: ['Wind Charging', ['Wind Charged', 0xbdc9ff, 180, 0, 0, 1, true]],
  weaving: ['Weaving', ['Weaving', 0x78695a, 180, 0, 0, 1, true]],
  oozing: ['Oozing', ['Oozing', 0x99ffa3, 180, 0, 0, 1, true]],
  infested: ['Infestation', ['Infested', 0x8c9b8c, 180, 0, 0, 1, true]],
};
const POTION_BOTTLES = {potion: ['Potion', 1], splash_potion: ['Splash Potion', 1], lingering_potion: ['Lingering Potion', 1 / 4], tipped_arrow: ['Arrow', 1 / 8]};
const ONCE = new Set(['mending', 'silk_touch', 'infinity', 'flame', 'channeling', 'multishot', 'aqua_affinity', 'binding_curse', 'vanishing_curse']);

const known = (all, name) => all && Object.hasOwn(all, name) ? all[name] : undefined;
const itemWords = name => name.split('_').filter(w => w).map(w => w[0].toUpperCase() + w.slice(1)).join(' ');
const roman = n => ['', 'I', 'II', 'III', 'IV', 'V', 'VI', 'VII', 'VIII', 'IX', 'X'][n] ?? String(n);
const hex = color => '#' + (color & 0xffffff).toString(16).padStart(6, '0');

function potionParts(potion) {
  const [, kind, base] = /^(?:(long|strong)_)?(.*)$/.exec(potion ?? ''), one = known(POTIONS, base);
  return {kind, base, one, level: effect => kind === 'strong' ? effect[5] : effect[7] ?? 1};
}

/** All effects of a potion mixed, the strong ones more. */
function potionColor(potion) {
  const {one, level} = potionParts(potion);
  if (!one) return null;
  let sum = 0;
  const mix = [0, 0, 0];
  for (const effect of one.slice(1)) {
    sum += level(effect);
    for (let i = 0; i < 3; i++) mix[i] += (effect[1] >> 16 - 8 * i & 255) * level(effect);
  }
  return mix.reduce((all, part) => all << 8 | Math.trunc(part / sum), 0);
}

function potionName(item) {
  const [bottle] = POTION_BOTTLES[item.name], {base, one} = potionParts(item.potion);
  if (one) return `${bottle} of ${one[0]}`;
  if (item.name === 'tipped_arrow') return base === 'water' ? 'Arrow of Splashing' : 'Tipped Arrow';
  if (base === 'water') return bottle.replace('Potion', 'Water Bottle');
  return ['mundane', 'thick', 'awkward'].includes(base) ? `${itemWords(base)} ${bottle}` : bottle;
}

function potionLines(item) {
  const {kind, one, level} = potionParts(item.potion);
  if (!one) return [];
  return one.slice(1).map(effect => {
    const seconds = Math.floor((kind === 'long' ? effect[3] : kind === 'strong' ? effect[4] : effect[2]) * POTION_BOTTLES[item.name][1]);
    const time = seconds > 0 ? ` (${String(Math.floor(seconds / 60)).padStart(2, '0')}:${String(seconds % 60).padStart(2, '0')})` : '';
    return {text: effect[0] + (level(effect) > 1 ? ' ' + roman(level(effect)) : '') + time, color: effect[6] ? BAD : GOOD};
  });
}

/** The pictures, and how to draw with them. All sizes are the game's own pixels. */
class ItemPictures {
  /** @param version of the pack on the server, or null @param changed called when there is more to see */
  constructor(version, changed) {
    Object.assign(this, {version, changed, index: null, blocks: new Map(), colored: new Map(), letters: new Map()});
    if (version) this.load();
  }

  address(name) { return `/item-pack/${name}?v=${encodeURIComponent(this.version)}`; }

  async image(name) {
    const image = new Image();
    image.src = this.address(name);
    await image.decode();
    return image;
  }

  async load() {
    try {
      const [answer, flat, ui] = await Promise.all([fetch(this.address('index.json')), this.image('flat.png'), this.image('ui.png')]);
      if (!answer.ok) throw new Error(answer.status);
      const index = await answer.json();
      for (const font of index.font) font.rows.forEach((row, y) => [...row].forEach((letter, x) => {
        const wide = parseInt(font.widths[y][x], 16);
        if (wide && !this.letters.has(letter)) this.letters.set(letter, {font, x: x * font.w, y: y * font.h, wide});
      }));
      Object.assign(this, {index, flat, ui});
      this.changed();
    } catch {
      // The simple shapes stay until the next look at the items.
      this.failed = true;
    }
  }

  /** Null while it's on its way, and false if there is none. */
  block(number) {
    if (!this.blocks.has(number)) {
      this.blocks.set(number, null);
      this.image(`b${number}.png`).catch(() => false).then(image => {
        this.blocks.set(number, image);
        if (!image) setTimeout(() => this.blocks.delete(number), 10_000);
        this.changed();
      });
    }
    return this.blocks.get(number);
  }

  /** A part of a picture, multiplied by a color. */
  tinted(from, name, x, y, w, h, color) {
    const key = `${name} ${x} ${y} ${color}`;
    if (!this.colored.has(key)) {
      const canvas = Object.assign(document.createElement('canvas'), {width: w, height: h}), c = canvas.getContext('2d');
      c.drawImage(from, x, y, w, h, 0, 0, w, h);
      c.globalCompositeOperation = 'multiply';
      c.fillStyle = color;
      c.fillRect(0, 0, w, h);
      c.globalCompositeOperation = 'destination-in';
      c.drawImage(from, x, y, w, h, 0, 0, w, h);
      this.colored.set(key, canvas);
    }
    return this.colored.get(key);
  }

  /** One of the pictures the window is made of. @return false if they aren't here */
  part(c, name, x, y) {
    const at = known(this.index?.ui, name);
    if (at) c.drawImage(this.ui, ...at, x, y, at[2], at[3]);
    return !!at;
  }

  /** Its corners stay as they are and the rest is stretched. */
  frame(c, name, x, y, w, h, edge) {
    const [fx, fy, fw, fh] = this.index.ui[name];
    const cut = (from, whole, to, all) => [[from, edge, to, edge], [from + edge, whole - 2 * edge, to + edge, all - 2 * edge], [from + whole - edge, edge, to + all - edge, edge]];
    for (const [sy, sh, ty, th] of cut(fy, fh, y, h)) for (const [sx, sw, tx, tw] of cut(fx, fw, x, w)) c.drawImage(this.ui, sx, sy, sw, sh, tx, ty, tw, th);
  }

  // Letters

  width(text, c) {
    let sum = 0;
    for (const letter of text) sum += this.letter(letter, c);
    return sum;
  }

  letter(letter, c) {
    if (!this.index) c.font = '8px system-ui, sans-serif';
    if (letter === ' ' && this.index) return 4;
    const at = this.letters.get(letter);
    if (at) return at.wide + 1;
    c.font = '8px system-ui, sans-serif';
    return Math.ceil(c.measureText(letter).width);
  }

  text(c, text, x, y, color, {shadow = true, italic = false} = {}) {
    if (shadow) this.text(c, text, x + 1, y + 1, hex((parseInt(color.slice(1), 16) & 0xfcfcfc) >> 2), {shadow: false, italic});
    c.save();
    if (italic) c.transform(1, 0, -0.25, 1, 1 + y / 4, 0);
    c.fillStyle = color;
    for (const letter of text) {
      const at = this.letters.get(letter), wide = this.letter(letter, c);
      if (at) {
        const [fx, fy, fw, fh] = at.font.at, {w, h, up} = at.font;
        c.drawImage(this.tinted(this.ui, 'font', fx, fy, fw, fh, color), at.x, at.y, at.wide, h, x, y + 7 - up, at.wide, h);
      } else if (letter !== ' ') c.fillText(letter, x, y + 7);
      x += wide;
    }
    c.restore();
  }

  // Items

  /** What an item looks like now, or undefined. */
  layers(item) {
    const all = known(this.index?.items, known(ITEM_RENAMED, item.name) ?? item.name);
    if (!all || Array.isArray(all)) return all;
    return item.most > 0 && item.left <= 1 && all.broken || known(all, item.trim ?? '') || all[''];
  }

  /** @return false if it isn't all here yet */
  icon(c, item) {
    const layers = this.layers(item);
    if (!layers) {
      this.simple(c, item);
      return true;
    }
    let whole = true;
    for (const layer of layers) {
      const [number, kind, usual] = Array.isArray(layer) ? layer : [layer, '', 0xffffff];
      if (number < 0) {
        const image = this.block(-1 - number);
        if (image === false) {
          this.simple(c, item);
          whole = false;
        }
        else if (image) {
          c.imageSmoothingEnabled = true;
          c.imageSmoothingQuality = 'high';
          c.drawImage(image, 0, 0, 16, 16);
          c.imageSmoothingEnabled = false;
        } else whole = false;
        continue;
      }
      const x = number % this.index.across * 16, y = Math.floor(number / this.index.across) * 16;
      const color = kind ? item.color ?? (kind === 'potion' ? potionColor(item.potion) : null) ?? usual : usual;
      if (color === 0xffffff) c.drawImage(this.flat, x, y, 16, 16, 0, 0, 16, 16);
      else c.drawImage(this.tinted(this.flat, 'flat', x, y, 16, 16, hex(color)), 0, 0);
    }
    return whole;
  }

  simple(c, item) {
    const shape = itemShape(item.name);
    if (shape) {
      c.save();
      c.scale(16 / 24, 16 / 24);
      c.fillStyle = shape[1];
      c.fill(new Path2D(shape[0]), 'evenodd');
      c.restore();
      return;
    }
    c.fillStyle = '#4a4e5c';
    c.fillRect(1, 1, 14, 14);
    const letters = item.name === 'unknown' ? '?' : item.name.split('_').slice(0, 2).map(w => w[0]?.toUpperCase() ?? '').join('');
    this.text(c, letters, Math.round((17 - this.width(letters, c)) / 2), 4, '#ffffff');
  }

  /** The shine of enchanted things, over what is already on this canvas of 16 by 16. */
  shine(c, scale, time) {
    const at = this.index?.ui.glint;
    c.save();
    c.globalCompositeOperation = 'source-in';
    if (at) {
      this.glint ??= c.createPattern(this.tinted(this.ui, 'glint', ...at, '#ffffff'), 'repeat');
      const t = time * 4;
      this.glint.setTransform(new DOMMatrix([scale, 0, 0, scale, 0, 0]).multiply(new DOMMatrix().translate(-(t % 110000) / 110000 * 128, t % 30000 / 30000 * 128).rotate(10).scale(1, 2).inverse()));
      c.setTransform(1, 0, 0, 1, 0, 0);
      c.imageSmoothingEnabled = true;
      c.fillStyle = this.glint;
      c.fillRect(0, 0, 16 * scale, 16 * scale);
    } else {
      c.fillStyle = 'rgba(150, 80, 255, .3)';
      c.fillRect(0, 0, 16, 16);
    }
    c.restore();
  }
}

// Where the slots are in the game's window.
const BAG_WIDTH = 176, BAG_HEIGHT = 166, SLOTS = new Map();
for (let i = 0; i < 4; i++) SLOTS.set(5 + i, [8, 8 + 18 * i]);
for (let i = 0; i < 27; i++) SLOTS.set(9 + i, [8 + i % 9 * 18, 84 + Math.floor(i / 9) * 18]);
for (let i = 0; i < 9; i++) SLOTS.set(36 + i, [8 + i * 18, 142]);
SLOTS.set(45, [77, 62]);
const OUTLINES = {5: 'helmet', 6: 'chestplate', 7: 'leggings', 8: 'boots', 45: 'shield'};

class BagView {
  constructor(box, text) {
    Object.assign(this, {box, text, items: new Map(), held: -1, key: '', open: null, over: null, mouse: null, scale: 0, icons: new Map()});
    this.canvas = Object.assign(document.createElement('canvas'), {className: 'bag-window'});
    this.canvas.setAttribute('aria-hidden', 'true');
    this.tip = Object.assign(document.createElement('canvas'), {className: 'item-tip', hidden: true});
    this.tip.setAttribute('aria-hidden', 'true');
    this.pictures = new ItemPictures(null, () => {});
    this.buttons = new Map([...SLOTS].map(([at, [x, y]]) => {
      const button = Object.assign(document.createElement('button'), {type: 'button', hidden: true, tabIndex: -1});
      button.style.setProperty('--x', x - 1);
      button.style.setProperty('--y', y - 1);
      button.dataset.slot = at;
      return [at, button];
    }));
    box.append(this.canvas, ...this.buttons.values());
    document.body.append(this.tip);
    this.listen();
    this.still = matchMedia('(prefers-reduced-motion: reduce)');
    this.still.addEventListener('change', () => this.draw());
    new ResizeObserver(() => this.fit()).observe(box);
    addEventListener('resize', () => this.fit());
    new IntersectionObserver(seen => {
      this.seen = seen.at(-1).isIntersecting;
      if (this.seen) this.draw();
    }).observe(this.canvas);
  }

  listen() {
    const {box} = this;
    let wasOpen = null;
    box.addEventListener('pointermove', e => {
      if (e.pointerType !== 'mouse') return;
      const at = this.slotAt(e);
      this.mouse = [e.clientX, e.clientY];
      if (at !== this.over) {
        this.over = at;
        this.draw();
      }
      this.show(at);
    });
    box.addEventListener('pointerleave', e => {
      if (e.pointerType !== 'mouse') return;
      this.over = this.mouse = null;
      this.show(null);
      this.draw();
    });
    box.addEventListener('pointerdown', () => { wasOpen = this.open; });
    box.addEventListener('click', e => {
      const at = Number(e.target.dataset?.slot);
      if (!at || this.mouse) return;
      // A second tap closes it.
      this.show(e.detail > 0 && wasOpen === at ? null : at);
      wasOpen = null;
    });
    box.addEventListener('focusin', e => {
      if (e.target.matches(':focus-visible')) this.show(Number(e.target.dataset.slot));
      for (const b of this.buttons.values()) b.tabIndex = b === e.target ? 0 : -1;
    });
    box.addEventListener('focusout', () => { if (!this.mouse) this.show(null); });
    box.addEventListener('keydown', e => {
      const way = {ArrowLeft: [-1, 0], ArrowRight: [1, 0], ArrowUp: [0, -1], ArrowDown: [0, 1]}[e.key], from = SLOTS.get(Number(e.target.dataset?.slot));
      if (!way || !from) return;
      e.preventDefault();
      let best = null, least = Infinity;
      for (const [at, [x, y]] of SLOTS) {
        const along = (x - from[0]) * way[0] + (y - from[1]) * way[1], aside = Math.abs((x - from[0]) * way[1]) + Math.abs((y - from[1]) * way[0]);
        if (along > 0 && this.items.has(at) && along + 3 * aside < least) [best, least] = [at, along + 3 * aside];
      }
      this.buttons.get(best)?.focus();
    });
    addEventListener('keydown', e => { if (e.key === 'Escape') this.show(null); });
    addEventListener('pointerdown', e => { if (!box.contains(e.target)) this.show(null); });
    // Moving the focus can scroll too, and then it goes along.
    addEventListener('scroll', () => { if (this.open !== null) this.show(!this.mouse && this.buttons.get(this.open).matches(':focus-visible') ? this.open : null); }, {capture: true, passive: true});
  }

  slotAt(e) {
    const edge = this.canvas.getBoundingClientRect(), x = (e.clientX - edge.left) / edge.width * BAG_WIDTH, y = (e.clientY - edge.top) / edge.height * BAG_HEIGHT;
    for (const [at, [sx, sy]] of SLOTS) if (x >= sx - 1 && x < sx + 17 && y >= sy - 1 && y < sy + 17) return at;
    return null;
  }

  /** One of the game's pixels takes a whole number of the screen's, or they'd be uneven. */
  fit() {
    const ratio = devicePixelRatio || 1, scale = Math.max(1, Math.floor(this.box.clientWidth * ratio / BAG_WIDTH + 0.01));
    if (!this.box.clientWidth || scale === this.scale && ratio === this.ratio) return;
    Object.assign(this, {scale, ratio});
    this.box.style.setProperty('--pixel', scale / ratio + 'px');
    this.canvas.width = BAG_WIDTH * scale;
    this.canvas.height = BAG_HEIGHT * scale;
    this.icons.clear();
    this.draw();
    this.show(null);
  }

  update({items, held, pack}) {
    if ((pack ?? null) !== this.pictures.version || this.pictures.failed) {
      this.pictures = new ItemPictures(pack ?? null, () => {
        this.icons.clear();
        this.label();
        this.draw();
        if (this.open !== null) this.show(this.open);
      });
      this.icons.clear();
      this.key = '';
    }
    const key = JSON.stringify([items, held]);
    if (key === this.key) return;
    this.key = key;
    this.items = new Map(items.filter(i => SLOTS.has(i.slot)).map(i => [i.slot, i]));
    this.held = held;
    if (this.icons.size > 200) this.icons.clear();
    this.label();
    this.text.textContent = items.length ? '' : 'Nothing known yet.';
    this.draw();
    if (this.open !== null) this.show(this.open);
  }

  /** For who can't see the pictures. */
  label() {
    let first = null, reachable = false;
    for (const [at, button] of this.buttons) {
      const item = this.items.get(at);
      button.hidden = !item;
      if (!item) button.tabIndex = -1;
      else {
        const [name, ...more] = this.lines(item).map(l => l.text.trim()), inside = new Map();
        for (const i of item.inside ?? []) inside.set(this.name(i), (inside.get(this.name(i)) ?? 0) + i.count);
        button.setAttribute('aria-label', [name, ...item.count > 1 ? [item.count] : [], ...more, ...[...inside].map(([what, count]) => `${count} ${what} inside`), ...at === this.held ? ['in hand'] : []].join(', '));
        first ??= button;
        reachable ||= button.tabIndex === 0;
      }
    }
    if (first && !reachable) first.tabIndex = 0;
  }

  // Words

  name(item) {
    if (item.called) return item.called;
    if (item.name === 'unknown') return 'Unknown Item';
    return known(POTION_BOTTLES, item.name) ? potionName(item) : known(this.pictures.index?.names, known(ITEM_RENAMED, item.name) ?? item.name) ?? itemWords(item.name);
  }

  lines(item) {
    const lines = [{text: this.name(item), color: RARITIES[item.rarity ?? 0], italic: !!item.called}];
    if (known(POTION_BOTTLES, item.name)) lines.push(...potionLines(item));
    const order = this.pictures.index?.enchantments, rank = Object.keys(order ?? {}), place = name => rank.includes(name) ? rank.indexOf(name) : rank.length;
    for (const [name, level] of Object.entries(item.enchantments ?? {}).sort((a, b) => place(a[0]) - place(b[0]))) {
      const [words, most] = known(order, name) ?? [name.endsWith('_curse') ? 'Curse of ' + itemWords(name.slice(0, -6)) : itemWords(name), ONCE.has(name) ? 1 : 2];
      lines.push({text: level === 1 && most === 1 ? words : `${words} ${roman(level)}`, color: name.endsWith('_curse') ? BAD : GRAY});
    }
    if (item.trim) lines.push({text: 'Upgrade:', color: GRAY}, {text: ` ${itemWords(item.trim)} Material`, color: GRAY});
    if (item.color !== undefined && /^leather_|^wolf_armor$/.test(item.name)) lines.push({text: 'Dyed', color: GRAY, italic: true});
    if (item.flight && item.name === 'firework_rocket') lines.push({text: `Flight Duration: ${item.flight}`, color: GRAY});
    if (item.most > 0) lines.push({text: `Durability: ${item.left} / ${item.most}`, color: '#ffffff'});
    return lines;
  }

  // Drawing

  draw() {
    if (this.waiting || !this.scale) return;
    this.waiting = requestAnimationFrame(time => {
      this.waiting = 0;
      this.paint(time);
      const moves = this.seen && !this.still.matches && [...this.items.values()].some(i => i.glint);
      clearTimeout(this.next);
      if (moves) this.next = setTimeout(() => this.draw(), 50);
    });
  }

  paint(time) {
    const {pictures: p, scale} = this, c = this.canvas.getContext('2d');
    c.setTransform(scale, 0, 0, scale, 0, 0);
    c.imageSmoothingEnabled = false;
    c.clearRect(0, 0, BAG_WIDTH, BAG_HEIGHT);
    if (p.part(c, 'window', 0, 0)) this.doll(c);
    else this.window(c);
    p.text(c, 'Crafting', 97, 8, '#404040', {shadow: false});
    for (const [at, name] of Object.entries(OUTLINES)) if (!this.items.has(Number(at))) p.part(c, name, ...SLOTS.get(Number(at)));
    const held = SLOTS.get(this.held), over = SLOTS.get(this.over);
    if (held && !p.part(c, 'held', held[0] - 4, held[1] - 4)) {
      c.strokeStyle = '#ffffff';
      c.lineWidth = 2;
      c.strokeRect(held[0] - 1, held[1] - 1, 18, 18);
    }
    if (over) p.part(c, 'under', over[0] - 4, over[1] - 4);
    for (const [at, item] of this.items) this.item(c, item, ...SLOTS.get(at), time);
    if (over && !p.part(c, 'over', over[0] - 4, over[1] - 4)) {
      c.fillStyle = 'rgba(255, 255, 255, .4)';
      c.fillRect(...over, 16, 16);
    }
  }

  /** The window without the game's pictures. */
  window(c) {
    const box = (x, y, w, h, light, dark, middle) => {
      c.fillStyle = dark;
      c.fillRect(x, y, w, h);
      c.fillStyle = light;
      c.fillRect(x + 1, y + 1, w - 1, h - 1);
      c.fillStyle = middle;
      c.fillRect(x + 1, y + 1, w - 2, h - 2);
    };
    c.fillStyle = '#000000';
    c.fillRect(1, 0, BAG_WIDTH - 2, BAG_HEIGHT);
    c.fillRect(0, 1, BAG_WIDTH, BAG_HEIGHT - 2);
    box(1, 1, BAG_WIDTH - 2, BAG_HEIGHT - 2, '#555555', '#ffffff', '#c6c6c6');
    const slot = (x, y) => box(x - 1, y - 1, 18, 18, '#ffffff', '#373737', '#8b8b8b');
    for (const at of SLOTS.values()) slot(...at);
    for (const at of [[98, 18], [116, 18], [98, 36], [116, 36], [154, 28]]) slot(...at);
    c.fillStyle = '#8b8b8b';
    c.fillRect(136, 34, 10, 3);
    c.fill(new Path2D('M145 30l6 5.5-6 5.5z'));
    box(25, 7, 51, 72, '#ffffff', '#373737', '#000000');
    c.fillStyle = '#3a3f4d';
    c.fill(new Path2D('M43 18h15v15H43zM42 35h17v19H42zM35 35h6v19h-6zM60 35h6v19h-6zM43 55h7v17h-7zM51 55h7v17h-7z'));
  }

  doll(c) {
    const {doll, dollScale} = this.pictures.index;
    c.imageSmoothingEnabled = true;
    c.imageSmoothingQuality = 'high';
    for (const name of ['', ...[7, 6, 8, 5].map(at => this.items.get(at)?.name)]) {
      const at = known(doll, name);
      if (at) c.drawImage(this.pictures.ui, ...at.slice(0, 4), 26 + at[4] / dollScale, 8 + at[5] / dollScale, at[2] / dollScale, at[3] / dollScale);
    }
    c.imageSmoothingEnabled = false;
  }

  /** A picture of the item alone, which stays the same until the item changes. */
  icon(item) {
    const key = [item.name, item.most > 0 && item.left <= 1, item.potion, item.color, item.trim].join(' ');
    let canvas = this.icons.get(key);
    if (!canvas) {
      canvas = this.fresh();
      if (this.pictures.icon(canvas.getContext('2d'), item)) this.icons.set(key, canvas);
    }
    return canvas;
  }

  fresh() {
    const canvas = Object.assign(document.createElement('canvas'), {width: 16 * this.scale, height: 16 * this.scale}), c = canvas.getContext('2d');
    c.scale(this.scale, this.scale);
    c.imageSmoothingEnabled = false;
    return canvas;
  }

  item(c, item, x, y, time) {
    const icon = this.icon(item);
    c.drawImage(icon, x, y, 16, 16);
    if (item.glint) {
      this.over16 = this.over16?.width === icon.width ? this.over16 : this.fresh();
      const s = this.over16.getContext('2d');
      s.clearRect(0, 0, 16, 16);
      s.drawImage(icon, 0, 0, 16, 16);
      this.pictures.shine(s, this.scale, this.still.matches ? 0 : time);
      c.globalCompositeOperation = 'lighter';
      c.drawImage(this.over16, x, y, 16, 16);
      c.globalCompositeOperation = 'source-over';
    }
    if (item.most > 0 && item.left < item.most) {
      const part = Math.min(1, Math.max(0, item.left / item.most));
      c.fillStyle = '#000000';
      c.fillRect(x + 2, y + 13, 13, 2);
      c.fillStyle = `hsl(${part * 120} 100% 50%)`;
      c.fillRect(x + 2, y + 13, Math.round(13 * part), 1);
    }
    if (item.count > 1) this.pictures.text(c, String(item.count), x + 17 - this.pictures.width(String(item.count), c), y + 9, '#ffffff');
  }

  // What the game shows beside the mouse

  show(at) {
    const item = this.items.get(at);
    this.open = item ? at : null;
    this.tip.hidden = !item;
    if (!item || !this.scale) return;
    const {tip, scale, pictures: p} = this, c = tip.getContext('2d'), pixel = scale / this.ratio, most = Math.floor(innerWidth / pixel) - 14;
    const lines = this.lines(item).flatMap(line => this.wrap(line, most, c)), inside = item.inside ?? [];
    const w = Math.max(inside.length ? 162 : 0, ...lines.map(l => p.width(l.text, c))), text = lines.length > 1 || inside.length ? lines.length * 10 : 8, h = text + (inside.length ? 57 : 0);
    // The frame needs 12 more on each side, but only 4 of them can be seen.
    tip.width = (w + 24) * scale;
    tip.height = (h + 24) * scale;
    c.setTransform(scale, 0, 0, scale, 12 * scale, 12 * scale);
    c.imageSmoothingEnabled = false;
    if (p.index) {
      p.frame(c, 'tip', -12, -12, w + 24, h + 24, 9);
      p.frame(c, 'frame', -12, -12, w + 24, h + 24, 10);
    } else {
      c.fillStyle = 'rgba(16, 0, 16, .94)';
      c.fillRect(-4, -4, w + 8, h + 8);
      c.strokeStyle = '#2d0a63';
      c.strokeRect(-2.5, -2.5, w + 5, h + 5);
    }
    lines.forEach((line, i) => p.text(c, line.text, 0, i * 10 + (i > 0 ? 2 : 0), line.color, line));
    if (inside.length) for (let i = 0; i < 27; i++) {
      const x = i % 9 * 18, y = text + 3 + Math.floor(i / 9) * 18, one = inside.find(j => j.slot === i);
      for (const [color, ...edge] of [['#373737', x, y, 18, 18], ['#ffffff', x + 1, y + 1, 17, 17], ['#8b8b8b', x + 1, y + 1, 16, 16]]) {
        c.fillStyle = color;
        c.fillRect(...edge);
      }
      if (one) this.item(c, one, x + 1, y + 1, 0);
    }
    this.place(at, w * pixel, h * pixel, pixel);
  }

  place(at, w, h, pixel) {
    const {tip, ratio} = this, room = 5 * pixel;
    let x, y;
    if (this.mouse) {
      x = this.mouse[0] + 12 * pixel;
      y = this.mouse[1] - 12 * pixel;
      if (x + w + room > innerWidth) x = this.mouse[0] - 16 * pixel - w;
    } else {
      const slot = this.buttons.get(at).getBoundingClientRect();
      x = slot.left + slot.width / 2 - w / 2;
      y = slot.top - h - 6 * pixel;
      if (y < room) y = slot.bottom + 6 * pixel;
    }
    x = Math.max(room, Math.min(x, innerWidth - w - room));
    y = Math.max(room, Math.min(y, innerHeight - h - room));
    const whole = n => Math.round((n - 12 * pixel) * ratio) / ratio + 'px';
    Object.assign(tip.style, {width: tip.width / ratio + 'px', height: tip.height / ratio + 'px', left: whole(x), top: whole(y)});
  }

  /** Cut into lines that fit. */
  wrap(line, most, c) {
    const p = this.pictures, out = [];
    let now = '';
    for (const word of line.text.split(/(?<= )/)) {
      if (now && p.width(now + word.trimEnd(), c) > most) {
        out.push(now);
        now = '';
      }
      for (const letter of word) {
        if (now && letter !== ' ' && p.width(now + letter, c) > most) {
          out.push(now);
          now = '';
        }
        now += letter;
      }
    }
    return [...out, now].map(text => ({...line, text}));
  }
}
