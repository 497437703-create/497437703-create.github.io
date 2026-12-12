import {
  PRESETS,
  GROUPS,
  LAYOUTS,
  PLATFORMS,
  STEPS,
  STEP_LABEL,
  TIER_META,
  TIER_RANGE,
  CAMERAS,
  PARTNER_NAMES,
  BRAND_COLOR,
  FT,
  FT_MIN,
  FT_MAX,
  PRESET_FT,
  clamp,
  r1,
  esc,
  toFt,
  fmtLen,
  autoPeople,
  tierOf,
  camForTier,
  bundlesFor,
} from "./catalog.js";
import { buildGeom, buildDevices, faceOnScore, frontOnlyScore, planSVG, thumbSVG, bestCam, facings } from "./geometry.js";

const $ = (id) => document.getElementById(id);

const S = {
  name: "Meeting room 1",
  W: 5.5,
  L: 6,
  layout: "boardroom",
  autoP: true,
  people: 10,
  platform: "teams",
  partner: "auto",
  whiteboard: false,
  dual: false,
  divisible: false,
  bundleId: null,
  units: /^en-US$/i.test((navigator.languages && navigator.languages[0]) || navigator.language || "") ? "ft" : "m",
  preset: "medium",
  custom: false,
  speaker: 0,
  cables: false,
  view: "3d",
  edit: false,
};

const QS = new URLSearchParams(location.search);
const partnerKey = (QS.get("partner") || "").toLowerCase();
const partnerName = PARTNER_NAMES[partnerKey] || "";
if (partnerName) S.partner = partnerName;

let step = "space";
const visited = new Set(["space"]);
let G = null;
let DEVS = [];
let BUNDLES = [];
let BUNDLE = null;
let TIER = "medium";
let scene = null;

function snapUnits() {
  if (S.units === "ft") {
    const p = S.preset && PRESET_FT[S.preset];
    if (p) {
      S.W = p[0] * FT;
      S.L = p[1] * FT;
    } else {
      S.W = clamp(toFt(S.W), FT_MIN, FT_MAX) * FT;
      S.L = clamp(toFt(S.L), FT_MIN, FT_MAX) * FT;
    }
  } else {
    S.W = clamp(Math.round(S.W * 10) / 10, 2, 15);
    S.L = clamp(Math.round(S.L * 10) / 10, 2, 15);
  }
}
snapUnits();

function compute() {
  if (S.autoP) S.people = autoPeople(S.W, S.L, S.layout);
  S.people = clamp(S.people, 1, 40);
  TIER = tierOf(S);
  G = buildGeom(S);
  BUNDLES = bundlesFor(S, TIER);
  BUNDLE = BUNDLES.find((b) => b.id === S.bundleId && b.compatible) || BUNDLES.find((b) => b.compatible) || BUNDLES[0];
  DEVS = buildDevices(S, G, BUNDLE);
  if (S.speaker >= G.seats.length) S.speaker = 0;
}

function fromHash() {
  const h = (location.hash || "").slice(1);
  return STEPS.includes(h) ? h : "space";
}

function go(name) {
  if (location.hash !== "#" + name) {
    try {
      location.hash = name;
    } catch (e) {
      show(name);
    }
  } else show(name);
}

window.addEventListener("hashchange", () => show(fromHash()));

function show(name) {
  step = name;
  visited.add(name);
  document.querySelectorAll(".step").forEach((s) => (s.hidden = s.dataset.step !== name));
  window.scrollTo(0, 0);
  renderAll();
  if (name === "design" && scene && scene.ready) {
    scene.needFit = true;
    scene.start();
    requestAnimationFrame(() => scene.rebuild(S, G, DEVS, { cables: S.cables, edit: S.edit }));
  } else if (scene) {
    scene.stop();
  }
}

document.addEventListener("click", (e) => {
  const g = e.target.closest("[data-go]");
  if (g) {
    e.preventDefault();
    go(g.dataset.go);
  }
});

function sumFor(st) {
  const t = TIER_META[TIER];
  if (st === "space") return (PRESETS.find((p) => p.id === S.preset) || {}).label || "Custom room";
  if (st === "size") return `${t.label} · ${S.people} people`;
  if (st === "platform") return PLATFORMS.find((p) => p.id === S.platform).label;
  if (st === "ecosystem") return BUNDLE.partner === "Huddly" ? "Huddly only" : BUNDLE.partner;
  return CAMERAS[BUNDLE.cam].name;
}

function renderStepper() {
  const cur = STEPS.indexOf(step);
  $("stepper").innerHTML = STEPS.map((s, i) => {
    const done = i < cur || (visited.has(s) && i !== cur);
    const current = i === cur ? ' aria-current="step"' : "";
    const mark = i < cur ? "✓" : i + 1;
    const small = visited.has(s) || i < cur ? esc(sumFor(s)) : "";
    return `<li><button data-go="${s}" class="${done ? "done" : ""}"${current}><i>${mark}</i><b>${STEP_LABEL[s]}</b><small>${small}</small></button></li>`;
  }).join("");
}

function renderSpaces() {
  const host = $("spaces");
  if (!host.children.length) {
    host.innerHTML = GROUPS.map(([k, name, desc]) => {
      const cards = PRESETS.filter((p) => p.group === k)
        .map((p) => {
          const people = autoPeople(p.W, p.L, p.layout);
          const sys = CAMERAS[camForTier(tierOf({ ...S, W: p.W, L: p.L, layout: p.layout, people, divisible: false }))].name;
          const pres = p.layout === "classroom" || p.layout === "lecture";
          return `<button class="space" data-p="${p.id}" aria-pressed="false">
            <div class="ill">${thumbSVG(p)}</div>
            <h3>${p.label}</h3>
            <div class="meta">${pres ? "1 presenter, up to 40 seats" : "About " + people + " people"} · ${p.W} × ${p.L} m</div>
            <div class="sys"><span>${sys}${pres ? " · Presenter experience" : ""}</span></div>
          </button>`;
        })
        .join("");
      return `<div class="pgroup"><div class="pghead"><h2>${name}</h2><p>${desc}</p></div><div class="spaces">${cards}</div></div>`;
    }).join("");
  }
  host.querySelectorAll(".space").forEach((b) => {
    b.setAttribute("aria-pressed", !S.custom && b.dataset.p === S.preset ? "true" : "false");
  });
}

$("spaces").addEventListener("click", (e) => {
  const b = e.target.closest(".space");
  if (!b) return;
  setPreset(b.dataset.p);
  go("size");
});

function setPreset(id) {
  const p = PRESETS.find((x) => x.id === id);
  if (!p) return;
  Object.assign(S, {
    W: p.W,
    L: p.L,
    layout: p.layout,
    autoP: true,
    preset: id,
    divisible: false,
    bundleId: null,
    custom: false,
    speaker: p.layout === "classroom" || p.layout === "lecture" ? 0 : 0,
    name: p.label + " 1",
    edit: false,
  });
  if (S.units === "ft") snapUnits();
  if (scene) scene.needFit = true;
}

function renderSize() {
  const ftU = S.units === "ft";
  ["wNum", "lNum"].forEach((id) => {
    const el = $(id);
    el.step = ftU ? "1" : "0.1";
    el.min = ftU ? FT_MIN : 2;
    el.max = ftU ? FT_MAX : 15;
  });
  ["wRange", "lRange"].forEach((id) => {
    const el = $(id);
    el.min = ftU ? FT_MIN * FT : 2;
    el.max = ftU ? FT_MAX * FT : 15;
    el.step = ftU ? FT : 0.1;
  });
  $("maxNote").innerHTML = ftU
    ? `Up to ${FT_MAX} × ${FT_MAX} ft and 40 people. Larger space? Talk to a reseller.`
    : "Up to 15 × 15 m and 40 people. Larger space? Talk to a reseller.";
  if (document.activeElement !== $("wNum")) $("wNum").value = ftU ? toFt(S.W) : r1(S.W);
  if (document.activeElement !== $("lNum")) $("lNum").value = ftU ? toFt(S.L) : r1(S.L);
  $("wRange").value = S.W;
  $("lRange").value = S.L;
  $("layout").value = S.layout;
  $("pRange").value = S.people;
  $("pOut").textContent = S.people;
  $("autoP").setAttribute("aria-pressed", S.autoP);
  $("capHint").textContent = S.autoP
    ? "Estimated from the floor area and furniture. Move the slider to set it yourself."
    : `About ${autoPeople(S.W, S.L, S.layout)} seats fit. Press Auto to use the estimate.`;
  $("uM").setAttribute("aria-pressed", S.units === "m");
  $("uF").setAttribute("aria-pressed", S.units === "ft");
  $("preview").innerHTML = planSVG(S, G, DEVS, { id: "pv" });
  const t = TIER_META[TIER];
  const core = CAMERAS[camForTier(TIER)];
  $("sizeResult").innerHTML = `<div><div class="r1">${t.label} room · ${fmtLen(S.W, S.units)} × ${fmtLen(S.L, S.units)} · ${S.people} people</div><div class="r2">${core.name}</div></div><div class="r3">Sized for ${TIER_RANGE[TIER]}. The recommendation changes as the room grows.</div>`;
  $("navSize").innerHTML = `<b>${t.label} room</b>, ${S.people} people`;
  if (G.crowded) $("navSize").innerHTML += ` · <span class="warn">tight for this many people</span>`;
}

function renderPlatforms() {
  $("platforms").innerHTML = PLATFORMS.map(
    (p) =>
      `<button class="card" data-v="${p.id}" aria-pressed="${p.id === S.platform}"><h3>${p.label}</h3><p>${p.desc}</p></button>`
  ).join("");
  const n = BUNDLES.filter((b) => b.compatible).length;
  $("navPlatform").innerHTML = `<b>${PLATFORMS.find((p) => p.id === S.platform).label}</b> · ${n} bundle${n === 1 ? "" : "s"} fit your room`;
}

$("platforms").addEventListener("click", (e) => {
  const b = e.target.closest(".card");
  if (!b) return;
  S.platform = b.dataset.v;
  S.bundleId = null;
  renderAll();
});

function renderEco() {
  const ok = BUNDLES.filter((b) => b.compatible);
  const no = BUNDLES.filter((b) => !b.compatible);
  $("ecoLede").textContent = `Bundles that fit a ${TIER_META[TIER].label.toLowerCase()} room on ${PLATFORMS.find((p) => p.id === S.platform).label}. The best match is selected.`;
  $("bundles").innerHTML = ok
    .map((b, i) => {
      const color = BRAND_COLOR[b.partner] || "#000";
      return `<button class="card" data-b="${b.id}" aria-pressed="${b === BUNDLE}">
        ${i ? "" : '<span class="tag">Best match</span>'}
        <span class="eyebrow partner" style="--pc:${color}">${b.partner === "Huddly" ? "Huddly only" : b.partner}</span>
        <h3>${esc(b.name)}</h3>
        <p>${esc(b.sub)}</p>
        <ul>${b.components.map((c) => `<li><span><b>${esc(c[0])}</b>${esc(c[1])}</span><span>× ${esc(c[2])}</span></li>`).join("")}</ul>
      </button>`;
    })
    .join("");
  $("unavail").innerHTML = no.length
    ? ("<summary>" + no.length + " other bundle" + (no.length === 1 ? "" : "s") +
       (no.length === 1 ? " doesn't" : " don't") + " fit this room or platform</summary><ul>" +
       no.map((b) => "<li>" + esc(b.name) + ": " + esc(b.sizeBlock || ("not for " + PLATFORMS.find((p) => p.id === S.platform).label)) + "</li>").join("") +
       "</ul>")
    : "";
  $("unavail").hidden = !no.length;
  $("wb").checked = S.whiteboard;
  $("div").checked = S.divisible;
  $("dual").checked = !!S.dual;
  $("navEco").innerHTML = `<b>${esc(BUNDLE.name)}</b>`;
}

$("bundles").addEventListener("click", (e) => {
  const b = e.target.closest(".card");
  if (!b) return;
  S.bundleId = b.dataset.b;
  renderAll();
});
$("wb").addEventListener("change", (e) => {
  S.whiteboard = e.target.checked;
  renderAll();
});
$("div").addEventListener("change", (e) => {
  S.divisible = e.target.checked;
  renderAll();
});
$("dual").addEventListener("change", (e) => {
  S.dual = e.target.checked;
  renderAll();
});

const lenIn = (v) => (S.units === "ft" ? clamp(Math.round(v), FT_MIN, FT_MAX) * FT : clamp(v, 2, 15));
const lenSl = (v) => (S.units === "ft" ? clamp(toFt(v), FT_MIN, FT_MAX) * FT : v);
$("wNum").addEventListener("change", (e) => {
  const v = parseFloat(e.target.value);
  if (!isNaN(v)) {
    S.W = lenIn(v);
    S.preset = null;
    renderAll();
  }
});
$("lNum").addEventListener("change", (e) => {
  const v = parseFloat(e.target.value);
  if (!isNaN(v)) {
    S.L = lenIn(v);
    S.preset = null;
    renderAll();
  }
});
$("wRange").addEventListener("input", (e) => {
  S.W = lenSl(parseFloat(e.target.value));
  S.preset = null;
  renderAll();
});
$("lRange").addEventListener("input", (e) => {
  S.L = lenSl(parseFloat(e.target.value));
  S.preset = null;
  renderAll();
});
$("layout").addEventListener("change", (e) => {
  S.layout = e.target.value;
  S.preset = null;
  renderAll();
});
$("pRange").addEventListener("input", (e) => {
  S.people = parseInt(e.target.value, 10);
  S.autoP = false;
  renderAll();
});
$("autoP").addEventListener("click", () => {
  S.autoP = !S.autoP;
  renderAll();
});
$("uM").addEventListener("click", () => {
  if (S.units === "m") return;
  S.units = "m";
  snapUnits();
  if (scene) scene.needFit = true;
  renderAll();
});
$("uF").addEventListener("click", () => {
  if (S.units === "ft") return;
  S.units = "ft";
  snapUnits();
  if (scene) scene.needFit = true;
  renderAll();
});

function renderDesign() {
  const cam = CAMERAS[BUNDLE.cam];
  const t = TIER_META[TIER];
  $("dsum").innerHTML = [
    ["Space", (PRESETS.find((p) => p.id === S.preset) || { label: "Custom room" }).label, "space"],
    ["Size", `${fmtLen(S.W, S.units)} × ${fmtLen(S.L, S.units)} · ${S.people} people`, "size"],
    ["Platform", PLATFORMS.find((p) => p.id === S.platform).label, "platform"],
    ["Ecosystem", BUNDLE.partner, "ecosystem"],
  ]
    .map(([k, v, go]) => `<span class="chip"><b>${k}</b> ${esc(v)} <button class="lnk" data-go="${go}">Edit</button></span>`)
    .join("");
  $("sysName").textContent = BUNDLE.name;
  $("sysWhy").textContent = cam.why + " " + (BUNDLE.note || "");
  $("partnerBadge").textContent = BUNDLE.partner;
  $("partnerBadge").style.color = BRAND_COLOR[BUNDLE.partner] || "#000";

  $("legend").innerHTML = DEVS.map((d, i) => {
    const mark = d.kind === "cam" ? i + 1 : "■";
    return `<div><i class="${d.kind === "cam" ? "" : "dev"}">${mark}</i>${esc(d.label)}</div>`;
  }).join("");

  const multi = cam.multi;
  const score = faceOnScore(S, G, DEVS.filter((d) => d.kind === "cam"));
  const base = frontOnlyScore(S, G, DEVS.filter((d) => d.kind === "cam"));
  $("scoreMain").textContent = score + "%";
  $("scoreMainLbl").textContent = multi ? "Face-on with this camera layout" : "Coverage with this camera";
  $("barMain").style.width = score + "%";
  $("scoreBase").textContent = base + "%";
  $("barBase").style.width = base + "%";
  $("spaceNote").innerHTML = `<b>${t.label} room.</b> ${cam.why} Depth is measured from the display wall.`;

  $("sysFacts").innerHTML = cam.facts.map((f) => `<span>${esc(f)}</span>`).join("");
  $("bomBundle").textContent = BUNDLE.name;
  $("bomBody").innerHTML = BUNDLE.components
    .map((c) => `<tr><td>${esc(c[0])}</td><td>${esc(c[1])}</td><td class="role">${esc(c[3] || "")}</td><td class="q">${esc(c[2])}</td></tr>`)
    .join("");
  $("bomNote").textContent = "Indicative bill of materials for this prototype. Confirm SKUs and quantities with your reseller.";

  $("wiring").innerHTML = wireHTML(BUNDLE);
  $("wireNotes").textContent = "Runs follow walls and the ceiling. Indicative — not a site survey.";

  $("steps").innerHTML = [
    ["Mount", "Place the camera on the display wall. Side cameras sit on the long walls, at least 40 cm from a corner."],
    ["Connect", BUNDLE.partner === "Lenovo" ? "ThinkSmart Core Gen 2 is the room PC. The IP Controller talks to the Link Box over PoE. Cameras join the same network." : "Connect cameras to the room compute over USB or Ethernet."],
    ["Meet", "The AI director frames whoever is speaking. Tap a person in the 3D view to preview that shot."],
  ]
    .map((s, i) => `<div class="how"><i>${i + 1}</i><div><b>${s[0]}</b><p>${s[1]}</p></div></div>`)
    .join("");

  renderFarView();
  $("editbar").hidden = !S.edit;
  $("cableKey").hidden = !S.cables;
  document.querySelectorAll("#views button").forEach((b) => {
    if (b.dataset.v === "cables") b.setAttribute("aria-pressed", S.cables);
    else if (b.dataset.v === "3d" || b.dataset.v === "top") b.setAttribute("aria-pressed", S.view === b.dataset.v);
  });
}

function wireHTML(b) {
  const nodes = [];
  nodes.push(`<div class="wbox cam">Camera · ${esc(CAMERAS[b.cam].short)}</div>`);
  if (b.partner === "Lenovo") {
    nodes.push(`<div class="wbox">Lenovo Link Box</div>`);
    nodes.push(`<div class="wbox">ThinkSmart Core Gen 2</div>`);
    nodes.push(`<div class="wbox">IP Controller</div>`);
  } else if (b.compute) nodes.push(`<div class="wbox">${esc(b.compute)}</div>`);
  nodes.push(`<div class="wbox">Display</div>`);
  return `<div class="wiregrid">${nodes.join("")}</div>
    <p class="note">USB from compute to display. Network / PoE to cameras and the controller. HDMI to the screen.</p>`;
}

function renderFarView() {
  const host = $("farOverlay");
  const cams = DEVS.filter((d) => d.kind === "cam");
  const f = facings(S, G, S.speaker);
  const p = G.seats[S.speaker];
  const best = p ? bestCam(cams, p, f[S.speaker] || p.f) : null;
  const tiles = G.seats
    .map((seat, i) => {
      const b = bestCam(cams, seat, f[i] || seat.f);
      const left = clamp(((seat.x / G.W) * 70 + 12), 4, 88);
      const top = clamp(18 + (seat.y / G.L) * 58, 8, 78);
      return `<div class="tile ${i === S.speaker ? "spk" : ""}" style="left:${left}%;top:${top}%;width:18%;height:22%"><span>${i === S.speaker ? "Speaking" : "Seat " + (i + 1)}</span></div>`;
    })
    .slice(0, 6)
    .join("");
  host.innerHTML = `<div class="cap">${best ? best.c.label : "Camera"} · ${S.people} in room</div>${tiles}`;
}

function renderAll() {
  compute();
  renderStepper();
  if (step === "space") renderSpaces();
  if (step === "size") renderSize();
  if (step === "platform") renderPlatforms();
  if (step === "ecosystem") renderEco();
  if (step === "design") {
    renderDesign();
    const fallback = $("planFallback");
    if (fallback) {
      fallback.innerHTML = planSVG(S, G, DEVS, { speaker: S.speaker, id: "iso" });
      fallback.hidden = !!(scene && scene.ready);
    }
    if (scene && scene.ready) scene.rebuild(S, G, DEVS, { cables: S.cables, edit: S.edit });
  }
}

$("tabs").addEventListener("click", (e) => {
  const t = e.target.closest("[data-t]");
  if (!t) return;
  document.querySelectorAll(".tab").forEach((b) => b.setAttribute("aria-selected", b === t));
  ["exp", "bom", "wire", "how"].forEach((id) => {
    $("tp-" + id).hidden = t.dataset.t !== id;
  });
});

$("views").addEventListener("click", (e) => {
  const b = e.target.closest("[data-v]");
  if (!b || !scene) return;
  const v = b.dataset.v;
  if (v === "cables") {
    S.cables = !S.cables;
  } else if (v === "fit") {
    scene.needFit = true;
    scene.fit(S.view);
  } else {
    S.view = v;
    scene.setView(v);
  }
  renderAll();
});

$("editLayout").addEventListener("click", () => {
  S.edit = true;
  renderAll();
});
$("editTop").addEventListener("click", () => {
  S.edit = true;
  renderAll();
});
$("doneCustom").addEventListener("click", () => {
  S.edit = false;
  renderAll();
});
$("resetCustom").addEventListener("click", () => {
  S.edit = false;
  if (S.preset) setPreset(S.preset);
  renderAll();
});
$("addCam").addEventListener("click", () => {
  if (BUNDLE.cam === "C1") S.bundleId = "lenovo";
  const extra = { kind: "cam", x: S.W * 0.2, y: S.L * 0.5, a: 0, fov: (92 * Math.PI) / 180, label: "Added camera", front: false, n: DEVS.length + 1, tx: S.W / 2, ty: S.L / 2, mount: "wall" };
  extra.a = Math.atan2(extra.ty - extra.y, extra.tx - extra.x);
  DEVS.push(extra);
  if (scene) scene.rebuild(S, G, DEVS, { cables: S.cables, edit: true });
  renderDesign();
});
$("nextBtn").addEventListener("click", () => {
  S.speaker = (S.speaker + 1) % Math.max(1, G.seats.length);
  if (scene) scene.applySpeaker(S.speaker);
  renderFarView();
});

function designBrief() {
  return [
    S.name,
    `${TIER_META[TIER].label} room · ${fmtLen(S.W, S.units)} × ${fmtLen(S.L, S.units)} · ${S.people} people`,
    `Furniture: ${LAYOUTS[S.layout]}`,
    `Platform: ${PLATFORMS.find((p) => p.id === S.platform).label}`,
    `Bundle: ${BUNDLE.name}`,
    ...BUNDLE.components.map((c) => `  - ${c[0]} ${c[1]} × ${c[2]}`),
    `Cameras: ${DEVS.filter((d) => d.kind === "cam").map((d) => d.label).join("; ")}`,
  ].join("\n");
}

$("copyBrief").addEventListener("click", async () => {
  try {
    await navigator.clipboard.writeText(designBrief());
    $("pdfStatus").textContent = "Design brief copied.";
  } catch (e) {
    $("pdfStatus").textContent = designBrief();
  }
});
$("pdfBtn").addEventListener("click", () => downloadBrief());
$("pdfTop").addEventListener("click", () => downloadBrief());
function downloadBrief() {
  const blob = new Blob([designBrief()], { type: "text/plain;charset=utf-8" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = `${S.name.replace(/[^\w\s-]/g, "").trim() || "room"}-design.txt`;
  a.click();
  $("pdfStatus").textContent = "Downloaded a local design brief (this prototype does not send it to Huddly).";
}
$("shareDesign").addEventListener("click", async () => {
  const url = location.href.split("#")[0] + "#design";
  try {
    await navigator.clipboard.writeText(url);
    $("pdfStatus").textContent = "Link copied.";
  } catch (e) {
    $("pdfStatus").textContent = url;
  }
});

$("camBtn").addEventListener("click", () => {
  const box = $("camSel");
  box.hidden = !box.hidden;
  if (!box.hidden) {
    box.innerHTML = Object.values(CAMERAS)
      .map(
        (c) =>
          `<button class="camopt" data-cam="${c.id}" aria-pressed="${BUNDLE.cam === c.id}"><b>${c.name}</b><span>${c.facts[0]}</span></button>`
      )
      .join("");
  }
});
$("camSel").addEventListener("click", (e) => {
  const b = e.target.closest("[data-cam]");
  if (!b) return;
  const want = b.dataset.cam;
  const match = BUNDLES.find((x) => x.cam === want && x.compatible) || BUNDLES.find((x) => x.cam === want);
  if (match) S.bundleId = match.id;
  $("camSel").hidden = true;
  if (scene) scene.needFit = true;
  renderAll();
});

async function bootScene() {
  try {
    const { RoomScene } = await import("./scene.js");
    scene = new RoomScene($("c3d"), $("viewer"));
  } catch (e) {
    scene = { ready: false };
  }
  if (!scene || !scene.ready) {
    $("c3d").hidden = true;
    $("planFallback").hidden = false;
    return;
  }
  $("planFallback").hidden = true;
  $("c3d").hidden = false;
  scene.onPickPerson = (i) => {
    if (i < 0) return;
    S.speaker = i;
    scene.applySpeaker(i);
    renderFarView();
  };
  scene.onResizeRoom = (W, L) => {
    S.W = r1(W);
    S.L = r1(L);
    S.preset = null;
    S.autoP = true;
    compute();
    scene.rebuild(S, G, DEVS, { cables: S.cables, edit: S.edit });
    renderDesign();
    renderStepper();
  };
  scene.onMoveCam = (i, x, z) => {
    const cams = DEVS.filter((d) => d.kind === "cam");
    const c = cams[i];
    if (!c) return;
    c.x = x;
    c.y = z;
    c.a = Math.atan2(c.ty - c.y, c.tx - c.x);
    const wall = c.x < 0.3 || c.x > S.W - 0.3 || c.y < 0.3 || c.y > S.L - 0.3;
    c.mount = c.front ? "display" : wall ? "wall" : "ceiling";
    scene.rebuild(S, G, DEVS, { cables: S.cables, edit: true });
  };
  if (step === "design") {
    scene.start();
    scene.needFit = true;
    scene.rebuild(S, G, DEVS, { cables: S.cables, edit: S.edit });
  }
}

function bootBrand() {
  if (partnerName) {
    $("cobrand").textContent = "with " + partnerName;
    $("cobrand").hidden = false;
    document.body.classList.add("partner-lenovo");
    $("protoNote").textContent = `Lenovo partner view. Bundles that fit ThinkSmart + Huddly are ranked first.`;
  }
}

bootBrand();
setPreset("medium");
show(fromHash());
bootScene();
