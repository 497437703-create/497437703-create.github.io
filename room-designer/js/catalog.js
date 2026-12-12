/** Public catalogue for the Lenovo + Huddly meeting-room planner prototype. */

export const URLS = {
  C1: "https://www.huddly.com/conference-cameras/c1/",
  C1C: "https://www.huddly.com/conference-cameras/c1-crew/",
  CREW: "https://www.huddly.com/conference-cameras/crew/",
  LENOVO: "https://www.huddly.com/lenovo/",
};

export const CAMERAS = {
  C1: {
    id: "C1",
    name: "Huddly C1",
    short: "C1",
    fov: 120,
    audio: true,
    facts: [
      "120° horizontal field of view",
      "16 microphones, stereo speakers",
      "Teams · Meet · Zoom certified",
    ],
    why: "One videobar for huddle and small rooms: camera, mics and speakers in a single bar under the display.",
  },
  C1C: {
    id: "C1C",
    name: "Huddly C1 Crew",
    short: "C1 Crew",
    fov: 120,
    addOnFov: 92,
    audio: true,
    multi: true,
    facts: [
      "C1 videobar + two add-on cameras",
      "AI picks the angle that sees the speaker",
      "16 microphones in the bar",
    ],
    why: "Medium rooms: people turn to each other. Two add-on cameras on the front wall give the AI a face-on shot.",
  },
  CREW3: {
    id: "CREW3",
    name: "Huddly Crew · 3 cameras",
    short: "Crew (3)",
    fov: 92,
    audio: false,
    multi: true,
    facts: [
      "Three 6K cameras",
      "AI director, on-device 3D room model",
      "Power and data over Ethernet",
    ],
    why: "Three cameras around a longer table. The AI director cuts as the conversation moves.",
  },
  CREW5: {
    id: "CREW5",
    name: "Huddly Crew · 5 cameras",
    short: "Crew (5)",
    fov: 92,
    audio: false,
    multi: true,
    facts: [
      "Five 6K cameras",
      "Lenovo ThinkSmart Core Gen 2 runs up to five cameras",
      "Boardrooms, training rooms, divisible spaces",
    ],
    why: "Large and extra-large rooms: five viewpoints, one AI director. Add-on cameras cover the far end of the table.",
  },
};

export const PRESETS = [
  { id: "huddle", label: "Huddle room", group: "S", W: 3, L: 3, layout: "huddle" },
  { id: "small", label: "Small meeting room", group: "S", W: 3.5, L: 4, layout: "boardroom" },
  { id: "medium", label: "Meeting room", group: "M", W: 5.5, L: 6, layout: "boardroom" },
  { id: "lounge", label: "Lounge / soft seating", group: "M", W: 5, L: 5, layout: "soft" },
  { id: "large", label: "Large meeting room", group: "L", W: 5.5, L: 10, layout: "boardroom" },
  { id: "board", label: "Boardroom", group: "XL", W: 7, L: 12, layout: "boardroom" },
  { id: "ushape", label: "U-shape room", group: "XL", W: 7, L: 8, layout: "ushape" },
  { id: "training", label: "Training room", group: "XL", W: 10, L: 10, layout: "classroom" },
  { id: "lecture", label: "All-hands space", group: "XL", W: 10, L: 10, layout: "lecture" },
];

export const GROUPS = [
  ["S", "Small", "2–6 people · huddle rooms and small meeting rooms"],
  ["M", "Medium", "6–12 people · meeting rooms and soft seating"],
  ["L", "Large", "12–16 people · large meeting rooms"],
  ["XL", "Extra Large", "16–40 people · boardrooms, training rooms and all-hands spaces"],
];

export const LAYOUTS = {
  huddle: "Huddle table",
  boardroom: "Meeting / boardroom table",
  ushape: "U-shape",
  classroom: "Classroom rows",
  lecture: "All-hands seating",
  soft: "Soft seating / lounge",
};

export const AREA_PER_PERSON = {
  huddle: 2.3,
  boardroom: 3.4,
  ushape: 3.4,
  classroom: 2.5,
  lecture: 2.5,
  soft: 4.2,
};

export const PLATFORMS = [
  { id: "teams", label: "Teams Rooms (Windows)", desc: "Native Microsoft Teams Rooms on Windows, with dedicated room compute and a touch controller." },
  { id: "android", label: "Teams / Zoom on Android", desc: "Teams Rooms or Zoom Rooms on Android, on a video bar or a ClickShare Hub." },
  { id: "zoom", label: "Zoom Rooms", desc: "Zoom Rooms with dedicated room compute." },
  { id: "meet", label: "Google Meet", desc: "Google Meet in the room, or people joining Meet from their laptop." },
  { id: "byod", label: "BYOD / any platform", desc: "People bring their own laptop and join on any platform." },
  { id: "unsure", label: "Not decided", desc: "Show every option that fits the room." },
];

export const STEPS = ["space", "size", "platform", "ecosystem", "design"];
export const STEP_LABEL = {
  space: "Space",
  size: "Size",
  platform: "Platform",
  ecosystem: "Ecosystem",
  design: "Your design",
};

export const TIER_RANGE = {
  huddle: "up to 4 people, rooms up to about 4 × 4 m",
  small: "up to 6 people and 5.5 m deep",
  medium: "up to 12 people and 8 m deep",
  large: "up to 16 people and 11 m deep",
  xl: "up to 40 people",
  flex: "lecture, training and divisible spaces",
};

export const TIER_META = {
  huddle: { label: "Small", people: "2–4 people" },
  small: { label: "Small", people: "4–6 people" },
  medium: { label: "Medium", people: "6–12 people" },
  large: { label: "Large", people: "12–16 people" },
  xl: { label: "Extra Large", people: "16–40 people" },
  flex: { label: "Extra Large", people: "Lecture · training · divisible" },
};

export const PARTNER_NAMES = {
  barco: "Barco",
  lenovo: "Lenovo",
  jabra: "Jabra",
  shure: "Shure",
  crestron: "Crestron",
};

export const FT = 0.3048;
export const FT_MIN = 7;
export const FT_MAX = 49;
export const PRESET_FT = {
  huddle: [10, 10],
  small: [12, 14],
  medium: [18, 20],
  large: [18, 32],
  board: [24, 40],
  ushape: [24, 26],
  lounge: [16, 16],
  training: [32, 32],
  lecture: [32, 32],
};

export const BRAND_COLOR = {
  Huddly: "#FF8A00",
  Lenovo: "#E2231A",
  Barco: "#0B6FB8",
  Shure: "#4D4D4D",
  Jabra: "#F2C200",
  Crestron: "#1F6B9A",
};

export function clamp(v, a, b) {
  return Math.max(a, Math.min(b, v));
}

export function r1(v) {
  return Math.round(v * 10) / 10;
}

export function esc(s) {
  return String(s).replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]));
}

export function toFt(m) {
  return Math.round(m / FT);
}

export function fmtLen(m, units) {
  return units === "ft" ? `${toFt(m)} ft` : `${r1(m)} m`;
}

export function autoPeople(W, L, layout) {
  return clamp(Math.round((W * L) / AREA_PER_PERSON[layout]), 1, 40);
}

export function tierOf(s) {
  if (s.divisible || s.layout === "lecture" || s.layout === "classroom") return "flex";
  const P = s.people;
  const big = Math.max(s.L, s.W * 0.8);
  let t;
  if (P <= 4 && s.L <= 4.2 && s.W <= 4.5 && s.W * s.L <= 11) t = "huddle";
  else if (P <= 6 && big <= 5.5) t = "small";
  else if (P <= 12 && big <= 8) t = "medium";
  else if (P <= 16 && big <= 11) t = "large";
  else t = "xl";
  if (s.layout === "soft") {
    t = P <= 8 && big <= 7 ? "medium" : P <= 16 && big <= 11 ? "large" : "xl";
  }
  return t;
}

export function camForTier(tier) {
  if (tier === "huddle" || tier === "small") return "C1";
  if (tier === "medium") return "C1C";
  return "CREW5";
}

export function bundlesFor(s, tier) {
  const cam = camForTier(tier);
  const sizeName = {
    huddle: "Small room",
    small: "Small room",
    medium: "Medium room",
    large: "Large room",
    xl: "Extra Large room",
    flex: "Extra Large room",
  }[tier];
  const camInfo = CAMERAS[cam];
  const lenovoAudio = camInfo.audio
    ? []
    : [["Audio", "Room microphones and speakers", "per design", "Not part of the Lenovo bundle — confirm with your reseller"]];

  const all = [
    {
      id: "lenovo",
      partner: "Lenovo",
      name: `Lenovo ThinkSmart + ${camInfo.name}`,
      sub: `${sizeName} bundle · native Microsoft Teams Rooms`,
      cam,
      platforms: ["teams", "zoom", "unsure"],
      extra: [
        ["Lenovo", "ThinkSmart Core Gen 2 + IP Controller kit", 1, "Room compute, touch controller and Link Box"],
        ...lenovoAudio,
      ],
      compute: "Lenovo ThinkSmart Core",
      ctrl: "IP Controller",
      audio: camInfo.audio ? "bar" : "tbd",
      note: "Teams certified native room setup. Managed in ThinkSmart Manager.",
    },
    {
      id: "barco-teams",
      partner: "Barco",
      name: `Barco ClickShare Hub ${s.dual ? "Pro" : "Core"} + ${camInfo.name}`,
      sub: `${sizeName} · Microsoft Teams Rooms on Android`,
      cam: tier === "large" ? "C1C" : cam,
      platforms: ["android", "unsure"],
      extra: [
        ["Barco", s.dual ? "ClickShare Hub Pro" : "ClickShare Hub Core", 1, "Teams Rooms system + wireless sharing"],
      ],
      compute: s.dual ? "ClickShare Hub Pro" : "ClickShare Hub Core",
      ctrl: "Control Panel",
      audio: CAMERAS[tier === "large" ? "C1C" : cam].audio ? "bar" : "tbd",
      note: "Hub Core for one display, Hub Pro for two displays.",
    },
    {
      id: "huddly",
      partner: "Huddly",
      name: `${camInfo.name} with your room system`,
      sub: "Huddly hardware only · Teams, Zoom and Meet certified",
      cam,
      platforms: ["teams", "zoom", "meet", "byod", "unsure"],
      extra: camInfo.audio ? [] : [["Audio", "Room microphones and speakers", "per design", "Pair with a partner audio kit"]],
      audio: camInfo.audio ? "bar" : "tbd",
      note: "Use with an existing room system, compute or laptop.",
    },
  ];

  all.forEach((b) => {
    const camRow = [["Huddly", CAMERAS[b.cam].name, 1, CAMERAS[b.cam].facts[0]]];
    if (b.cam === "C1C") camRow.push(["Huddly", "Crew Add-On Camera", 2, "Front-wall add-on cameras"]);
    if (b.cam === "CREW5") {
      camRow.length = 0;
      camRow.push(["Huddly", "Huddly Crew kit (3 cameras)", 1, "AI-directed multi-camera system"]);
      camRow.push(["Huddly", "Crew Add-On Camera", 2, "Extends Crew to 5 cameras"]);
    }
    if (b.cam === "CREW3") {
      camRow.length = 0;
      camRow.push(["Huddly", "Huddly Crew kit (3 cameras)", 1, "AI-directed multi-camera system"]);
    }
    b.components = camRow.concat(b.extra || []);
    if (s.whiteboard) b.components.push(["Huddly", "Huddly Canvas", 1, "Whiteboard content camera"]);
    b.compatible = b.platforms.includes(s.platform);
    if ((s.layout === "classroom" || s.layout === "lecture") && b.cam !== "CREW5") {
      b.compatible = false;
      b.sizeBlock = "Presenter rooms use the five-camera Crew";
    }
  });

  const order = {
    teams: ["lenovo", "huddly", "barco-teams"],
    zoom: ["lenovo", "huddly", "barco-teams"],
    android: ["barco-teams", "huddly", "lenovo"],
    meet: ["huddly", "barco-teams", "lenovo"],
    byod: ["huddly", "barco-teams", "lenovo"],
    unsure: ["lenovo", "barco-teams", "huddly"],
  }[s.platform];

  all.sort((a, b) => {
    const pa = s.partner !== "auto" && a.partner === s.partner ? -100 : 0;
    const pb = s.partner !== "auto" && b.partner === s.partner ? -100 : 0;
    const ca = a.compatible ? 0 : 1000;
    const cb = b.compatible ? 0 : 1000;
    const oa = order.indexOf(a.id);
    const ob = order.indexOf(b.id);
    return ca + pa + (oa < 0 ? 50 : oa) - (cb + pb + (ob < 0 ? 50 : ob));
  });
  return all;
}
