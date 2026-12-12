import * as THREE from "three";
import { OrbitControls } from "three/addons/controls/OrbitControls.js";
import { clamp } from "./catalog.js";

const H = 2.7;

function std(c, o = {}) {
  return new THREE.MeshStandardMaterial(Object.assign({ color: c, roughness: 0.92, metalness: 0 }, o));
}

const M = {
  floor: std("#e6e6e6"),
  plinth: std("#d2d2d2"),
  wall: std("#fafafa"),
  table: std("#ffffff"),
  leg: std("#8f8f8f"),
  chair: std("#cfcfcf"),
  sofa: std("#d9d9d9"),
  fig: std("#a9a9a9", { roughness: 0.5 }),
  figSpk: std("#2e2e2e", { roughness: 0.7 }),
  head: std("#d9d9d9"),
  headSpk: std("#151515"),
  hair: std("#2b2b2b"),
  eye: std("#111111"),
  dev: std("#111111", { roughness: 0.5 }),
  devGrey: std("#6b6b6b", { roughness: 0.6 }),
  board: std("#111111", { roughness: 0.25, metalness: 0.15 }),
  glass: std("#050505", { roughness: 0.15, metalness: 0.2 }),
  cone: new THREE.MeshBasicMaterial({ color: "#000000", transparent: true, opacity: 0.06, depthWrite: false, side: THREE.DoubleSide }),
  coneOn: new THREE.MeshBasicMaterial({ color: "#000000", transparent: true, opacity: 0.16, depthWrite: false, side: THREE.DoubleSide }),
  handle: new THREE.MeshBasicMaterial({ color: "#000000" }),
  usb: new THREE.LineBasicMaterial({ color: "#2B59D9", linewidth: 2 }),
  poe: new THREE.LineDashedMaterial({ color: "#1E5A44", dashSize: 0.12, gapSize: 0.08 }),
  hdmi: new THREE.LineDashedMaterial({ color: "#D9412B", dashSize: 0.06, gapSize: 0.08 }),
};

function box(w, h, d, mat, x, y, z, parent) {
  const m = new THREE.Mesh(new THREE.BoxGeometry(w, h, d), mat);
  m.position.set(x, y, z);
  parent.add(m);
  return m;
}

function person(parent, x, z, yaw) {
  const g = new THREE.Group();
  g.position.set(x, 0, z);
  g.rotation.y = yaw;
  const body = new THREE.Mesh(new THREE.BoxGeometry(0.22, 0.48, 0.16), M.fig);
  body.position.y = 0.58;
  const head = new THREE.Mesh(new THREE.BoxGeometry(0.16, 0.16, 0.16), M.head);
  head.position.y = 0.94;
  const hair = new THREE.Mesh(new THREE.BoxGeometry(0.17, 0.06, 0.17), M.hair);
  hair.position.y = 1.04;
  const list = [body, head, hair];
  g.add(body, head, hair);
  parent.add(g);
  return { g, head, list, yaw };
}

function fovCone(fov, depth) {
  const geo = new THREE.ConeGeometry(Math.tan(fov / 2) * depth, depth, 24, 1, true);
  geo.translate(0, -depth / 2, 0);
  geo.rotateX(-Math.PI / 2);
  return geo;
}

function addLights(scene, W, L) {
  const hemi = new THREE.HemisphereLight("#ffffff", "#d0d0d0", 1.05);
  const dir = new THREE.DirectionalLight("#ffffff", 0.55);
  dir.position.set(W * 0.25, 5.5, L * 0.2);
  dir.target.position.set(W / 2, 0, L / 2);
  const fill = new THREE.DirectionalLight("#ffffff", 0.22);
  fill.position.set(W, 3, L);
  scene.add(hemi, dir, dir.target, fill);
  return [hemi, dir, fill];
}

export class RoomScene {
  constructor(canvas, host) {
    this.host = host;
    this.canvas = canvas;
    this.ready = false;
    this.needFit = true;
    this.view = "3d";
    this.cables = false;
    this.edit = false;
    this.speaker = 0;
    this.onResizeRoom = null;
    this.onPickPerson = null;
    this.onMoveCam = null;
    try {
      this.renderer = new THREE.WebGLRenderer({ canvas, antialias: true, powerPreference: "low-power" });
    } catch (e) {
      return;
    }
    this.renderer.setPixelRatio(Math.min(window.devicePixelRatio || 1, 1.5));
    this.renderer.outputColorSpace = THREE.SRGBColorSpace;
    this.scene = new THREE.Scene();
    this.scene.background = new THREE.Color("#ededed");
    this.cam = new THREE.PerspectiveCamera(32, 1.6, 0.1, 300);
    this.controls = new OrbitControls(this.cam, canvas);
    this.controls.enableDamping = true;
    this.controls.dampingFactor = 0.09;
    this.controls.maxPolarAngle = Math.PI * 0.495;
    this.controls.minDistance = 2;
    this.controls.maxDistance = 90;
    canvas.style.touchAction = "pan-y";
    this.ray = new THREE.Raycaster();
    this.pointer = new THREE.Vector2();
    this.drag = null;
    this.roomGroup = null;
    this.people = [];
    this.cams = [];
    this.handles = [];
    this.lights = [];
    this.S = null;
    this.G = null;
    this.running = false;
    this.ready = true;
    this._bind();
    this._size();
    new ResizeObserver(() => this._size()).observe(host);
  }

  _bind() {
    const canvas = this.canvas;
    const host = this.host;
    let tipT = 0;
    host.addEventListener(
      "wheel",
      (e) => {
        const z = e.ctrlKey || e.metaKey;
        this.controls.enableZoom = z;
        if (!z) {
          const h = document.getElementById("zoomTip");
          if (h) {
            h.classList.add("on");
            clearTimeout(tipT);
            tipT = setTimeout(() => h.classList.remove("on"), 1400);
          }
        }
      },
      { capture: true, passive: true }
    );

    canvas.addEventListener("pointerdown", (e) => this._down(e));
    canvas.addEventListener("pointermove", (e) => this._move(e));
    window.addEventListener("pointerup", () => this._up());
  }

  _ndc(e) {
    const r = this.canvas.getBoundingClientRect();
    this.pointer.x = ((e.clientX - r.left) / r.width) * 2 - 1;
    this.pointer.y = -((e.clientY - r.top) / r.height) * 2 + 1;
  }

  _hit(e) {
    this._ndc(e);
    this.ray.setFromCamera(this.pointer, this.cam);
    const objs = [];
    this.handles.forEach((h) => objs.push(h));
    this.cams.forEach((c) => objs.push(c.mesh));
    this.people.forEach((p) => p.list.forEach((m) => objs.push(m)));
    const hits = this.ray.intersectObjects(objs, false);
    return hits[0] || null;
  }

  _down(e) {
    const hit = this._hit(e);
    if (!hit) return;
    const obj = hit.object;
    if (obj.userData.handle) {
      this.drag = { kind: "handle", which: obj.userData.handle, startW: this.S.W, startL: this.S.L, sx: e.clientX, sy: e.clientY };
      this.controls.enabled = false;
      e.preventDefault();
      return;
    }
    if (this.edit && obj.userData.camIndex != null) {
      this.drag = { kind: "cam", i: obj.userData.camIndex };
      this.controls.enabled = false;
      e.preventDefault();
      return;
    }
    if (obj.userData.person != null && this.onPickPerson) {
      this.onPickPerson(obj.userData.person);
    }
  }

  _move(e) {
    if (!this.drag || !this.S) return;
    if (this.drag.kind === "handle") {
      const dx = (e.clientX - this.drag.sx) * 0.012;
      const dy = (e.clientY - this.drag.sy) * 0.012;
      let W = this.drag.startW;
      let L = this.drag.startL;
      const h = this.drag.which;
      if (h.includes("e")) W = clamp(this.drag.startW + dx, 2, 15);
      if (h.includes("w")) W = clamp(this.drag.startW - dx, 2, 15);
      if (h.includes("s")) L = clamp(this.drag.startL + dy, 2, 15);
      if (h.includes("n")) L = clamp(this.drag.startL - dy, 2, 15);
      if (this.onResizeRoom) this.onResizeRoom(W, L);
    }
    if (this.drag.kind === "cam") {
      this._ndc(e);
      this.ray.setFromCamera(this.pointer, this.cam);
      const plane = new THREE.Plane(new THREE.Vector3(0, 1, 0), 0);
      const pt = new THREE.Vector3();
      this.ray.ray.intersectPlane(plane, pt);
      if (pt && this.onMoveCam) {
        this.onMoveCam(this.drag.i, clamp(pt.x, 0.08, this.S.W - 0.08), clamp(pt.z, 0.08, this.S.L - 0.08));
      }
    }
  }

  _up() {
    this.drag = null;
    this.controls.enabled = true;
  }

  _size() {
    if (!this.ready) return;
    const w = this.host.clientWidth;
    const h = Math.round(clamp(w * 0.62, 340, window.innerHeight * 0.74));
    this.host.style.height = h + "px";
    this.renderer.setSize(w, h, false);
    this.cam.aspect = w / h;
    this.cam.updateProjectionMatrix();
  }

  fit(view) {
    if (!this.S) return;
    const W = this.S.W;
    const L = this.S.L;
    const c = new THREE.Vector3(W / 2, 0.6, L / 2);
    const size = Math.max(W, L * 0.9, 4);
    const dist = size * 2.15 + 2;
    this.controls.target.copy(c);
    if (view === "top") this.cam.position.set(W / 2, Math.max(W / this.cam.aspect, L) * 2.0 + 4, L / 2 + 0.01);
    else this.cam.position.set(c.x + dist * 0.42, dist * 0.62, c.z + dist * 0.72);
    this.cam.updateProjectionMatrix();
    this.controls.update();
  }

  setView(v) {
    this.view = v;
    this.fit(v);
  }

  rebuild(S, G, DEVS, opts = {}) {
    if (!this.ready) return;
    this.S = S;
    this.G = G;
    this.cables = !!opts.cables;
    this.edit = !!opts.edit;
    this.speaker = S.speaker || 0;
    if (this.roomGroup) {
      this.scene.remove(this.roomGroup);
      this.roomGroup.traverse((o) => {
        if (o.geometry) o.geometry.dispose();
      });
    }
    this.lights.forEach((l) => this.scene.remove(l));
    this.scene.children.filter((o) => o.isLight).forEach((o) => this.scene.remove(o));
    this.lights = addLights(this.scene, S.W, S.L);

    const grp = new THREE.Group();
    const W = G.W;
    const L = G.L;
    const tw = 0.08;
    box(W + tw * 2, 0.04, L + tw * 2, M.floor, W / 2, 0, L / 2, grp);
    box(W + 0.4, 0.08, L + 0.4, M.plinth, W / 2, -0.04, L / 2, grp);
    box(W, H, tw, M.wall, W / 2, H / 2, -tw / 2, grp);
    box(tw, H, L, M.wall, -tw / 2, H / 2, L / 2, grp);
    box(tw, H, L, M.wall, W + tw / 2, H / 2, L / 2, grp);

    const dw = G.display.w;
    const screen = box(dw, 1.05, 0.04, M.board, W / 2, 1.35, 0.04, grp);
    screen.receiveShadow = false;
    box(dw + 0.06, 1.12, 0.02, M.devGrey, W / 2, 1.35, 0.01, grp);

    G.tables.forEach((t) => {
      const top = box(t.w, 0.06, t.h, M.table, t.x + t.w / 2, 0.74, t.y + t.h / 2, grp);
      if (t.round) {
        const cyl = new THREE.Mesh(new THREE.CylinderGeometry(t.w / 2, t.w / 2, 0.06, 32), M.table);
        cyl.position.set(t.x + t.w / 2, 0.74, t.y + t.h / 2);
        grp.add(cyl);
        top.visible = false;
      }
      [
        [t.x + 0.08, t.y + 0.08],
        [t.x + t.w - 0.08, t.y + 0.08],
        [t.x + 0.08, t.y + t.h - 0.08],
        [t.x + t.w - 0.08, t.y + t.h - 0.08],
      ].forEach(([lx, lz]) => box(0.05, 0.72, 0.05, M.leg, lx, 0.36, lz, grp));
    });

    this.people = [];
    G.seats.forEach((p, i) => {
      const yaw = Math.atan2(p.f.x, p.f.y);
      const fig = person(grp, p.x, p.y, yaw);
      fig.list.forEach((m) => {
        m.userData.person = i;
      });
      const seatMat = p.type === "sofa" || p.type === "arm" ? M.sofa : M.chair;
      box(0.38, 0.08, 0.38, seatMat, p.x, 0.42, p.y, grp);
      box(0.38, 0.32, 0.06, seatMat, p.x - p.f.x * 0.16, 0.6, p.y - p.f.y * 0.16, grp);
      this.people.push(fig);
    });
    if (G.presenter) {
      const fig = person(grp, G.presenter.x, G.presenter.y, 0);
      fig.list.forEach((m) => {
        m.userData.person = -1;
      });
      this.people.push(fig);
    }

    this.cams = [];
    const cones = [];
    DEVS.filter((d) => d.kind === "cam").forEach((d, i) => {
      const y = d.mount === "ceiling" ? 2.3 : d.front ? 1.05 : 1.55;
      const mesh = box(d.front ? 0.42 : 0.14, d.front ? 0.08 : 0.1, 0.1, M.dev, d.x, y, d.y, grp);
      mesh.userData.camIndex = i;
      const cone = new THREE.Mesh(fovCone(d.fov, Math.min(4.2, Math.hypot(d.tx - d.x, d.ty - d.y) || 3)), M.cone);
      cone.position.set(d.x, y, d.y);
      cone.rotation.y = -d.a + Math.PI / 2;
      grp.add(cone);
      cones.push(cone);
      this.cams.push({ mesh, cone, d, y });
      if (this.cables) {
        const pts = [new THREE.Vector3(d.x, y, d.y), new THREE.Vector3(d.x, H - 0.08, d.y), new THREE.Vector3(W / 2, H - 0.08, 0.2), new THREE.Vector3(W / 2, 1.1, 0.12)];
        const geo = new THREE.BufferGeometry().setFromPoints(pts);
        const line = new THREE.Line(geo, d.front ? M.usb : M.poe);
        if (line.computeLineDistances) line.computeLineDistances();
        grp.add(line);
      }
    });

    DEVS.filter((d) => d.kind === "dev").forEach((d) => {
      const y = d.type === "compute" ? 0.55 : d.type === "ctrl" ? 0.82 : d.type === "canvas" ? 1.4 : 2.2;
      box(d.type === "ctrl" ? 0.22 : 0.28, d.type === "ctrl" ? 0.16 : 0.18, 0.12, M.devGrey, d.x, y, d.y, grp);
      if (d.type === "canvas" && d.board) {
        box(0.04, 1.2, d.board.len, M.board, 0.06, 1.4, d.board.y0 + d.board.len / 2, grp);
      }
      if (this.cables && d.type === "compute") {
        const pts = [new THREE.Vector3(d.x, y, d.y), new THREE.Vector3(W / 2 - G.display.w / 2 - 0.1, 1.1, 0.12)];
        grp.add(new THREE.Line(new THREE.BufferGeometry().setFromPoints(pts), M.hdmi));
      }
    });

    this.handles = [];
    const hs = [
      ["nw", 0, 0],
      ["ne", W, 0],
      ["sw", 0, L],
      ["se", W, L],
    ];
    hs.forEach(([name, x, z]) => {
      const h = box(0.12, 0.12, 0.12, M.handle, x, 0.08, z, grp);
      h.userData.handle = name;
      this.handles.push(h);
    });

    this.roomGroup = grp;
    this.scene.add(grp);
    this.applySpeaker(this.speaker);
    if (this.needFit) {
      this.fit(this.view);
      this.needFit = false;
    } else {
      this.controls.target.set(S.W / 2, 0.6, S.L / 2);
    }
  }

  applySpeaker(i) {
    this.speaker = i;
    this.people.forEach((p, idx) => {
      const sp = p.list[0].userData.person === i;
      p.list[0].material = sp ? M.figSpk : M.fig;
      p.list[1].material = sp ? M.headSpk : M.head;
    });
    const cams = this.G ? this.G._cams || [] : [];
    this.cams.forEach((c) => {
      c.cone.material = M.cone;
    });
    if (this.G && this.G.seats[i] && this.cams.length) {
      // highlight the first camera whose cone covers the speaker
      this.cams.forEach((c) => {
        const p = this.G.seats[i];
        const ang = Math.atan2(p.y - c.d.y, p.x - c.d.x);
        let diff = Math.abs(((ang - c.d.a + Math.PI * 3) % (Math.PI * 2)) - Math.PI);
        if (diff <= c.d.fov / 2) c.cone.material = M.coneOn;
      });
    }
  }

  start() {
    if (!this.ready || this.running) return;
    this.running = true;
    const tick = () => {
      if (!this.running) return;
      this.controls.update();
      this.renderer.render(this.scene, this.cam);
      requestAnimationFrame(tick);
    };
    tick();
  }

  stop() {
    this.running = false;
  }
}
