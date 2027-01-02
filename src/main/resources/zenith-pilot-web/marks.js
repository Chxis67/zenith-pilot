'use strict';

/**
 * The land remembered for flying, the nether portals, the likely and the followed trails, the route, the plan, the finds and where to search. A long plan has thousands of dashes, which can take longer than a frame,
 * so this runs as a worker and the map only shows the picture it makes.
 */
function drawMarks(g, view, marks) {
  g.setTransform(view.ratio, 0, 0, view.ratio, view.margin, view.margin);
  g.lineJoin = g.lineCap = 'round';
  if (marks.remembered) drawRemembered(g, view, marks.remembered, marks.colors.remembered);
  drawPortals(g, view, marks.portals, marks.colors.portals);
  drawLikely(g, view, marks.likely, marks.colors.likely);
  const c = marks.colors;
  if (marks.job) drawJob(g, view, marks.job, c.job);
  for (const line of marks.route) drawLine(g, view, line, c.route, 2);
  drawTrails(g, view, marks.trails, c.trails, c.portals);
  drawLine(g, view, marks.plan, c.plan, 2.5, [8, 7]);
  for (const l of marks.leads) drawLead(g, view, l, c.leads);
  for (const f of marks.finds) drawDot(g, view, f.x, f.z, f.big ? 7 : 4.5, c.finds);
}

const markX = (view, x) => (x - view.x) / view.scale + view.width / 2;
const markY = (view, z) => (z - view.z) / view.scale + view.height / 2;

function drawLine(g, view, points, color, width, dash = []) {
  const parts = partsInView(view, points), all = new Path2D();
  if (!parts.length) return;
  for (const part of parts) {
    part.path = new Path2D();
    part.path.moveTo(part.points[0], part.points[1]);
    for (let i = 2; i < part.points.length; i += 2) part.path.lineTo(part.points[i], part.points[i + 1]);
    all.addPath(part.path);
  }
  g.strokeStyle = 'rgba(0,0,0,.5)';
  g.lineWidth = width + 2.5;
  g.stroke(all);
  g.strokeStyle = color;
  g.lineWidth = width;
  if (!dash.length) return g.stroke(all);
  g.setLineDash(dash);
  for (const part of parts) {
    g.lineDashOffset = part.start % dash.reduce((a, b) => a + b);
    g.stroke(part.path);
  }
  g.setLineDash([]);
}

/** Only what is in view, and how far along the line each part starts, so its dashes stay where they were. */
function partsInView(view, points) {
  const edge = view.margin / view.ratio + 10, parts = [];
  const least = [-edge, -edge], most = [view.width + edge, view.height + edge];
  let part = null, start = 0, x1, y1;
  for (let i = 0; i < points.length; i += 2) {
    const x2 = markX(view, points[i]), y2 = markY(view, points[i + 1]);
    if (i) {
      const by = [x2 - x1, y2 - y1], at = [x1, y1];
      let from = 0, to = 1;
      for (let n = 0; n < 2; n++) {
        const a = (least[n] - at[n]) / by[n], b = (most[n] - at[n]) / by[n];
        if (by[n]) [from, to] = [Math.max(from, Math.min(a, b)), Math.min(to, Math.max(a, b))];
        else if (at[n] < least[n] || at[n] > most[n]) to = -1;
      }
      const length = Math.hypot(...by);
      if (from > to) part = null;
      else {
        if (!part || from > 0) parts.push(part = {start: start + from * length, points: [x1 + from * by[0], y1 + from * by[1]]});
        part.points.push(...to < 1 ? [x1 + to * by[0], y1 + to * by[1]] : [x2, y2]);
        if (to < 1) part = null;
      }
      start += length;
    }
    [x1, y1] = [x2, y2];
  }
  return parts;
}

/** The chunks with a portal, filled. Never smaller than a few pixels, so they can be found from far away. */
function drawPortals(g, view, portals, color) {
  const edge = view.margin / view.ratio + 10, size = 16 / view.scale, least = 4, snap = n => Math.round(n * view.ratio) / view.ratio;
  g.save();
  g.fillStyle = color;
  g.globalAlpha = size > least ? .7 : .95;
  for (let i = 0; i < portals.length; i += 3) {
    const x = markX(view, portals[i] * 16), y = markY(view, portals[i + 1] * 16);
    if (x < -edge - size || y < -edge - size || x > view.width + edge || y > view.height + edge) continue;
    // Whole device pixels, so there is no seam between two beside each other.
    if (size > least) g.fillRect(snap(x), snap(y), snap(x + size) - snap(x), snap(y + size) - snap(y));
    else g.fillRect(snap(x + size / 2 - least / 2), snap(y + size / 2 - least / 2), least, least);
  }
  g.restore();
}

/** A faint colour over the land, in one piece so that no seams show. */
function drawRemembered(g, view, {chunks, rows}, color) {
  const side = chunks * 16, all = new Path2D(), snap = n => Math.round(n * view.ratio) / view.ratio;
  for (let i = 0; i < rows.length; i += 3) {
    const x = snap(markX(view, rows[i] * side)), y = snap(markY(view, rows[i + 1] * side));
    all.rect(x, y, snap(markX(view, (rows[i] + rows[i + 2]) * side)) - x, snap(markY(view, (rows[i + 1] + 1) * side)) - y);
  }
  g.save();
  g.fillStyle = color;
  g.globalAlpha = .3;
  g.fill(all);
  g.restore();
}

/** Trails nobody has seen there yet, so thin and dashed. The less sure, the fainter. */
function drawLikely(g, view, likely, color) {
  const edge = view.margin / view.ratio + 10, sure = new Path2D(), maybe = new Path2D();
  for (const [x1, z1, x2, z2, kind] of likely) {
    const ax = markX(view, x1), ay = markY(view, z1), bx = markX(view, x2), by = markY(view, z2);
    if (Math.max(ax, bx) < -edge || Math.max(ay, by) < -edge || Math.min(ax, bx) > view.width + edge || Math.min(ay, by) > view.height + edge) continue;
    const path = kind === 'LIKELY' ? sure : maybe;
    path.moveTo(ax, ay);
    path.lineTo(bx, by);
  }
  g.save();
  g.lineCap = 'butt';
  g.strokeStyle = color;
  g.lineWidth = 2;
  g.setLineDash([6, 4]);
  g.stroke(sure);
  g.globalAlpha = .55;
  g.lineWidth = 1.25;
  g.setLineDash([2, 5]);
  g.stroke(maybe);
  g.restore();
}

/** Every trail it followed, with arrows the way it flew. What is still open is big and full, and what is done is small and empty. */
function drawTrails(g, view, trails, color, portals) {
  for (const line of trails.lines) drawLine(g, view, line, color, 2.5);
  const arrows = new Path2D(), apart = 110;
  for (const line of trails.lines) for (const {points, start} of partsInView(view, line)) {
    // Counted from where the line begins, so they stay where they are when the map moves.
    let next = apart / 2 - start % apart;
    if (next < 0) next += apart;
    for (let i = 2; i < points.length; i += 2) {
      const x = points[i - 2], y = points[i - 1], dx = points[i] - x, dy = points[i + 1] - y, length = Math.hypot(dx, dy);
      for (; next < length; next += apart) pointer(arrows, x + dx * next / length, y + dy * next / length, dx / length, dy / length, 6);
      next -= length;
    }
  }
  outlined(g, arrows, color, color, 1);
  // The important ones are first, and have to be on top.
  for (const m of [...trails.marks].reverse()) drawTrailMark(g, view, m, m.kind === 'PORTAL' ? portals : color);
}

/** A triangle that points along x and y. */
function pointer(path, px, py, x, y, r) {
  path.moveTo(px + x * r, py + y * r);
  path.lineTo(px - x * r - y * r, py - y * r + x * r);
  path.lineTo(px - x * r + y * r, py - y * r - x * r);
  path.closePath();
}

function outlined(g, path, color, fill, width) {
  g.lineWidth = width + 3;
  g.strokeStyle = 'rgba(0,0,0,.7)';
  g.stroke(path);
  g.lineWidth = width;
  g.strokeStyle = color;
  if (fill) {
    g.fillStyle = fill;
    g.fill(path);
  }
  g.stroke(path);
}

function drawTrailMark(g, view, m, color) {
  const px = markX(view, m.x), py = markY(view, m.z), edge = view.margin / view.ratio + 40, shape = new Path2D();
  if (px < -edge || py < -edge || px > view.width + edge || py > view.height + edge) return;
  const yaw = (m.yaw ?? 0) * Math.PI / 180, x = -Math.sin(yaw), y = Math.cos(yaw), dark = '#16181f'; // yaw 0 is south, which is down
  switch (m.kind) {
    case 'SPLIT': case 'LEFT':
      shape.moveTo(px + x * 8, py + y * 8);
      shape.lineTo(px + x * 24, py + y * 24);
      outlined(g, shape, color, null, 3);
      return drawDot(g, view, m.x, m.z, 8, color);
    case 'END': case 'NOTHING':
      for (const side of [-1, 1]) {
        shape.moveTo(px - 5, py - 5 * side);
        shape.lineTo(px + 5, py + 5 * side);
      }
      return outlined(g, shape, color, null, 2.5);
    case 'FOUND':
      pointer(shape, px, py, x, y, 7);
      return outlined(g, shape, color, dark, 2);
    case 'PORTAL':
      shape.rect(px - 5, py - 5, 10, 10);
      return outlined(g, shape, '#fff', color, 1.5);
    default:
      shape.arc(px, py, 5, 0, 7);
      outlined(g, shape, color, dark, 2);
  }
}

/** What it works on now: the searched part is filled, a box has its outline, and a trail is a wide line with its saved splits. */
function drawJob(g, view, job, color) {
  const all = new Path2D();
  for (const p of job.searched) {
    for (let i = 0; i < p.length; i += 2) all[i ? 'lineTo' : 'moveTo'](markX(view, p[i]), markY(view, p[i + 1]));
    all.closePath();
  }
  g.save();
  g.fillStyle = g.strokeStyle = color;
  if (typeof document === 'undefined') {
    // One line around all of it: what lies inside is taken away again, which only works while nothing else is drawn.
    g.lineWidth = 5;
    g.stroke(all);
    g.globalCompositeOperation = 'destination-out';
    g.fill(all);
    g.globalCompositeOperation = 'source-over';
  }
  // Faint, so the colours of the map below stay what they are. One shape, so two parts on top of each other aren't darker there.
  g.globalAlpha = .12;
  g.fill(all);
  g.restore();
  if (job.outline.length) drawLine(g, view, [...job.outline, job.outline[0], job.outline[1]], color, 3);
  for (const path of job.path) drawLine(g, view, path, color, 4.5);
  for (let i = 0; i < job.splits.length; i += 2) drawDot(g, view, job.splits[i], job.splits[i + 1], 4.5, color);
}

function drawDot(g, view, x, z, radius, color) {
  const px = markX(view, x), py = markY(view, z), edge = view.margin / view.ratio + 20;
  if (px < -edge || py < -edge || px > view.width + edge || py > view.height + edge) return;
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

/** A diamond, full when it's a good one, with a line towards where it goes on. */
function drawLead(g, view, l, color) {
  const px = markX(view, l.x), py = markY(view, l.z), edge = view.margin / view.ratio + 40, r = 7;
  if (px < -edge || py < -edge || px > view.width + edge || py > view.height + edge) return;
  const shape = new Path2D();
  if (l.yaw !== null) {
    const yaw = l.yaw * Math.PI / 180, x = -Math.sin(yaw), y = Math.cos(yaw); // yaw 0 is south, which is down
    shape.moveTo(px + x * 8, py + y * 8);
    shape.lineTo(px + x * 24, py + y * 24);
  }
  shape.moveTo(px, py - r);
  shape.lineTo(px + r, py);
  shape.lineTo(px, py + r);
  shape.lineTo(px - r, py);
  shape.closePath();
  g.lineWidth = 6;
  g.strokeStyle = 'rgba(0,0,0,.7)';
  g.stroke(shape);
  g.lineWidth = 2.5;
  g.strokeStyle = color;
  g.fillStyle = l.good ? color : '#16181f';
  g.fill(shape);
  g.stroke(shape);
}

if (typeof document === 'undefined') {
  const STRIP = 200;
  let marks;
  self.onmessage = e => {
    const view = e.data.view;
    marks = e.data.marks ?? marks;
    const canvas = new OffscreenCanvas(Math.round(view.width * view.ratio) + view.margin * 2, Math.round(view.height * view.ratio) + view.margin * 2);
    drawMarks(canvas.getContext('2d'), view, marks);
    // In strips, since handing all of it to the graphics card at once would hold up a frame.
    const strips = [];
    for (let y = 0; y < canvas.height; y += STRIP) {
      const strip = new OffscreenCanvas(canvas.width, Math.min(STRIP, canvas.height - y));
      strip.getContext('2d').drawImage(canvas, 0, -y);
      strips.push(strip.transferToImageBitmap());
    }
    self.postMessage(strips, strips);
  };
}
