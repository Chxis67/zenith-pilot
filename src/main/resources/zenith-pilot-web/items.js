'use strict';

// The inventory, only for looking. The pictures are simple shapes of our own.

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
  if (name.endsWith('shulker_box')) return of('box', ITEM_DYES[name.slice(0, -12)]);
  if (name === 'ender_chest') return of('chest', '#3f6b62');
  if (last === 'chest' || name === 'barrel') return of('chest');
  if (['helmet', 'chestplate', 'leggings', 'boots', 'sword', 'pickaxe', 'axe', 'shovel', 'hoe'].includes(last)) return of(last, ITEM_METALS[first]);
  if (last === 'bottle' || last === 'potion') return of('bottle', last === 'potion' ? '#d85fae' : undefined);
  if (ITEM_FOODS.test(name)) return of('food', name.includes('golden') ? '#f5cf4a' : undefined);
  if (ITEM_BLOCKS[name]) return of('block', ITEM_BLOCKS[name]);
  return null;
}

const itemName = name => (name[0].toUpperCase() + name.slice(1)).replaceAll('_', ' ');

class BagView {
  constructor(worn, backpack, hotbar, text) {
    Object.assign(this, {worn, backpack, hotbar, text, picked: null, key: ''});
  }

  show(items) {
    const key = JSON.stringify(items);
    if (key === this.key) return;
    this.key = key;
    this.items = new Map(items.map(i => [i.slot, i]));
    const slots = (from, to) => Array.from({length: to - from + 1}, (_, n) => this.slot(from + n)), gap = () => Object.assign(document.createElement('div'), {className: 'gap'});
    this.worn.replaceChildren(...slots(5, 8), gap(), this.slot(45));
    this.backpack.replaceChildren(...slots(9, 35));
    this.hotbar.replaceChildren(...slots(36, 44));
    this.describe();
  }

  slot(at) {
    const item = this.items.get(at);
    if (!item) return document.createElement('div');
    const button = document.createElement('button'), shape = itemShape(item.name);
    button.type = 'button';
    button.title = this.words(item);
    button.setAttribute('aria-label', button.title);
    button.setAttribute('aria-pressed', this.picked === at);
    if (shape) {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg'), path = document.createElementNS('http://www.w3.org/2000/svg', 'path');
      svg.setAttribute('viewBox', '0 0 24 24');
      path.setAttribute('d', shape[0]);
      path.setAttribute('fill', shape[1]);
      path.setAttribute('fill-rule', 'evenodd');
      svg.append(path);
      button.append(svg);
    } else button.append(Object.assign(document.createElement('i'), {textContent: item.name.split('_').slice(0, 2).map(w => w[0]?.toUpperCase() ?? '').join('')}));
    if (item.count > 1) button.append(Object.assign(document.createElement('b'), {textContent: item.count}));
    if (item.most > 0 && item.left < item.most) {
      const part = item.left / item.most;
      button.append(Object.assign(document.createElement('progress'), {max: item.most, value: item.left, className: part < 0.1 ? 'little' : part < 0.4 ? 'half' : ''}));
    }
    button.addEventListener('click', () => {
      this.picked = this.picked === at ? null : at;
      for (const b of document.querySelectorAll('.slots button')) b.setAttribute('aria-pressed', b === button && this.picked === at);
      this.describe();
    });
    return button;
  }

  words(i) { return itemName(i.name) + (i.count > 1 ? `, ${i.count}` : '') + (i.most > 0 ? `, ${i.left} of ${i.most} durability left` : ''); }

  describe() {
    const item = this.items.get(this.picked);
    this.text.textContent = item ? this.words(item) : this.items.size ? 'Choose something to see what it is.' : 'Nothing known yet.';
  }
}
