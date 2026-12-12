import { clamp } from "./catalog.js";

function norm(x, y) {
  const d = Math.hypot(x, y) || 1;
  return { x: x / d, y: y / d };
}

function pushSeat(seats, x, y, fx, fy, type) {
  seats.push({ x, y, f: norm(fx, fy), i: seats.length, type: type || "chair" });
}

export function buildGeom(s) {
  const W = s.W;
  const L = s.L;
  const n = s.people;
  const seats = [];
  const tables = [];
  let presenter = null;
  let crowded = false;

  if (s.layout === "boardroom") {
    const tw = clamp(W * 0.26, 0.9, 1.8);
    let ty0 = clamp(L * 0.26, 1.1, 2.6);
    let ty1 = L - 0.9;
    if (ty1 - ty0 < 0.8) {
      ty0 = Math.max(0.8, L * 0.3);
      ty1 = Math.max(ty0 + 0.8, L - 0.5);
    }
    const tx0 = W / 2 - tw / 2;
    const len = ty1 - ty0;
    tables.push({ x: tx0, y: ty0, w: tw, h: len, r: 0.25 });
    const end = n >= 3 && n % 2 === 1 ? 1 : 0;
    const side = n - end;
    const left = Math.ceil(side / 2);
    const right = Math.floor(side / 2);
    if (left > len / 0.55) crowded = true;
    for (let i = 0; i < left; i++) pushSeat(seats, tx0 - 0.38, ty0 + ((i + 0.5) * len) / left, 1, 0);
    for (let i = 0; i < right; i++) pushSeat(seats, tx0 + tw + 0.38, ty0 + ((i + 0.5) * len) / right, -1, 0);
    if (end) pushSeat(seats, W / 2, ty1 + 0.38, 0, -1);
  } else if (s.layout === "huddle") {
    const cx = W / 2;
    const cy = Math.max(1.3, L * 0.56);
    const r = clamp(Math.min(W, L) * 0.18, 0.45, 0.8);
    tables.push({ x: cx - r, y: cy - r, w: 2 * r, h: 2 * r, r });
    const step = n > 1 ? Math.min(58, 230 / (n - 1)) : 0;
    if (n > 7) crowded = true;
    for (let i = 0; i < n; i++) {
      const a = ((90 + (i - (n - 1) / 2) * step) * Math.PI) / 180;
      const x = cx + Math.cos(a) * (r + 0.42);
      const y = cy + Math.sin(a) * (r + 0.42);
      pushSeat(seats, x, y, cx - x, cy - y);
    }
  } else if (s.layout === "ushape") {
    const y0 = Math.min(1.8, L * 0.3);
    const y1 = L - 1.2;
    const ax = Math.min(1.1, W * 0.18);
    const aw = 0.55;
    tables.push(
      { x: ax, y: y0, w: aw, h: y1 - y0, r: 0.1 },
      { x: W - ax - aw, y: y0, w: aw, h: y1 - y0, r: 0.1 },
      { x: ax, y: y1, w: W - 2 * ax, h: aw, r: 0.1 }
    );
    const sideLen = y1 - y0;
    const backLen = W - 2 * ax - 2 * aw;
    const tot = 2 * sideLen + backLen;
    let nb = Math.round((n * backLen) / tot);
    const ns = n - nb;
    const nl = Math.ceil(ns / 2);
    const nr = Math.floor(ns / 2);
    if (nl > sideLen / 0.55) crowded = true;
    for (let i = 0; i < nl; i++) pushSeat(seats, ax - 0.32, y0 + ((i + 0.5) * sideLen) / nl, 1, 0);
    for (let i = 0; i < nr; i++) pushSeat(seats, W - ax + 0.32, y0 + ((i + 0.5) * sideLen) / nr, -1, 0);
    for (let i = 0; i < nb; i++) pushSeat(seats, ax + aw + ((i + 0.5) * backLen) / nb, y1 + aw + 0.32, 0, -1);
  } else if (s.layout === "classroom") {
    const perRow = Math.max(2, Math.min(8, Math.floor((W - 1.4) / 0.95)));
    const rows = Math.ceil(n / perRow);
    const y0 = Math.min(clamp(L * 0.24, 1.9, 3.0), Math.max(1.0, L - 1.4));
    let step = 1.05;
    if (y0 + rows * step > L - 0.9) {
      step = Math.max(0.7, (L - 0.9 - y0) / rows);
      if (step < 0.85) crowded = true;
    }
    const sp = Math.min(1.0, (W - 1.4) / perRow);
    let k = 0;
    for (let r = 0; r < rows; r++) {
      const y = y0 + r * step + 0.3;
      const inRow = Math.min(perRow, n - k);
      const off = r % 2 ? -0.18 : 0.18;
      const x0 = W / 2 - ((inRow - 1) * sp) / 2 + off;
      for (let i = 0; i < inRow; i++) {
        pushSeat(seats, x0 + i * sp, y, 0, -1, "square");
        k++;
      }
    }
    const pd = { x: W * 0.77, y: 1.35 };
    tables.push({ x: pd.x - 0.4, y: pd.y + 0.32, w: 0.8, h: 0.42, r: 0.03 });
    presenter = { x: pd.x, y: pd.y };
  } else if (s.layout === "lecture") {
    const perRow = Math.max(2, Math.min(10, Math.floor((W - 1.6) / 0.78)));
    const rows = Math.ceil(n / perRow);
    const y0 = Math.min(clamp(L * 0.33, 2.6, 3.8), Math.max(1.1, L - 1.75));
    let step = 1.35;
    if (y0 + rows * step > L - 1.0) {
      step = Math.max(0.8, (L - 1.0 - y0) / rows);
      if (step < 1.0) crowded = true;
    }
    let k = 0;
    for (let r = 0; r < rows; r++) {
      const y = y0 + r * step + 0.35;
      const inRow = Math.min(perRow, n - k);
      const sp = 0.72;
      const gap = 0.55;
      const groups = inRow > 6 ? [Math.ceil(inRow / 2), Math.floor(inRow / 2)] : [inRow];
      const tot = inRow * sp + (groups.length - 1) * gap;
      let x = W / 2 - tot / 2 + sp / 2;
      groups.forEach((g, gi) => {
        for (let i = 0; i < g; i++) {
          pushSeat(seats, x, y, 0, -1, "sofa");
          x += sp;
          k++;
        }
        if (gi < groups.length - 1) {
          tables.push({ x: x - sp / 2 + gap / 2 - 0.2, y: y - 0.2, w: 0.4, h: 0.4, r: 0.2, side: true });
          x += gap;
        }
      });
    }
    presenter = { x: W * 0.32, y: Math.min(clamp(L * 0.15, 1.1, 1.8), Math.max(0.7, y0 - 0.6)) };
  } else {
    const cols = Math.max(1, Math.floor((W + 0.2) / 3.9));
    const rows = Math.max(1, Math.floor((L - 1.0) / 2.95));
    const slots = cols * rows;
    const per = Math.min(9, Math.max(1, Math.ceil(n / slots)));
    const k = Math.min(slots, Math.ceil(n / per));
    let left = n;
    for (let c = 0; c < k; c++) {
      const m = Math.min(per, left);
      left -= m;
      const col = c % cols;
      const row = Math.floor(c / cols);
      const x0 = cols > 1 ? col * ((W - 3.75) / (cols - 1)) : 0;
      const y0 = k === 1 ? clamp(L * 0.52 - 1.125, 1.0, Math.max(1.0, L - 2.95)) : rows > 1 ? 1.0 + row * ((L - 1.0 - 2.95) / (rows - 1)) : 1.0;
      const sofaN = Math.min(Math.max(m - 3, 1), 3);
      let r = m - sofaN;
      const armN = Math.min(2, r);
      r -= armN;
      const backN = Math.min(3, r);
      r -= backN;
      const arm3 = Math.min(1, r);
      const sx = x0 + 0.55;
      const sp = 0.75;
      const sy0 = y0 + ((3 - sofaN) * sp) / 2;
      for (let i = 0; i < sofaN; i++) pushSeat(seats, sx, sy0 + (i + 0.5) * sp, 1, 0, "sofa");
      const tc = { x: x0 + 2.1, y: y0 + 1.125 };
      tables.push({ x: tc.x - 0.5, y: tc.y - 0.5, w: 1.0, h: 1.0, r: 0.5, round: true });
      const ay = armN + arm3 === 3 ? [-0.78, 0, 0.78] : armN === 1 ? [0] : [-0.625, 0.625];
      for (let i = 0; i < armN + arm3; i++) {
        const x = Math.min(x0 + 3.35, W - 0.42);
        const y = tc.y + ay[i];
        pushSeat(seats, x, y, tc.x - x, tc.y - y, "arm");
      }
      for (let i = 0; i < backN; i++) {
        const x = tc.x + (i - (backN - 1) / 2) * 0.8;
        const y = Math.min(tc.y + 1.3, L - 0.42);
        pushSeat(seats, x, y, tc.x - x, tc.y - y, "arm");
      }
    }
    if (left > 0) {
      crowded = true;
      const sp2 = Math.max(0.5, Math.min(0.8, (W - 0.8) / left));
      for (let i = 0; i < left; i++) pushSeat(seats, W / 2 + (i - (left - 1) / 2) * sp2, L - 0.4, 0, -1, "arm");
    }
  }

  return { W, L, seats, tables, crowded, presenter, display: { w: clamp(W * 0.4, 1.1, 3.4) } };
}

export function buildDevices(s, g, bundle) {
  const W = g.W;
  const L = g.L;
  const devs = [];
  let n = 0;
  const cam = (x, y, tx, ty, fov, label, front) => {
    const a = Math.atan2(ty - y, tx - x);
    devs.push({ kind: "cam", x, y, a, fov: (fov * Math.PI) / 180, label, front: !!front, n: ++n, tx, ty, mount: front ? "display" : "wall" });
  };
  const dev = (type, x, y, label, extra) => {
    devs.push(Object.assign({ kind: "dev", type, x, y, label, n: ++n }, extra || {}));
  };

  const key = bundle.cam;
  const tableC = g.tables.length
    ? { x: g.tables[0].x + g.tables[0].w / 2, y: g.tables[0].y + g.tables[0].h / 2 }
    : { x: W / 2, y: L / 2 };
  const seatY = g.seats.length ? g.seats.reduce((a, p) => a + p.y, 0) / g.seats.length : L / 2;
  const wide = 120;
  const narrow = 92;

  if (key === "C1") cam(W / 2, 0.12, W / 2, L, wide, "Huddly C1 videobar", true);
  if (key === "C1C") {
    cam(W / 2, 0.12, W / 2, L, wide, "Huddly C1 videobar", true);
    const off = Math.min(g.display.w / 2 + 0.4, W / 2 - 0.25);
    cam(W / 2 - off, 0.1, W * 0.78, L * 0.62, narrow, "Crew Add-On Camera (left of display)");
    cam(W / 2 + off, 0.1, W * 0.22, L * 0.62, narrow, "Crew Add-On Camera (right of display)");
  }
  if (key === "CREW3") {
    cam(W / 2, 0.12, W / 2, L, narrow, "Crew camera (front)", true);
    const y = clamp(seatY * 0.9, 0.8, L - 0.5);
    cam(0.1, y, W / 2, y, narrow, "Crew camera (left wall)");
    cam(W - 0.1, y, W / 2, y, narrow, "Crew camera (right wall)");
  }
  if (key === "CREW5" && g.presenter) {
    const P = g.presenter;
    const row1 = g.seats.length ? Math.min(...g.seats.map((p) => p.y)) : L * 0.4;
    cam(W / 2, 0.12, W / 2, L, narrow, "Crew camera (front wall, audience)", true);
    cam(0.1, clamp(L * 0.14, 0.8, 2), W * 0.32, L * 0.6, narrow, "Crew camera (left wall)");
    cam(W - 0.1, clamp(L * 0.14, 0.8, 2), W * 0.68, L * 0.6, narrow, "Crew camera (right wall)");
    cam(W / 2, row1 - 0.05, P.x, P.y, narrow, "Crew Add-On Camera (first row)");
    cam(W / 2, L - 0.1, P.x, P.y, narrow, "Crew Add-On Camera (rear wall)");
  } else if (key === "CREW5") {
    cam(W / 2, 0.12, W / 2, L, narrow, "Crew camera (front)", true);
    const ya = clamp(L * 0.32, 0.8, L - 0.5);
    const yb = clamp(L * 0.7, 0.8, L - 0.5);
    cam(0.1, ya, W / 2, ya, narrow, "Crew camera (left wall)");
    cam(W - 0.1, ya, W / 2, ya, narrow, "Crew camera (right wall)");
    cam(0.1, yb, W / 2, yb, narrow, "Crew Add-On Camera (left rear)");
    cam(W - 0.1, yb, W / 2, yb, narrow, "Crew Add-On Camera (right rear)");
  }

  const MEDIUM = 5.6;
  const CEIL_REACH = 3.0;
  devs.forEach((c) => {
    if (c.kind !== "cam" || c.front) return;
    const inside = c.x > 0.25 && c.x < W - 0.25 && c.y > 0.25 && c.y < L - 0.25;
    const d = Math.hypot(c.tx - c.x, c.ty - c.y);
    if (!inside && d <= MEDIUM) return;
    if (d > MEDIUM) {
      const k = (d - CEIL_REACH) / d;
      c.x += (c.tx - c.x) * k;
      c.y += (c.ty - c.y) * k;
      c.a = Math.atan2(c.ty - c.y, c.tx - c.x);
    }
    c.mount = "ceiling";
    if (!/ceiling mount/.test(c.label)) c.label += " (ceiling mount)";
  });

  if (bundle.audio === "tbd") dev("tbd", tableC.x, tableC.y, "Room audio (to be designed)");
  if (bundle.compute) dev("compute", Math.max(0.45, W / 2 - g.display.w / 2 - 1.0), 0.3, bundle.compute);
  if (bundle.ctrl) {
    const t = g.tables[0];
    const cx = t ? t.x + t.w / 2 : W / 2;
    const cy = t ? t.y + 0.25 : 1.2;
    dev("ctrl", cx, cy, bundle.ctrl);
  }
  if (s.whiteboard) {
    const by0 = Math.min(0.9, L * 0.2);
    const bl = Math.min(2.0, L * 0.45);
    dev("canvas", 0.75, by0 + bl / 2, "Huddly Canvas (whiteboard)", { board: { y0: by0, len: bl } });
  }
  return devs;
}

export function facings(s, g, spk) {
  const seats = g.seats;
  const n = seats.length;
  if (!n) return [];
  if (g.presenter) {
    const P = g.presenter;
    return seats.map((p, i) => (i === spk ? norm(P.x - p.x, P.y - p.y) : norm((P.x - p.x) * 0.6, P.y - p.y)));
  }
  return seats.map((p, i) => {
    if (i === spk) {
      let ox = 0;
      let oy = 0;
      let c = 0;
      seats.forEach((q, j) => {
        if (j !== i) {
          ox += q.x;
          oy += q.y;
          c++;
        }
      });
      if (!c) return norm(s.W / 2 - p.x, -p.y);
      const t = norm(ox / c - p.x, oy / c - p.y);
      return norm(t.x * 0.8 + p.f.x * 0.2, t.y * 0.8 + p.f.y * 0.2);
    }
    const sp = seats[spk];
    const t = norm(sp.x - p.x, sp.y - p.y);
    return norm(t.x * 0.85 + p.f.x * 0.15, t.y * 0.85 + p.f.y * 0.15);
  });
}

export function camView(c, p, f) {
  const dx = c.x - p.x;
  const dy = c.y - p.y;
  const d = Math.hypot(dx, dy) || 1;
  const u = { x: dx / d, y: dy / d };
  const ang = Math.atan2(p.y - c.y, p.x - c.x);
  let diff = Math.abs(((ang - c.a + Math.PI * 3) % (Math.PI * 2)) - Math.PI);
  const inFov = diff <= c.fov / 2;
  const cos = f.x * u.x + f.y * u.y;
  return { inFov, cos, dist: d };
}

export function bestCam(cams, p, f) {
  let best = null;
  cams.forEach((c, ci) => {
    const v = camView(c, p, f);
    if (!v.inFov) return;
    const score = v.cos * 2 - v.dist * 0.08 + (c.front ? 0.05 : 0.2);
    if (!best || score > best.score) best = { c, ci, v, score };
  });
  return best;
}

export function faceOnScore(s, g, cams) {
  if (!g.seats.length || !cams.length) return 0;
  const n = g.seats.length;
  let tot = 0;
  for (let i = 0; i < n; i++) {
    const f = facings(s, g, i);
    const b = bestCam(cams, g.seats[i], f[i]);
    tot += b ? clamp(b.v.cos, 0, 1) : 0;
  }
  return Math.round((tot / n) * 100);
}

export function frontOnlyScore(s, g, cams) {
  const front = cams.filter((c) => c.front);
  return faceOnScore(s, g, front.length ? front : cams.slice(0, 1));
}

export function planSVG(s, g, devs, { speaker = null, id = "pv" } = {}) {
  const pad = 28;
  const W = g.W;
  const L = g.L;
  const scale = 72;
  const vw = W * scale + pad * 2;
  const vh = L * scale + pad * 2;
  const x = (v) => pad + v * scale;
  const y = (v) => pad + v * scale;
  const parts = [];
  parts.push(`<rect x="${pad}" y="${pad}" width="${W * scale}" height="${L * scale}" fill="#f3f3f3" stroke="#111" stroke-width="1.2"/>`);
  const dw = g.display.w * scale;
  parts.push(`<rect x="${x(W / 2) - dw / 2}" y="${pad - 6}" width="${dw}" height="8" fill="#111"/>`);
  g.tables.forEach((t) => {
    const rx = (t.r || 0.08) * scale;
    parts.push(`<rect x="${x(t.x)}" y="${y(t.y)}" width="${t.w * scale}" height="${t.h * scale}" rx="${rx}" fill="#fff" stroke="#bbb"/>`);
  });
  g.seats.forEach((p, i) => {
    const sp = i === speaker;
    parts.push(`<circle cx="${x(p.x)}" cy="${y(p.y)}" r="${sp ? 8 : 6}" fill="${sp ? "#151515" : "#c4c4c4"}"/>`);
  });
  (devs || []).forEach((d) => {
    if (d.kind === "cam") {
      const len = 1.6 * scale;
      const a0 = d.a - d.fov / 2;
      const a1 = d.a + d.fov / 2;
      const p1 = `${x(d.x) + Math.cos(a0) * len},${y(d.y) + Math.sin(a0) * len}`;
      const p2 = `${x(d.x) + Math.cos(a1) * len},${y(d.y) + Math.sin(a1) * len}`;
      parts.push(`<path d="M${x(d.x)},${y(d.y)} L${p1} A${len},${len} 0 0 1 ${p2} Z" fill="rgba(0,0,0,.08)"/>`);
      parts.push(`<rect x="${x(d.x) - 5}" y="${y(d.y) - 5}" width="10" height="10" fill="#111"/>`);
    } else {
      parts.push(`<rect x="${x(d.x) - 4}" y="${y(d.y) - 4}" width="8" height="8" fill="#6b6b6b"/>`);
    }
  });
  parts.push(`<text x="${pad}" y="${vh - 8}" font-size="11" fill="#6f6f6f">${W.toFixed(1)} × ${L.toFixed(1)} m · display wall</text>`);
  return `<svg id="${id}" viewBox="0 0 ${vw} ${vh}" xmlns="http://www.w3.org/2000/svg">${parts.join("")}</svg>`;
}

export function thumbSVG(preset) {
  const s = { W: preset.W, L: preset.L, people: clamp(Math.round((preset.W * preset.L) / 3.2), 2, 16), layout: preset.layout, whiteboard: false };
  const g = buildGeom(s);
  return planSVG(s, g, [], { id: "t-" + preset.id });
}
