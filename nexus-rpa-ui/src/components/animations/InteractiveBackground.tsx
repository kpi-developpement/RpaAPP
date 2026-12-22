"use client";

/**
 * NEXUS INTERACTIVE BACKGROUND — "Living Terrain"
 * ------------------------------------------------------------------
 * A field of dots seen in perspective, rolling like slow water.
 *
 *  • Cursor   raises a hill under it, with its wireframe showing
 *  • Click    sends a ripple across the terrain
 *  • Scroll   moves the camera over the terrain
 *  • Packets  of light run along the field, more and faster while a robot runs
 *
 * The canvas is transparent and NOT "desynchronized": on some Windows GPUs that
 * option paints the whole layer black while the page scrolls. The colour floor
 * is plain CSS (.nx-bg-root), so losing the canvas can only ever show light blue.
 *
 * Cost: one canvas, flat arrays, a few batched fill/stroke calls per frame. On a slow
 * PC the resolution drops first, then every other frame is skipped. Nothing runs
 * while the tab is hidden or `isPaused`; reduced motion gets one still frame.
 */

import { useEffect, useRef } from "react";

interface Props {
  isBusy?: boolean;
  isOnline?: boolean;
  /** Stop drawing, e.g. while a full-screen panel covers the background. */
  isPaused?: boolean;
}

// Depth runs from 1 (bottom edge of the screen) to Z_FAR (top edge)
const Z_FAR = 2.7;
const DZ = 0.046; // between two rows
const COL_GAP = 62; // px between two columns at depth 1
const GROUND = 900; // px one unit of depth is worth on the ground, for round hills and ripples

const HILL_R = 300;
const HILL_H = 62;
const RIPPLE_MAX = 1500;
const RIPPLE_BAND = 95;
const RIPPLE_H = 40;
const MAX_RIPPLES = 5;
const PACKETS = 14;
const TRAIL = 9;

/** From valley to crest; the last one is the accent. */
const DOT_ALPHA = [0.2, 0.34, 0.5, 0.68, 0.9];
const LEVELS = DOT_ALPHA.length;

const accentFor = (isBusy: boolean, isOnline: boolean) =>
  !isOnline ? "99, 127, 179" : isBusy ? "2, 132, 199" : "37, 99, 235";

interface Ripple { x: number; z: number; r: number }
interface Packet { alongRow: boolean; line: number; pos: number; speed: number }

export default function InteractiveBackground({ isBusy = false, isOnline = true, isPaused = false }: Props) {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const live = useRef({ isBusy, isOnline, isPaused, sync: () => {} });

  useEffect(() => {
    Object.assign(live.current, { isBusy, isOnline, isPaused });
    live.current.sync();
  }, [isBusy, isOnline, isPaused]);

  useEffect(() => {
    const canvas = canvasRef.current;
    const ctx = canvas?.getContext("2d");
    if (!canvas || !ctx) return;
    const still = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

    let width = 0;
    let height = 0;
    let cx = 0;
    let K = 0; // screen y = horizon + K / depth
    let horizon = 0;
    let cols = 0;
    let rows = 0;
    let sx = new Float32Array(0);
    let sy = new Float32Array(0);
    let level = new Int8Array(0); // -1 = off screen
    let lift = new Float32Array(0); // 0..1, share of the cursor hill

    let quality = 0; // 0 = full, 1 = lower resolution, 2 = also half the frames
    let slowTime = 0;
    let skip = false;

    let time = 0;
    let camera = 0;
    let cameraTarget = 0;
    let hill = 0; // grows when the cursor enters, shrinks when it leaves
    const mouse = { x: 0, y: 0, tx: 0, ty: 0, inside: false };
    let ripples: Ripple[] = [];

    const resize = () => {
      width = window.innerWidth;
      height = window.innerHeight;
      const dpr = quality === 0 ? Math.min(window.devicePixelRatio || 1, 1.5) : 0.75;
      canvas.width = Math.round(width * dpr);
      canvas.height = Math.round(height * dpr);
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
      cx = width / 2;
      K = (height + 110) / (1 - 1 / Z_FAR);
      horizon = height + 60 - K;
      cols = Math.ceil((width * Z_FAR) / COL_GAP / 2) * 2 + 3;
      rows = Math.ceil((Z_FAR - 1) / DZ) + 1;
      sx = new Float32Array(cols * rows);
      sy = new Float32Array(cols * rows);
      level = new Int8Array(cols * rows);
      lift = new Float32Array(cols * rows);
    };

    // ground x under a column, and the slow swell of the terrain (-1..1)
    const colX = (c: number) => (c - (cols - 1) / 2) * COL_GAP;
    const swell = (x: number, wz: number) =>
      Math.sin(x * 0.0042 + time * 0.55) * 0.42 +
      Math.sin(wz * 5.2 - time * 0.8) * 0.34 +
      Math.sin((x * 0.0026 + wz * 3.1) * 1.7 + time * 0.38) * 0.24;

    const hillAt = (x: number, z: number, mx: number, mz: number) => {
      if (hill < 0.01) return 0;
      const dx = x - mx;
      const dz = (z - mz) * GROUND;
      const q = 1 - (dx * dx + dz * dz) / (HILL_R * HILL_R);
      return q > 0 ? q * q * hill : 0;
    };

    const rippleAt = (x: number, z: number) => {
      let h = 0;
      for (const p of ripples) {
        const dz = (z - p.z) * GROUND;
        const dx = x - p.x;
        const off = Math.abs(Math.sqrt(dx * dx + dz * dz) - p.r);
        if (off < RIPPLE_BAND) h += (1 - off / RIPPLE_BAND) * (1 - p.r / RIPPLE_MAX);
      }
      return h;
    };

    const newPacket = (anywhere: boolean): Packet => {
      const alongRow = Math.random() < 0.5;
      const span = alongRow ? cols : rows;
      return {
        alongRow,
        line: Math.floor(Math.random() * (alongRow ? rows : cols)),
        pos: anywhere ? Math.random() * span : -TRAIL,
        speed: (alongRow ? 5 : 4) + Math.random() * 5,
      };
    };

    const draw = (dt: number) => {
      const { isBusy, isOnline } = live.current;
      const rgb = accentFor(isBusy, isOnline);
      const accent = `rgb(${rgb})`;
      ctx.clearRect(0, 0, width, height);

      // the ground position under the cursor
      const mz = K / Math.max(1, mouse.y - horizon);
      const mx = (mouse.x - cx) * mz;

      // rows keep their place in the world while the camera moves
      const firstRow = Math.ceil((camera + 1) / DZ);

      // ── project every dot ──
      for (let r = 0; r < rows; r++) {
        const wz = (firstRow + r) * DZ;
        const z = wz - camera;
        const groundY = horizon + K / z;
        const fade = Math.min(1, (Z_FAR - z) / 0.35); // far rows melt into the page
        for (let c = 0; c < cols; c++) {
          const i = r * cols + c;
          const gx = colX(c);
          const x = cx + gx / z;
          if (x < -20 || x > width + 20) {
            level[i] = -1;
            continue;
          }
          const s = swell(gx, wz);
          const hl = hillAt(gx, z, mx, mz);
          const rp = ripples.length > 0 ? rippleAt(gx, z) : 0;
          sx[i] = x;
          sy[i] = groundY - (s * 17 + hl * HILL_H + rp * RIPPLE_H) / z;
          lift[i] = hl;
          const glow = (0.36 + s * 0.42) * fade + hl * 0.9 + rp * 0.7;
          level[i] = Math.max(0, Math.min(LEVELS - 1, Math.floor(glow * LEVELS)));
        }
      }

      // ── wireframe of the hill ──
      ctx.strokeStyle = accent;
      ctx.lineWidth = 1;
      if (hill > 0.01) {
        for (let pass = 0; pass < 3; pass++) {
          ctx.globalAlpha = [0.1, 0.22, 0.4][pass];
          ctx.beginPath();
          for (let i = 0; i < level.length; i++) {
            const l = lift[i];
            if (level[i] < 0 || l < 0.02 || (l < 0.2 ? 0 : l < 0.5 ? 1 : 2) !== pass) continue;
            if ((i + 1) % cols !== 0 && level[i + 1] >= 0) {
              ctx.moveTo(sx[i], sy[i]);
              ctx.lineTo(sx[i + 1], sy[i + 1]);
            }
            if (i + cols < level.length && level[i + cols] >= 0) {
              ctx.moveTo(sx[i], sy[i]);
              ctx.lineTo(sx[i + cols], sy[i + cols]);
            }
          }
          ctx.stroke();
        }
      }

      // ── dots, one fill per brightness ──
      for (let l = 0; l < LEVELS; l++) {
        ctx.fillStyle = l < 2 ? "rgb(125, 156, 214)" : accent;
        ctx.globalAlpha = DOT_ALPHA[l];
        ctx.beginPath();
        for (let r = 0; r < rows; r++) {
          const size = (1.5 + l * 0.42) / ((firstRow + r) * DZ - camera) + 0.7;
          for (let i = r * cols, end = i + cols; i < end; i++) {
            if (level[i] !== l) continue;
            if (l < 3) ctx.rect(sx[i] - size / 2, sy[i] - size / 2, size, size);
            else {
              ctx.moveTo(sx[i] + size * 0.7, sy[i]);
              ctx.arc(sx[i], sy[i], size * 0.7, 0, 6.2832);
            }
          }
        }
        ctx.fill();
      }

      // ── packets of light ──
      ctx.strokeStyle = accent;
      ctx.fillStyle = accent;
      ctx.lineCap = "round";
      const count = isOnline ? (isBusy ? PACKETS : PACKETS / 2) : 0;
      for (let p = 0; p < count; p++) {
        const k = packets[p];
        k.pos += k.speed * dt * (isBusy ? 2.2 : 1);
        if (k.pos > (k.alongRow ? cols : rows) + TRAIL) packets[p] = newPacket(false);
        let px = 0;
        let py = 0;
        let has = false;
        for (let t = TRAIL; t >= 0; t--) {
          const at = Math.floor(k.pos) - t;
          const i = k.alongRow ? k.line * cols + at : (rows - 1 - at) * cols + k.line;
          if (at < 0 || at >= (k.alongRow ? cols : rows) || level[i] < 0) {
            has = false;
            continue;
          }
          // the head slides between two dots instead of jumping
          let x = sx[i];
          let y = sy[i];
          const n = k.alongRow ? i + 1 : i - cols;
          if (at + 1 < (k.alongRow ? cols : rows) && level[n] >= 0) {
            const f = k.pos - Math.floor(k.pos);
            x += (sx[n] - x) * f;
            y += (sy[n] - y) * f;
          }
          if (has) {
            ctx.globalAlpha = 0.6 * (1 - t / TRAIL);
            ctx.lineWidth = 1.8;
            ctx.beginPath();
            ctx.moveTo(px, py);
            ctx.lineTo(x, y);
            ctx.stroke();
          }
          if (t === 0) {
            ctx.globalAlpha = 0.16;
            ctx.beginPath();
            ctx.arc(x, y, 8, 0, 6.2832);
            ctx.fill();
            ctx.globalAlpha = 0.95;
            ctx.beginPath();
            ctx.arc(x, y, 2.6, 0, 6.2832);
            ctx.fill();
          }
          px = x;
          py = y;
          has = true;
        }
      }
      ctx.globalAlpha = 1;
    };

    // ── loop ──
    let raf = 0;
    let last = 0;
    const frame = (now: number) => {
      raf = requestAnimationFrame(frame);
      if (quality === 2 && (skip = !skip)) return;
      const ms = now - last;
      last = now;

      // More than 1.5s of slow frames in total: step the quality down once
      if (quality < 2 && ms < 500) {
        slowTime = ms > 24 ? slowTime + ms : Math.max(0, slowTime - ms);
        if (slowTime > 1500) {
          quality++;
          slowTime = 0;
          resize();
        }
      }

      const dt = Math.min(0.05, ms / 1000);
      const ease = (rate: number) => 1 - Math.exp(-rate * dt);
      time += dt * (live.current.isBusy ? 1.9 : 1);
      camera += (cameraTarget - camera) * ease(7);
      mouse.x += (mouse.tx - mouse.x) * ease(10);
      mouse.y += (mouse.ty - mouse.y) * ease(10);
      hill += ((mouse.inside ? 1 : 0) - hill) * ease(5);
      for (const p of ripples) p.r += 780 * dt;
      ripples = ripples.filter((p) => p.r < RIPPLE_MAX);
      draw(dt);
    };

    /** Run only when someone can see it. */
    const sync = () => {
      cancelAnimationFrame(raf);
      raf = 0;
      if (still) draw(0);
      else if (!document.hidden && !live.current.isPaused) {
        last = performance.now();
        raf = requestAnimationFrame(frame);
      }
    };

    const onMove = (e: PointerEvent) => {
      mouse.tx = e.clientX;
      mouse.ty = e.clientY;
      if (!mouse.inside) {
        mouse.inside = true;
        if (hill < 0.05) {
          mouse.x = e.clientX;
          mouse.y = e.clientY;
        }
      }
    };
    const onLeave = () => {
      mouse.inside = false;
    };
    const onDown = (e: PointerEvent) => {
      const z = K / Math.max(1, e.clientY - horizon);
      ripples = [...ripples, { x: (e.clientX - cx) * z, z, r: 0 }].slice(-MAX_RIPPLES);
    };

    // The page scrolls inside a container, so listen on the way down
    let scroller: EventTarget | null = null;
    let scrollTop = 0;
    const onScroll = (e: Event) => {
      const el = e.target;
      if (!(el instanceof HTMLElement) || el.clientHeight < height * 0.8) return; // small lists don't move the world
      if (el === scroller) cameraTarget -= ((el.scrollTop - scrollTop) * 0.3) / K;
      scroller = el;
      scrollTop = el.scrollTop;
    };
    const onResize = () => {
      resize();
      if (still) draw(0);
    };

    resize();
    const packets = Array.from({ length: PACKETS }, () => newPacket(true));
    live.current.sync = sync;
    sync();

    window.addEventListener("resize", onResize);
    document.addEventListener("visibilitychange", sync);
    if (!still) {
      window.addEventListener("pointermove", onMove, { passive: true });
      window.addEventListener("pointerdown", onDown, { passive: true });
      document.documentElement.addEventListener("pointerleave", onLeave);
      document.addEventListener("scroll", onScroll, { passive: true, capture: true });
    }
    const liveNow = live.current;
    return () => {
      cancelAnimationFrame(raf);
      liveNow.sync = () => {};
      window.removeEventListener("resize", onResize);
      document.removeEventListener("visibilitychange", sync);
      window.removeEventListener("pointermove", onMove);
      window.removeEventListener("pointerdown", onDown);
      document.documentElement.removeEventListener("pointerleave", onLeave);
      document.removeEventListener("scroll", onScroll, { capture: true });
    };
  }, []);

  return (
    <div className="nx-bg-root" aria-hidden="true">
      <canvas ref={canvasRef} className="nx-bg-canvas" />
    </div>
  );
}
