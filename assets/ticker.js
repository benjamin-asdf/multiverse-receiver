// Live ticker: replays CURBy-Q rounds from the beacon API as a 32x16 bit grid.
// Bits 0..63 (rows 0-1) = recognition-key slot, bits 64..127 (rows 2-3) = branch-label slot.
(function () {
  const API = "https://random.colorado.edu/api/curbyq/round/";
  const LAST_ROUND = 28297, COLS = 32, ROWS = 16, TICK_MS = 2200;
  const KEY = "faa1cb4e9fa24962";
  const root = document.getElementById("ticker");
  if (!root) return;
  const canvas = root.querySelector("canvas");
  const info = root.querySelector(".t-info");
  const keyInfo = root.querySelector(".t-key");
  const btn = root.querySelector("button");
  const fallback = JSON.parse(root.dataset.fallback || "[]");
  const ctx = canvas.getContext("2d");
  let round = 1 + Math.floor(Math.random() * LAST_ROUND);
  let paused = false, offline = false, timer = null, fbIdx = 0;

  function hexBits(hex) {
    hex = hex.padStart(128, "0");
    const bits = [];
    for (const ch of hex) {
      const v = parseInt(ch, 16);
      for (let i = 3; i >= 0; i--) bits.push((v >> i) & 1);
    }
    return bits;
  }
  const keyBits = hexBits(KEY.padEnd(128, "0")).slice(0, 64);

  function b64hex(b64) {
    const bin = atob(b64.replace(/-/g, "+").replace(/_/g, "/") + "===".slice((b64.length + 3) % 4));
    return Array.from(bin, c => c.charCodeAt(0).toString(16).padStart(2, "0")).join("");
  }

  async function fetchRound(n) {
    const res = await fetch(API + n, { cache: "force-cache" });
    if (!res.ok) throw new Error("HTTP " + res.status);
    const pulses = await res.json();
    const p = pulses.map(x => x.data.content.payload).find(pl => pl.stage === "randomness");
    if (!p) return null; // failed protocol run, no randomness
    return { round: n, ts: p.timestamp, hex: b64hex(p.randomness["/"].bytes) };
  }

  function size() {
    const w = canvas.clientWidth, dpr = window.devicePixelRatio || 1;
    canvas.width = w * dpr; canvas.height = (w / 2) * dpr;
    ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  }

  // The grid persists: cells start empty and each round's bits are written over the previous
  // round's, cell by cell, behind a moving write head. Nothing is cleared between rounds.
  const grid = new Array(512).fill(null);
  let head = -1, anim = null;

  function draw() {
    const w = canvas.clientWidth, cell = w / COLS, gap = Math.max(1, cell * 0.08);
    ctx.clearRect(0, 0, w, w / 2);
    for (let i = 0; i < 512; i++) {
      const r = Math.floor(i / COLS), c = i % COLS;
      ctx.fillStyle = grid[i] === null ? "#f7f6f2" : grid[i] ? "#1d1d1d" : "#ecebe6";
      ctx.fillRect(c * cell + gap / 2, r * cell + gap / 2, cell - gap, cell - gap);
    }
    if (head >= 0 && head < 512) {
      const r = Math.floor(head / COLS), c = head % COLS;
      ctx.fillStyle = "#c76b1a";
      ctx.fillRect(c * cell + gap / 2, r * cell + gap / 2, cell - gap, cell - gap);
    }
    const slot = (row, color) => {
      ctx.strokeStyle = color; ctx.lineWidth = 2;
      ctx.strokeRect(1, row * cell + 1, w - 2, 2 * cell - 2);
    };
    slot(0, "#1f4e79"); slot(2, "#c76b1a");
  }

  function show(r) {
    const bits = hexBits(r.hex);
    if (anim) cancelAnimationFrame(anim);
    let written = 0;
    const t0 = performance.now(), dur = TICK_MS * 0.8;
    const step = (now) => { // write the bits over the old ones, one cell after another
      const target = Math.min(512, Math.ceil(512 * (now - t0) / dur));
      for (; written < target; written++) grid[written] = bits[written];
      head = written < 512 ? written : -1;
      draw();
      anim = written < 512 ? requestAnimationFrame(step) : null;
    };
    anim = requestAnimationFrame(step);
    const match = keyBits.reduce((a, b, i) => a + (b === bits[i] ? 1 : 0), 0);
    info.textContent = `Round ${r.round.toLocaleString("en")} · ${r.ts.slice(0, 16).replace("T", " ")} UTC` +
      (offline ? " · offline replay (embedded sample)" : " · fetched from random.colorado.edu");
    keyInfo.innerHTML = `Key slot: <b>${match}/64</b> bits match <code>${KEY}</code> (chance level: 32; a message would be 64).`;
  }

  // A fetch error shows one embedded round for that tick only; the next tick tries the API again.
  // Failed protocol runs (rounds without randomness, up to 28 in a row) are skipped, not errors.
  let gen = 0;
  async function tick(g) {
    if (paused || g !== gen) return;
    let r = null;
    offline = false;
    try {
      for (let tries = 0; !r && tries < 40; tries++) {
        r = await fetchRound(round);
        round = round % LAST_ROUND + 1;
      }
    } catch (e) { r = null; round = round % LAST_ROUND + 1; } // don't retry the same round forever
    if (paused || g !== gen) return; // paused or restarted while the fetch was in flight
    if (!r && fallback.length) { r = fallback[fbIdx++ % fallback.length]; offline = true; }
    if (r) show(r);
    timer = setTimeout(() => tick(g), TICK_MS);
  }

  btn.addEventListener("click", () => {
    paused = !paused;
    btn.textContent = paused ? "▶ play" : "❚❚ pause";
    clearTimeout(timer);
    gen++;
    if (!paused) tick(gen);
  });
  window.addEventListener("resize", () => { size(); draw(); });
  size();
  draw();
  tick(gen);
})();
