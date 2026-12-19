package com.goosedoodle;

/** Client-side game script. */
final class ClientScripts {
    private static final String[] PARTS = {
        """
const Sound = (() => {
  let ctx = null;
  let muted = false;
  try {
    muted = localStorage.getItem('gd-muted') === '1';
  } catch {}

  function ensure() {
    if (!ctx) {
      const AC = window.AudioContext || window.webkitAudioContext;
      if (!AC) return null;
      try {
        ctx = new AC();
      } catch {
        return null;
      }
    }
    if (ctx.state === 'suspended') ctx.resume().catch(() => {});
    return ctx;
  }

  function unlock() {
    ensure();
  }

  function tone(freq, when, dur, opts = {}) {
    if (!ctx || muted) return;
    const { type = 'sine', gain = 0.06, slideTo = null } = opts;
    try {
      const t0 = ctx.currentTime + when;
      const osc = ctx.createOscillator();
      const g = ctx.createGain();
      osc.type = type;
      osc.frequency.setValueAtTime(freq, t0);
      if (slideTo) osc.frequency.exponentialRampToValueAtTime(slideTo, t0 + dur);
      g.gain.setValueAtTime(0.0001, t0);
      g.gain.exponentialRampToValueAtTime(gain, t0 + 0.015);
      g.gain.exponentialRampToValueAtTime(0.0001, t0 + dur);
      osc.connect(g).connect(ctx.destination);
      osc.start(t0);
      osc.stop(t0 + dur + 0.03);
    } catch {}
  }

  const effects = {
    pop() {
      tone(520, 0, 0.09, { type: 'triangle', gain: 0.05, slideTo: 760 });
    },
    turn() {
      tone(392, 0, 0.14, { type: 'triangle', gain: 0.07 });
      tone(523, 0.11, 0.18, { type: 'triangle', gain: 0.07 });
      tone(659, 0.23, 0.22, { type: 'sine', gain: 0.05 });
    },
    correct() {
      tone(660, 0, 0.1, { type: 'triangle', gain: 0.07 });
      tone(880, 0.09, 0.16, { type: 'triangle', gain: 0.07 });
    },
    tick() {
      tone(700, 0, 0.05, { type: 'square', gain: 0.025 });
    },
    end() {
      [523, 659, 784, 1047].forEach((f, i) => {
        tone(f, i * 0.13, 0.3, { type: 'triangle', gain: 0.07 });
      });
    }
  };

  function play(name) {
    if (muted) return;
    if (!ensure()) return;
    const fn = effects[name];
    if (fn) fn();
  }

  function toggle() {
    muted = !muted;
    try {
      localStorage.setItem('gd-muted', muted ? '1' : '0');
    } catch {}
    return muted;
  }

  return { play, toggle, unlock, isMuted: () => muted };
})();

class CanvasBoard {
  constructor(canvas) {
    this.canvas = canvas;
    this.ctx = canvas.getContext('2d');
    this.W = canvas.width;
    this.H = canvas.height;
    this.color = '#1f2937';
    this.size = 10;
    this.erasing = false;
    this.enabled = false;
    this.segs = [];
    this.sidCounter = 0;
    this.currentSid = null;
    this.drawing = false;
    this.activePointer = null;
    this.last = null;
    this.startPoint = null;
    this.strokeEmitted = false;
    this.onSeg = null;
    this.onUndo = null;
    this.onClear = null;
    this._bind();
    this.paintBg();
  }

  _bind() {
    const c = this.canvas;
    c.addEventListener('pointerdown', (e) => this._down(e));
    c.addEventListener('pointermove', (e) => this._move(e));
    c.addEventListener('pointerup', (e) => this._up(e));
    c.addEventListener('pointercancel', (e) => this._up(e));
    c.addEventListener('contextmenu', (e) => e.preventDefault());
  }

  setEnabled(on) {
    this.enabled = !!on;
    this.canvas.classList.toggle('is-disabled', !on);
    if (!this.enabled && this.drawing) this._finishStroke();
  }

  setColor(color) {
    this.color = color;
    this.erasing = false;
  }

  setEraser(on) {
    this.erasing = !!on;
  }

  setSize(n) {
    this.size = n;
  }

  _pt(e) {
    const rect = this.canvas.getBoundingClientRect();
    if (!rect.width || !rect.height) return { x: 0, y: 0 };
    const x = ((e.clientX - rect.left) / rect.width) * this.W;
    const y = ((e.clientY - rect.top) / rect.height) * this.H;
    return {
      x: Math.max(0, Math.min(this.W, Math.round(x * 10) / 10)),
      y: Math.max(0, Math.min(this.H, Math.round(y * 10) / 10))
    };
  }

  _down(e) {
    if (!this.enabled) return;
    if (e.pointerType === 'mouse' && e.button !== 0) return;
    e.preventDefault();
    this.drawing = true;
    this.activePointer = e.pointerId;
    try {
      this.canvas.setPointerCapture(e.pointerId);
    } catch {}
    this.currentSid = 's' + Date.now().toString(36) + '-' + (this.sidCounter++).toString(36);
    this.strokeEmitted = false;
    const p = this._pt(e);
    this.last = p;
    this.startPoint = p;
  }

  _move(e) {
    if (!this.drawing || !this.enabled || e.pointerId !== this.activePointer) return;
    e.preventDefault();
    let events = [e];
    if (typeof e.getCoalescedEvents === 'function') {
      try {
        const coalesced = e.getCoalescedEvents();
        if (coalesced && coalesced.length) events = coalesced;
      } catch {}
    }
    for (const ev of events) {
      const p = this._pt(ev);
      if (!this.last) {
        this.last = p;
        continue;
      }
      const dx = p.x - this.last.x;
      const dy = p.y - this.last.y;
      if (dx * dx + dy * dy < 0.4) continue;
      const seg = {
        sid: this.currentSid,
        x1: this.last.x,
        y1: this.last.y,
        x2: p.x,
        y2: p.y,
        color: this.erasing ? 'erase' : this.color,
        size: this.size
      };
      this.segs.push(seg);
      this._drawSeg(seg);
      this.strokeEmitted = true;
      this.last = p;
      if (this.onSeg) this.onSeg(seg);
    }
  }

  _up(e) {
    if (!this.drawing) return;
    if (e && e.pointerId !== undefined && e.pointerId !== this.activePointer) return;
    if (e && e.preventDefault) e.preventDefault();
    this._finishStroke();
  }

  _finishStroke() {
    if (!this.drawing) return;
    if (!this.strokeEmitted && this.startPoint) {
      const p = this.startPoint;
      const seg = {
        sid: this.currentSid,
        x1: p.x,
        y1: p.y,
        x2: p.x,
        y2: p.y,
        color: this.erasing ? 'erase' : this.color,
        size: this.size
      };
      this.segs.push(seg);
      this._drawSeg(seg);
      if (this.onSeg) this.onSeg(seg);
    }
    try {
      if (this.activePointer !== null) this.canvas.releasePointerCapture(this.activePointer);
    } catch {}
    this.drawing = false;
    this.activePointer = null;
    this.currentSid = null;
    this.last = null;
    this.startPoint = null;
    this.strokeEmitted = false;
  }

  paintBg() {
    const ctx = this.ctx;
    ctx.save();
    ctx.fillStyle = '#ffffff';
    ctx.fillRect(0, 0, this.W, this.H);
    ctx.restore();
  }

  redraw() {
    this.paintBg();
    for (const seg of this.segs) this._drawSeg(seg);
  }

  _drawSeg(seg) {
    const ctx = this.ctx;
    const color = seg.color === 'erase' ? '#ffffff' : seg.color;
    ctx.save();
    ctx.lineCap = 'round';
    ctx.lineJoin = 'round';
    ctx.lineWidth = seg.size;
    ctx.strokeStyle = color;
    ctx.fillStyle = color;
    if (seg.x1 === seg.x2 && seg.y1 === seg.y2) {
      ctx.beginPath();
      ctx.arc(seg.x1, seg.y1, seg.size / 2, 0, Math.PI * 2);
      ctx.fill();
    } else {
      ctx.beginPath();
      ctx.moveTo(seg.x1, seg.y1);
      ctx.lineTo(seg.x2, seg.y2);
      ctx.stroke();
    }
    ctx.restore();
  }

  applyRemoteSeg(seg) {
    this.segs.push(seg);
    this._drawSeg(seg);
  }

  applyRemoteUndo(sid) {
    this.segs = this.segs.filter((s) => s.sid !== sid);
    this.redraw();
  }

  applyRemoteClear() {
    this.clearLocal();
  }

  clearLocal() {
    this.segs = [];
    this.paintBg();
  }

  undo() {
    if (!this.enabled) return;
    let sid = null;
    for (let i = this.segs.length - 1; i >= 0; i--) {
      if (this.segs[i].sid !== this.currentSid) {
        sid = this.segs[i].sid;
        break;
      }
    }
    if (!sid) return;
    this.segs = this.segs.filter((s) => s.sid !== sid);
    this.redraw();
    if (this.onUndo) this.onUndo(sid);
  }

  clearAll() {
    if (!this.enabled) return;
    this.clearLocal();
    if (this.onClear) this.onClear();
  }
}

(() => {
  const STYLE_CSS = `
:root {
  --bg: #fff9df;
  --surface: #fffef6;
  --surface-2: #fff6d4;
  --ink: #4d341b;
  --muted: #806747;
  --faint: #b8a074;
  --line: #f0e0ac;
  --line-soft: #faf2cf;
  --line-strong: #e7d17f;
  --accent: #f5c026;
  --accent-strong: #c88a08;
  --accent-soft: #fff6c7;
  --pink: #f8cf42;
  --pink-deep: #d69f16;
  --lavender: #f0d060;
  --lavender-soft: #fff8cf;
  --mint: #ead04f;
  --mint-soft: #fffad4;
  --sky: #f7cd62;
  --sky-soft: #fff6d4;
  --butter: #ffe066;
  --butter-soft: #fffbdc;
  --green: #a37a12;
  --green-soft: #fff6c4;
  --green-line: #eed583;
  --blue: #c98a12;
  --blue-soft: #fff6d1;
  --red: #d85035;
  --font-ui: "Nunito", "Trebuchet MS", "Segoe UI", system-ui, -apple-system, BlinkMacSystemFont, sans-serif;
  --font-display: "Fredoka", "Nunito", "Trebuchet MS", "Segoe UI", system-ui, sans-serif;
  --font-mono: "Cascadia Mono", Consolas, "SFMono-Regular", Menlo, monospace;
}
* { box-sizing: border-box; }
html, body { min-height: 100%; }
html { -webkit-text-size-adjust: 100%; }
body {
  margin: 0;
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  overflow-x: hidden;
  font-family: var(--font-ui);
  font-size: 14px;
  line-height: 1.45;
  color: var(--ink);
  background: var(--bg);
  -webkit-font-smoothing: antialiased;
}
h1, h2, h3, p { margin: 0; }
button { font-family: inherit; color: inherit; cursor: pointer; }
button, input { font-size: inherit; }
input { color: inherit; }
button:disabled { cursor: not-allowed; }
code {
  font-family: var(--font-mono);
  font-size: .9em;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 5px;
  padding: 1px 5px;
}
.hidden { display: none !important; }
.muted { font-size: 12px; color: var(--muted); line-height: 1.5; }
.paper-grain { display: none; }
#app { position: relative; z-index: 1; flex: 1; display: flex; flex-direction: column; min-height: 0; }
.screen { position: relative; flex: 1; width: 100%; }
#screen-home, #screen-lobby, #screen-game { display: flex; flex-direction: column; }
#screen-lobby { align-items: center; }
.topbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  border-bottom: 1px solid var(--line);
}
.home-topbar, .lobby-top { padding: 0 0 16px; }
.brand { display: flex; align-items: center; gap: 12px; min-width: 0; }
.brand-goose {
  width: 42px;
  height: 42px;
  padding: 6px;
  background: #fff3df;
  border: 1px solid #e6d2b4;
  border-radius: 12px;
  transform: none;
  box-shadow: none;
  flex: none;
}
.brand-text { min-width: 0; }
.brand-text h1 {
  font-size: 22px;
  line-height: 1.1;
  font-weight: 700;
  letter-spacing: -.02em;
  text-shadow: none;
  color: var(--ink);
}
.brand-dot { color: var(--accent); }
.brand-text p { font-size: 12px; color: var(--muted); margin-top: 2px; letter-spacing: 0; }
.dot { color: var(--faint); font-weight: 400; }
.topbar-actions { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.topbar-note {
  font-size: 12px;
  color: var(--muted);
  background: transparent;
  border: none;
  border-radius: 0;
  padding: 0;
  transform: none;
  white-space: nowrap;
}
.btn {
  cursor: pointer;
  font-family: var(--font-ui);
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  padding: 9px 14px;
  box-shadow: none;
  transition: background-color .15s ease, border-color .15s ease, color .15s ease, transform .05s ease;
  line-height: 1.2;
  white-space: nowrap;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
}
.btn:hover { background: #f5f1e8; border-color: #a9a08e; transform: none; box-shadow: none; filter: none; }
.btn:active { transform: translateY(1px); box-shadow: none; }
.btn:disabled { opacity: .55; cursor: not-allowed; transform: none; box-shadow: none; filter: none; }
.btn-primary { background: var(--accent); border-color: var(--accent-strong); color: #1c211b; font-weight: 700; }
.btn-primary:hover { background: #dc7810; border-color: #a45508; }
.btn-secondary { background: #f4f1e8; border-color: var(--line-strong); color: var(--ink); }
.btn-light { background: var(--surface); }
.btn-ghost { background: transparent; border-color: var(--line-strong); box-shadow: none; color: var(--muted); }
.btn-ghost:hover { background: #f5f1e8; color: var(--ink); }
.sticker-goose { background: #fbf3e5; border-color: #e0c79d; }
.sticker-pond { background: #edf4f0; border-color: #c5d9ce; }
.sticker-sky { background: #f2f5f6; border-color: var(--line-strong); }
.sticker-berry { background: var(--red); border-color: #9f3e2d; color: #fff; }
.btn.mini { font-size: 12px; padding: 6px 10px; border-width: 1px; border-radius: 8px; box-shadow: none; }
.btn.mini:active { box-shadow: none; }
.btn-sm { padding: 7px 12px; font-size: 12.5px; }
.btn-lg { padding: 10px 18px; font-size: 13.5px; }
.btn-xl { width: 100%; padding: 12px 16px; font-size: 14px; border-radius: 10px; }
.card {
  position: relative;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
  box-shadow: 0 1px 2px rgba(30, 36, 30, .04), 0 10px 28px -24px rgba(30, 36, 30, .35);
  padding: 22px;
}
.tilt-a, .tilt-b { transform: none; }
.card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 10px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}
.card-title { font-size: 17px; font-weight: 700; letter-spacing: -.01em; color: var(--ink); text-shadow: none; }
.card-sub { font-size: 12.5px; color: var(--muted); line-height: 1.5; margin-bottom: 12px; }
.goose-note { display: none; }
.field-label {
  display: block;
  font-size: 10.5px;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: .07em;
  color: var(--muted);
  margin: 14px 0 6px;
}
.home-card .card-head + .field-label { margin-top: 0; }
.text-input {
  display: block;
  width: 100%;
  height: 42px;
  font-family: var(--font-ui);
  font-size: 14px;
  font-weight: 500;
  color: var(--ink);
  background: #fffefb;
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  padding: 8px 12px;
  box-shadow: none;
  outline: none;
  transition: border-color .15s ease, box-shadow .15s ease, background-color .15s ease;
}
.text-input::placeholder { color: #9b9587; font-weight: 400; }
.text-input:focus { background: #fff; border-color: var(--accent); box-shadow: 0 0 0 3px rgba(234, 131, 24, .16); transform: none; }
.field-hint { font-size: 12px; color: var(--muted); line-height: 1.5; margin: 8px 0 12px; font-style: normal; }
.field-hint.center { text-align: center; margin: 0; }
.home-inner {
  width: min(1080px, 100%);
  margin: 0 auto;
  padding: 24px 24px 18px;
  display: flex;
  flex-direction: column;
  gap: 22px;
  flex: 1;
}
.home-grid { display: grid; grid-template-columns: 1.03fr .97fr; gap: 20px; align-items: start; }
.home-foot { margin-top: auto; }
.avatar-grid { display: grid; grid-template-columns: repeat(9, minmax(0, 1fr)); gap: 6px; }
.avatar-option {
  width: auto;
  height: auto;
  aspect-ratio: 1;
  padding: 3px;
  display: grid;
  place-items: center;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 9px;
  overflow: hidden;
  cursor: pointer;
  transition: background-color .12s ease, border-color .12s ease, box-shadow .12s ease;
}
.avatar-option .avatar-img { width: 100%; height: 100%; object-fit: cover; object-position: center; display: block; border-radius: 6px; pointer-events: none; }
.avatar-option:hover { background: #f2ede2; border-color: var(--line-strong); transform: none; }
.avatar-option.selected { background: #fff7ea; border-color: var(--accent); box-shadow: 0 0 0 2px rgba(234, 131, 24, .18); transform: none; }
.privacy-row { display: grid; grid-template-columns: 1fr 1fr; gap: 8px; }
.privacy-btn {
  display: flex;
  align-items: center;
  gap: 8px;
  text-align: left;
  padding: 10px 11px;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 10px;
  cursor: pointer;
  box-shadow: none;
  color: var(--ink);
  transition: background-color .12s ease, border-color .12s ease;
}
.privacy-btn:hover { background: #f5f1e8; border-color: var(--line-strong); }
.privacy-btn:active { transform: none; box-shadow: none; }
.privacy-btn .privacy-icon { display: none; }
.privacy-text { display: flex; flex-direction: column; gap: 2px; line-height: 1.2; min-width: 0; }
.privacy-text b { font-size: 13px; font-weight: 600; }
.privacy-text small { font-size: 11px; color: var(--muted); }
.privacy-btn::after {
  content: "";
  width: 8px;
  height: 8px;
  border-radius: 50%;
  border: 1px solid var(--line-strong);
  margin-left: auto;
  flex: none;
  background: transparent;
}
.privacy-btn.active { background: var(--accent-soft); border-color: #e0ac70; transform: none; }
.privacy-btn.active .privacy-text small { color: #7c5525; }
.privacy-btn.active::after { background: var(--accent); border-color: var(--accent-strong); box-shadow: 0 0 0 2px rgba(234, 131, 24, .18); }
#privacy-public.active { background: var(--blue-soft); border-color: #9ebfd0; transform: none; }
#privacy-public.active .privacy-text small { color: #3d6378; }
#privacy-public.active::after { background: var(--blue); border-color: var(--blue); box-shadow: 0 0 0 2px rgba(46, 99, 127, .15); }
.privacy-btn:disabled { opacity: .55; cursor: not-allowed; }
.join-row { display: flex; gap: 8px; align-items: stretch; }
.code-input {
  flex: 1;
  min-width: 0;
  text-transform: uppercase;
  font-family: var(--font-mono);
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 6px;
  text-align: center;
  padding: 8px 8px 8px 14px;
  height: 42px;
}
.join-row .btn { flex: none; min-width: 88px; }
.or-row { display: flex; align-items: center; gap: 10px; margin: 14px 0; color: var(--muted); font-size: 11.5px; font-style: normal; }
.or-row::before, .or-row::after { content: ""; flex: 1; border-top: 1px solid var(--line-soft); }
#btn-join-public { width: 100%; font-weight: 600; background: #f2f6f7; border-color: #bdced6; color: var(--ink); }
#btn-join-public:hover { background: #e7f0f3; border-color: #a4bec9; }
.steps {
  margin-top: 16px;
  padding-top: 14px;
  border-top: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.step { display: flex; align-items: flex-start; gap: 10px; font-size: 12.5px; }
.step-num {
  flex: none;
  width: 22px;
  height: 22px;
  margin-top: 1px;
  display: grid;
  place-items: center;
  font-family: var(--font-ui);
  font-size: 11px;
  font-weight: 700;
  background: #f3efe5;
  border: 1px solid var(--line);
  border-radius: 50%;
  box-shadow: none;
  transform: none;
  color: var(--muted);
}
.step:nth-child(2) .step-num, .step:nth-child(3) .step-num { background: #f3efe5; transform: none; }
.step > div { flex: 1; min-width: 0; }
.step b { display: block; font-size: 12.5px; font-weight: 600; margin-bottom: 1px; color: var(--ink); }
.step div span { display: block; color: var(--muted); font-size: 12px; line-height: 1.4; }
.footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
  padding: 14px 0 0;
  font-size: 11.5px;
  color: var(--muted);
  border-top: 1px solid var(--line);
}
.footer-links { display: flex; align-items: center; gap: 8px; }
.footer b { font-family: var(--font-ui); color: var(--muted); font-weight: 500; }
.mascot, .mascot-bubble { display: none !important; }
.avatar {
  display: inline-grid;
  place-items: center;
  flex: none;
  position: relative;
  line-height: 1;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 50%;
  box-shadow: none;
  overflow: hidden;
}
.avatar-img {
  width: 100%;
  height: 100%;
  display: block;
  object-fit: cover;
  object-position: center;
  border-radius: 50%;
  pointer-events: none;
}
.avatar-sm { width: 28px; height: 28px; }
.avatar-md { width: 34px; height: 34px; }
.avatar-lg { width: 60px; height: 60px; border-width: 1px; box-shadow: none; }
.you-tag {
  font-style: normal;
  font-family: var(--font-ui);
  font-size: 9px;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: .05em;
  background: #eae5d9;
  color: var(--muted);
  border: 1px solid var(--line);
  border-radius: 4px;
  padding: 1px 4px;
  vertical-align: middle;
}
.lobby-inner {
  width: min(1000px, 100%);
  margin: 0 auto;
  padding: 24px 24px 40px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.brand-small .brand-goose { width: 38px; height: 38px; padding: 5px; }
.brand-small .brand-text h1 { font-size: 20px; }
.privacy-pill {
  display: inline-flex;
  align-items: center;
  gap: 7px;
  font-size: 10.5px;
  font-weight: 700;
  letter-spacing: .08em;
  text-transform: uppercase;
  padding: 6px 10px;
  border: 1px solid var(--line);
  border-radius: 999px;
  box-shadow: none;
  background: var(--accent-soft);
  color: #7c5525;
  transform: none;
  white-space: nowrap;
}
.privacy-pill::before { content: ""; width: 7px; height: 7px; border-radius: 50%; background: var(--accent); }
.privacy-pill.is-public { background: var(--green-soft); border-color: var(--green-line); color: #1c5a43; transform: none; }
.privacy-pill.is-public::before { background: var(--green); }
.privacy-pill.is-private { transform: none; }
.room-pill {
  align-self: center;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  flex-wrap: wrap;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(30, 36, 30, .04), 0 10px 24px -22px rgba(30, 36, 30, .28);
  padding: 11px 16px;
  transform: none;
  margin-top: 4px;
}
.room-label { font-size: 10px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; color: var(--muted); }
.room-code {
  font-family: var(--font-mono);
  font-size: 28px;
  font-weight: 700;
  letter-spacing: 6px;
  color: var(--ink);
  text-shadow: none;
  line-height: 1;
}
.lobby-grid { display: grid; grid-template-columns: 1.02fr .98fr; gap: 18px; align-items: start; margin-top: 2px; }
.count-pill {
  font-family: var(--font-mono);
  font-size: 11px;
  font-weight: 600;
  background: #f3efe5;
  border: 1px solid var(--line);
  border-radius: 999px;
  padding: 2px 8px;
  color: var(--muted);
  box-shadow: none;
  transform: none;
}
.lobby-players { display: flex; flex-direction: column; gap: 6px; min-height: 160px; }
.lobby-player {
  display: flex;
  align-items: center;
  gap: 10px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  border-radius: 10px;
  padding: 7px 10px;
  font-size: 13.5px;
  font-weight: 600;
  color: var(--ink);
}
.lobby-player.is-host { border-color: #e2cda9; background: #fbf5ea; box-shadow: none; transform: none; }
.lobby-empty { text-align: center; font-size: 12px; color: var(--muted); font-style: normal; padding: 12px 0 2px; }
.lp-name { flex: 1; min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; font-weight: 600; }
.host-badge {
  font-size: 9.5px;
  font-weight: 700;
  text-transform: uppercase;
  letter-spacing: .06em;
  background: transparent;
  border: 1px solid #d6bd94;
  color: #7c5a27;
  border-radius: 5px;
  padding: 2px 6px;
  white-space: nowrap;
}
.setting-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 0;
  border-bottom: 1px solid var(--line-soft);
}
.setting-row:last-of-type { border-bottom: none; }
.setting-name { font-size: 13.5px; font-weight: 600; }
.setting-desc { font-size: 11.5px; color: var(--muted); margin-top: 2px; }
.stepper { display: flex; align-items: center; gap: 6px; }
.stepper-btn {
  width: 30px;
  height: 30px;
  display: grid;
  place-items: center;
  padding: 0;
  font-family: var(--font-ui);
  font-size: 16px;
  font-weight: 500;
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  box-shadow: none;
  cursor: pointer;
  line-height: 1;
  color: var(--ink);
}
.stepper-btn:hover:not(:disabled) { background: #f5f1e8; border-color: #a9a08e; transform: none; }
.stepper-btn:active:not(:disabled) { transform: translateY(1px); box-shadow: none; }
.stepper-btn:disabled { opacity: .4; cursor: not-allowed; box-shadow: none; }
.stepper-val {
  min-width: 52px;
  text-align: center;
  font-family: var(--font-ui);
  font-size: 13px;
  font-weight: 600;
  background: var(--surface-2);
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 6px 8px;
  color: var(--ink);
}
.lobby-cta {
  margin-top: 14px;
  padding-top: 14px;
  border-top: 1px solid var(--line-soft);
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.lobby-cta .muted { text-align: center; font-style: normal; }
.game-top {
  position: relative;
  z-index: 2;
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 12px 20px;
  border-bottom: 1px solid var(--line);
  background: var(--surface);
}
.brand-mini .brand-goose { width: 34px; height: 34px; padding: 4px; border-radius: 10px; box-shadow: none; }
.round-pill {
  font-size: 12px;
  font-weight: 600;
  background: #f4f1e8;
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 6px 10px;
  box-shadow: none;
  transform: none;
  color: var(--muted);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.round-pill b { font-family: var(--font-ui); font-weight: 700; color: var(--ink); }
.word-bar {
  flex: 1;
  min-width: 180px;
  text-align: center;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
}
.word-display {
  font-family: var(--font-ui);
  font-size: clamp(22px, 2.5vw, 30px);
  font-weight: 700;
  letter-spacing: .08em;
  line-height: 1.15;
  color: var(--ink);
  text-shadow: none;
  overflow-wrap: anywhere;
}
.word-display.is-mask { color: var(--ink); }
.word-display.is-drawer { color: var(--accent-strong); text-shadow: none; }
.word-sub { font-size: 11.5px; color: var(--muted); font-style: normal; }
.game-actions { display: flex; align-items: center; gap: 8px; margin-left: auto; }
.timer-ring { position: relative; width: 44px; height: 44px; flex: none; display: grid; place-items: center; }
.timer-ring svg { position: absolute; inset: 0; width: 100%; height: 100%; transform: rotate(-90deg); }
.ring-bg { fill: transparent; stroke: #e9e3d7; stroke-width: 5; }
.ring-fg { fill: none; stroke: var(--accent); stroke-width: 5; stroke-linecap: round; transition: stroke-dashoffset .3s linear, stroke .2s; }
.timer-ring.low .ring-fg { stroke: var(--red); }
.timer-ring.idle .ring-fg { stroke: #c6bfb1; }
.timer-text { position: relative; font-family: var(--font-ui); font-size: 13px; font-weight: 700; color: var(--ink); font-variant-numeric: tabular-nums; }
.timer-ring.low .timer-text { color: var(--red); }
.icon-btn {
  width: 38px;
  height: 38px;
  padding: 0;
  display: grid;
  place-items: center;
  font-size: 16px;
  line-height: 1;
  color: var(--ink);
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 9px;
  box-shadow: none;
  cursor: pointer;
  transition: background-color .15s ease, border-color .15s ease;
  flex: none;
}
.icon-btn:hover { background: #f5f1e8; border-color: #a9a08e; transform: none; box-shadow: none; }
.icon-btn:active { transform: translateY(1px); }
.icon-btn svg { width: 18px; height: 18px; display: block; }
.icon-btn.muted { background: #f1ede3; color: var(--muted); opacity: 1; }
.game-layout {
  display: grid;
  grid-template-columns: 218px minmax(0, 1fr) 286px;
  gap: 16px;
  padding: 16px 20px 24px;
  align-items: stretch;
  width: 100%;
  max-width: 1440px;
  margin: 0 auto;
  flex: 1;
}
.players-panel, .chat-panel { padding: 14px; min-width: 0; }
.players-panel .card-head, .chat-panel .card-head { margin-bottom: 10px; align-items: center; }
.players-panel .card-title, .chat-panel .card-title { font-size: 11px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; color: var(--muted); }
.game-players { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
.gp {
  display: flex;
  align-items: center;
  gap: 7px;
  padding: 6px 7px;
  border: 1px solid transparent;
  border-radius: 9px;
  background: transparent;
  font-size: 12.5px;
  transition: background-color .15s, border-color .15s;
  min-width: 0;
}
.gp.is-you { border-color: var(--line); background: var(--surface-2); }
.gp.is-drawer { background: var(--accent-soft); border-color: #edd0a7; box-shadow: none; transform: none; }
.gp.is-guessed { background: var(--green-soft); border-color: var(--green-line); }
.gp-rank { font-family: var(--font-ui); font-size: 11px; color: var(--faint); width: 12px; text-align: center; flex: none; font-variant-numeric: tabular-nums; }
.gp-name { flex: 1; min-width: 0; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.gp-icons { display: flex; align-items: center; gap: 4px; font-size: 11px; flex: none; }
.gp-draw { width: 7px; height: 7px; border-radius: 50%; background: var(--accent-strong); display: inline-block; }
.gp-ok { color: var(--green); font-weight: 700; }
.gp-score { font-family: var(--font-ui); font-size: 12px; font-weight: 700; min-width: 26px; text-align: right; flex: none; font-variant-numeric: tabular-nums; }
.board-col { min-width: 0; display: flex; flex-direction: column; gap: 10px; }
.canvas-wrap {
  position: relative;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 14px;
  box-shadow: 0 1px 2px rgba(30, 36, 30, .04), 0 12px 30px -24px rgba(30, 36, 30, .3);
  padding: 10px;
}
.canvas-wrap::before, .canvas-wrap::after { display: none !important; content: none; }
#draw-canvas {
  display: block;
  width: 100%;
  height: auto;
  aspect-ratio: 3 / 2;
  background: #fffefb;
  border: 1px solid #ded7c9;
  border-radius: 8px;
  touch-action: none;
  cursor: crosshair;
}
#draw-canvas.is-disabled { cursor: default; }
.turn-banner {
  position: absolute;
  inset: 10px;
  display: grid;
  place-items: center;
  background: rgba(255, 253, 248, .82);
  border-radius: 8px;
  z-index: 4;
  pointer-events: none;
}
.turn-banner-card {
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 12px;
  box-shadow: 0 12px 30px -16px rgba(20, 25, 20, .35);
  padding: 16px 22px;
  text-align: center;
  transform: none;
  max-width: 90%;
  animation: none;
}
#turn-banner-text { font-size: 19px; font-weight: 700; color: var(--ink); text-shadow: none; line-height: 1.3; }
#turn-banner-text b { letter-spacing: .04em; color: var(--accent-strong); }
.turn-banner-sub { font-size: 12px; color: var(--muted); margin-top: 4px; font-style: normal; }
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 16px;
  padding: 10px 12px;
  transform: none;
  border-radius: 12px;
  box-shadow: 0 1px 2px rgba(30, 36, 30, .04);
}
.tool-group { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tool-label { font-size: 9.5px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; color: var(--muted); }
.palette { display: flex; flex-wrap: wrap; gap: 5px; }
.swatch {
  width: 20px;
  height: 20px;
  border: 1px solid rgba(20, 25, 20, .18);
  border-radius: 50%;
  cursor: pointer;
  padding: 0;
  box-shadow: none;
  transition: transform .1s ease;
}
.swatch:hover { transform: scale(1.15); }
.swatch.selected { outline: 2px solid var(--ink); outline-offset: 2px; transform: scale(1.06); }
.sizes { display: flex; align-items: center; gap: 4px; }
.size-btn {
  width: 32px;
  height: 32px;
  padding: 0;
  display: grid;
  place-items: center;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 8px;
  cursor: pointer;
  box-shadow: none;
  transition: background-color .1s, border-color .1s;
}
.size-btn:hover { background: #f5f1e8; border-color: var(--line-strong); transform: none; }
.size-btn.selected { background: var(--accent-soft); border-color: #dda968; box-shadow: none; transform: none; }
.size-dot { background: var(--ink); border-radius: 50%; display: block; }
.tool-actions { display: flex; gap: 6px; flex-wrap: wrap; margin-left: auto; }
.tool-btn {
  font-family: var(--font-ui);
  font-size: 12px;
  font-weight: 600;
  padding: 7px 10px;
  color: var(--ink);
  background: var(--surface);
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  box-shadow: none;
  cursor: pointer;
  transition: background-color .12s, border-color .12s, color .12s;
  line-height: 1.1;
}
.tool-btn:hover { background: #f5f1e8; border-color: #a9a08e; transform: none; box-shadow: none; }
.tool-btn:active { transform: translateY(1px); box-shadow: none; }
.tool-btn.active { background: var(--ink); border-color: var(--ink); color: #fffdf8; box-shadow: none; transform: none; }
.chat-panel { display: flex; flex-direction: column; gap: 8px; min-height: 0; }
.chat-log {
  flex: 1 1 auto;
  min-height: 260px;
  display: flex;
  flex-direction: column;
  gap: 5px;
  overflow-y: auto;
  padding: 8px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  border-radius: 9px;
}
.chat-entry { font-size: 12.5px; line-height: 1.4; word-break: break-word; }
.chat-sys { text-align: center; font-style: normal; color: var(--muted); font-size: 11px; padding: 2px 4px; }
.chat-correct { display: flex; align-items: flex-start; gap: 7px; background: var(--green-soft); border: 1px solid var(--green-line); border-radius: 8px; padding: 6px 8px; color: #1a4d3a; font-size: 12px; }
.chat-correct b { color: #123b2c; font-weight: 600; }
.chat-avatar { width: 22px; height: 22px; flex: none; display: grid; place-items: center; font-size: 12px; background: var(--surface); border: 1px solid var(--line); border-radius: 50%; box-shadow: none; overflow: hidden; }
.chat-avatar .avatar-img { border-radius: 50%; }
.chat-pts { font-family: var(--font-ui); font-size: 11px; font-weight: 700; color: var(--green); margin-left: 2px; }
.chat-guess { display: flex; align-items: baseline; gap: 6px; padding: 1px 2px; }
.chat-dot { width: 6px; height: 6px; border-radius: 50%; flex: none; background: var(--c, var(--ink)); border: none; }
.chat-text { min-width: 0; }
.guess-note {
  font-size: 12px;
  color: var(--muted);
  font-style: normal;
  line-height: 1.45;
  padding: 8px 10px;
  background: var(--surface-2);
  border: 1px solid var(--line-soft);
  border-radius: 8px;
  text-align: center;
}
.guess-form { display: flex; gap: 6px; align-items: stretch; }
.guess-input {
  flex: 1;
  min-width: 0;
  font-family: var(--font-ui);
  font-size: 13px;
  font-weight: 400;
  color: var(--ink);
  background: #fffefb;
  border: 1px solid var(--line-strong);
  border-radius: 8px;
  padding: 8px 10px;
  box-shadow: none;
  outline: none;
}
.guess-input:focus { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(234, 131, 24, .16); }
.guess-input::placeholder { color: #9b9587; font-weight: 400; }
.overlay {
  position: fixed;
  inset: 0;
  z-index: 80;
  display: grid;
  place-items: center;
  padding: 20px;
  background: rgba(24, 29, 24, .46);
  overflow-y: auto;
}
.modal {
  position: relative;
  width: min(560px, 100%);
  max-height: 90vh;
  overflow-y: auto;
  background: var(--surface);
  border: 1px solid var(--line);
  border-radius: 16px;
  box-shadow: 0 24px 60px -22px rgba(15, 20, 15, .45);
  padding: 24px;
  animation: fade-up .16s ease;
  transform: none;
}
@keyframes fade-up { from { opacity: 0; transform: translateY(6px); } }
.modal-title { font-size: 20px; font-weight: 700; text-align: center; margin-bottom: 6px; letter-spacing: -.01em; color: var(--ink); text-shadow: none; }
.tape { display: none !important; }
.word-modal { text-align: center; }
.word-modal .muted { margin-bottom: 4px; font-size: 12.5px; color: var(--muted); }
.word-choices { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; margin: 18px 0 12px; }
.word-choice {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 6px;
  padding: 16px 8px;
  cursor: pointer;
  color: var(--ink);
  background: var(--surface-2);
  border: 1px solid var(--line-strong);
  border-radius: 10px;
  box-shadow: none;
  font-family: var(--font-ui);
  transition: background-color .12s, border-color .12s;
}
.word-choice.diff-1 { background: #eff6f2; border-color: #c3dbce; transform: none; }
.word-choice.diff-2 { background: #fbf4e8; border-color: #e0c89f; transform: none; }
.word-choice.diff-3 { background: #f9eee8; border-color: #deb8a8; transform: none; }
.word-choice:hover:not(:disabled) { background: #fff; border-color: var(--accent); transform: none; box-shadow: none; }
.word-choice:active:not(:disabled) { transform: translateY(1px); }
.word-choice:disabled { opacity: .55; cursor: default; }
.word-choice.picked { opacity: 1; outline: 2px solid var(--accent); outline-offset: 2px; transform: none; }
.wc-word { font-size: 16px; font-weight: 600; line-height: 1.25; word-break: break-word; }
.wc-diff { font-family: var(--font-ui); font-size: 9.5px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; color: var(--muted); background: transparent; border: none; border-radius: 0; padding: 0; }
.choose-count { font-size: 12px; font-style: normal; color: var(--muted); }
#confetti-canvas { position: fixed; inset: 0; width: 100%; height: 100%; pointer-events: none; z-index: 1; }
.results-modal { width: min(620px, 100%); text-align: center; z-index: 2; }
.results-title { font-size: 23px; font-weight: 700; margin-bottom: 16px; text-shadow: none; color: var(--ink); }
.results-podium { display: flex; align-items: flex-end; justify-content: center; gap: 12px; margin: 8px 0 16px; }
.podium-spot { flex: 1; max-width: 160px; display: flex; flex-direction: column; align-items: center; gap: 4px; min-width: 0; position: relative; }
.podium-medal { font-family: var(--font-ui); font-size: 10px; font-weight: 700; text-transform: uppercase; letter-spacing: .08em; color: var(--muted); line-height: 1; margin-bottom: 2px; }
.podium-spot .avatar-lg { margin: 2px 0; width: 58px; height: 58px; }
.podium-name { font-size: 13px; font-weight: 600; max-width: 100%; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.podium-score { font-family: var(--font-ui); font-size: 11px; font-weight: 600; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 6px; padding: 1px 7px; box-shadow: none; }
.podium-block { width: 100%; display: flex; align-items: center; justify-content: center; font-family: var(--font-ui); font-size: 17px; font-weight: 700; border: 1px solid var(--line); border-radius: 8px; box-shadow: none; margin-top: 6px; color: var(--ink); }
.place-1 .podium-block { height: 76px; background: #f5e1b7; border-color: #dfc07c; }
.place-2 .podium-block { height: 58px; background: #e9ecef; border-color: #cdd4da; }
.place-3 .podium-block { height: 44px; background: #f0dfd3; border-color: #d8bea9; }
.podium-crown { display: none; }
.results-list { display: flex; flex-direction: column; gap: 5px; text-align: left; }
.result-row { display: flex; align-items: center; gap: 8px; background: var(--surface-2); border: 1px solid var(--line-soft); border-radius: 8px; padding: 6px 10px; font-size: 13px; }
.rr-rank { font-family: var(--font-ui); font-size: 11px; color: var(--muted); width: 24px; flex: none; font-variant-numeric: tabular-nums; }
.rr-name { flex: 1; font-weight: 600; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.rr-score { font-family: var(--font-ui); font-weight: 600; font-size: 12px; flex: none; font-variant-numeric: tabular-nums; }
.results-actions { display: flex; gap: 8px; justify-content: center; flex-wrap: wrap; margin-top: 16px; }
.results-actions:empty { display: none; }
.results-modal > .muted { margin-top: 12px; font-style: normal; }
.disconnect-modal { width: min(430px, 100%); text-align: center; }
.disconnect-modal .btn { margin-top: 16px; }
.toast-wrap {
  position: fixed;
  left: 50%;
  bottom: 24px;
  transform: translateX(-50%);
  z-index: 120;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  pointer-events: none;
  width: min(92vw, 520px);
}
.toast {
  background: var(--ink);
  color: #fffdf8;
  border: 1px solid #3b433a;
  border-radius: 9px;
  padding: 9px 15px;
  font-size: 12.5px;
  font-weight: 500;
  box-shadow: 0 10px 24px -12px rgba(0, 0, 0, .45);
  max-width: 100%;
  text-align: center;
  line-height: 1.35;
  animation: toast-in .18s ease;
  transition: opacity .22s, transform .22s;
}
.toast.out { opacity: 0; transform: translateY(5px); }
@keyframes toast-in { from { opacity: 0; transform: translateY(6px); } }

body {
  background-color: #fff9df;
  background-image:
    radial-gradient(circle at 8% 6%, rgba(255, 231, 92, .48), transparent 26%),
    radial-gradient(circle at 93% 8%, rgba(255, 208, 89, .32), transparent 27%),
    radial-gradient(circle at 84% 94%, rgba(255, 242, 138, .44), transparent 26%),
    radial-gradient(circle at 5% 88%, rgba(255, 218, 92, .32), transparent 24%);
  background-attachment: fixed;
}
.muted { font-weight: 600; color: var(--muted); }
.topbar { border-bottom: 1.5px dashed #eedeb0; }
.brand { gap: 11px; }
.brand-goose {
  padding: 7px;
  background: #fff4b8;
  border: 1.5px solid #f2d765;
  border-radius: 16px;
  box-shadow: 0 3px 0 #f9e68f;
  transform: rotate(-3deg);
  transition: transform .2s ease;
}
.brand:hover .brand-goose { transform: rotate(2deg) scale(1.04); }
.brand-goose path:first-child { fill: #fffdf5; stroke: #684522; }
.brand-goose path:nth-of-type(2) { fill: #ffae32; stroke: #684522; }
.brand-goose path:nth-of-type(3) { stroke: #ffae32; }
.brand-goose circle { fill: #684522; }
.brand-text h1 {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 600;
  letter-spacing: -.01em;
  color: #53361d;
}
.brand-dot { color: var(--pink); }
.brand-text p { font-weight: 700; color: var(--muted); }
.topbar-note {
  font-size: 11.5px;
  font-weight: 700;
  color: #86600f;
  background: #fff5c2;
  border: 1px solid #efd878;
  border-radius: 999px;
  padding: 6px 12px;
}

.card {
  background: rgba(255, 254, 246, .97);
  border: 1.5px solid #f3e2ae;
  border-radius: 26px;
  box-shadow: 0 4px 0 #f8edc4, 0 22px 42px -30px rgba(134, 98, 26, .42);
  padding: 24px;
}
.home-card::after {
  content: "";
  position: absolute;
  top: 24px;
  right: 24px;
  width: 9px;
  height: 9px;
  border-radius: 50%;
  background: #ffe159;
  box-shadow: -14px 0 0 #ffc84d, -28px 0 0 #fff0a8;
  pointer-events: none;
}
.join-card::after { box-shadow: -14px 0 0 #ffd56b, -28px 0 0 #fff3b0; }
.card-title {
  font-family: var(--font-display);
  font-size: 20px;
  font-weight: 600;
  letter-spacing: 0;
  color: #55381f;
}
.card-sub { font-size: 13px; font-weight: 600; color: var(--muted); }
.field-label {
  font-weight: 800;
  letter-spacing: .1em;
  color: #a06e22;
}
.text-input {
  height: 46px;
  font-family: var(--font-ui);
  font-size: 14.5px;
  font-weight: 700;
  color: #4f371c;
  background: #fffefa;
  border: 1.5px solid #edd9a1;
  border-radius: 16px;
  padding: 9px 14px;
}
.text-input::placeholder { color: #bfae86; font-weight: 600; }
.text-input:focus {
  background: #fff;
  border-color: var(--accent);
  box-shadow: 0 0 0 4px rgba(245, 192, 38, .24);
}
.field-hint { font-size: 12px; font-weight: 600; color: var(--muted); }
.or-row {
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 500;
  color: #b39870;
}
.or-row::before, .or-row::after { border-top: 1.5px dashed #f0dec0; }

.btn {
  font-family: var(--font-display);
  font-size: 14px;
  font-weight: 500;
  color: #55381f;
  background: #fffdf6;
  border: 1.5px solid #e9d2a8;
  border-radius: 999px;
  padding: 10px 16px;
  box-shadow: 0 3px 0 #f5e4c7;
  transition: transform .12s ease, box-shadow .12s ease, background-color .12s ease, border-color .12s ease, color .12s ease;
}
.btn:hover {
  background: #fff6e2;
  border-color: #e5b863;
  transform: translateY(-1px);
  box-shadow: 0 4px 0 #f3ddb9;
}
.btn:active { transform: translateY(2px); box-shadow: 0 1px 0 #f3ddb9; }
.btn:disabled { opacity: .55; transform: none; }
.btn-primary {
  font-weight: 600;
  color: #4b2e11;
  background: linear-gradient(180deg, #ffe45c 0%, #ffc83d 100%);
  border-color: #e0aa26;
  box-shadow: 0 4px 0 #e6b83d, 0 12px 20px -12px rgba(224, 170, 38, .55);
}
.btn-primary:hover {
  background: linear-gradient(180deg, #ffed7f 0%, #ffd35a 100%);
  border-color: #e0aa26;
  box-shadow: 0 5px 0 #e6b83d, 0 14px 22px -12px rgba(224, 170, 38, .55);
}
.btn-primary:active { box-shadow: 0 2px 0 #e6b83d; }
.btn-secondary { background: #fff1d2; border-color: #f0d188; color: #7c5017; box-shadow: 0 3px 0 #f7e2b7; }
.btn-secondary:hover { background: #ffe9bd; border-color: #e8ba64; box-shadow: 0 4px 0 #f2d8a3; }
.btn-ghost { background: transparent; border-color: #ecd7b2; box-shadow: none; color: #93714c; }
.btn-ghost:hover { background: #fff4de; border-color: #e4bc79; box-shadow: none; }
.btn-ghost:active { box-shadow: none; }
""",
        """
.sticker-goose { background: #fff1c7; border-color: #f0d38c; color: #7c5417; box-shadow: 0 3px 0 #f8e3b5; }
.sticker-pond { background: #fff4df; border-color: #f2d4a8; color: #8b5b22; }
.sticker-sky { background: #fff8e5; border-color: #f1dcaa; color: #8d6421; }
.sticker-berry { background: #ffe9cf; border-color: #f6ca95; color: #9a571d; }
.btn.mini { font-size: 12.5px; padding: 7px 12px; border-radius: 999px; box-shadow: 0 2px 0 #f5e4c7; }
.btn.mini:active { box-shadow: 0 1px 0 #f3ddb9; }
.btn-sm { font-size: 13px; padding: 8px 13px; }
.btn-lg { font-size: 14px; padding: 10px 18px; }
.btn-xl { font-size: 15px; font-weight: 600; padding: 12px 18px; border-radius: 999px; }
#btn-copy { box-shadow: 0 3px 0 #f5e2bd; }
.sticker-goose:hover { background: #ffeab9; border-color: #e4b55a; box-shadow: 0 4px 0 #f1d69f; }
#btn-join-public {
  background: #fff7e2;
  border-color: #f0d294;
  color: #8a5c1f;
  box-shadow: 0 3px 0 #f7e5bd;
}
#btn-join-public:hover { background: #ffefd0; border-color: #e2b563; box-shadow: 0 4px 0 #f1d9a7; }

.avatar-grid { grid-template-columns: repeat(8, minmax(0, 1fr)); gap: 8px; }
.avatar-option {
  padding: 0;
  background: transparent;
  border: 0;
  border-radius: 14px;
  transition: transform .14s ease, filter .14s ease;
}
.avatar-option .avatar-img { border-radius: 14px; }
.avatar-option:hover {
  background: transparent;
  border-color: transparent;
  transform: translateY(-2px);
  box-shadow: none;
  filter: drop-shadow(0 5px 5px rgba(147, 101, 22, .22));
}
.avatar-option.selected {
  background: transparent;
  border-color: transparent;
  box-shadow: none;
  transform: scale(1.04);
  filter: drop-shadow(0 0 5px rgba(243, 185, 30, .6));
}

.privacy-btn {
  padding: 11px 12px;
  background: #fffdf4;
  border: 1.5px solid #f0e0b0;
  border-radius: 16px;
  box-shadow: 0 2px 0 #f9efd0;
}
.privacy-btn:hover { background: #fff9da; border-color: #e9d278; }
.privacy-text b { font-family: var(--font-display); font-size: 14px; font-weight: 500; color: #57391f; }
.privacy-text small { font-size: 11.5px; font-weight: 600; color: var(--muted); }
.privacy-btn::after {
  content: "";
  width: 9px;
  height: 9px;
  background: transparent;
  border: 1.5px solid #dfc66a;
  border-radius: 50%;
  box-shadow: none;
  margin-left: auto;
  flex: none;
}
.privacy-btn.active { background: #fff6c7; border-color: #efc84f; box-shadow: 0 2px 0 #f8e394; }
.privacy-btn.active .privacy-text small { color: #84590f; }
.privacy-btn.active::after { content: ""; background: #f2b21c; border-color: #c98a0c; box-shadow: 0 0 0 3px rgba(242, 178, 28, .22); }
#privacy-public.active { background: #fff7d4; border-color: #edd07a; box-shadow: 0 2px 0 #f8e6a8; }
#privacy-public.active .privacy-text small { color: #866016; }
#privacy-public.active::after { content: ""; background: #f7c948; border-color: #cfa020; box-shadow: 0 0 0 3px rgba(247, 201, 72, .24); }

.steps { margin-top: 18px; padding-top: 15px; border-top: 1.5px dashed #f1dfc1; gap: 11px; }
.step { gap: 11px; }
.step-num {
  width: 24px;
  height: 24px;
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 600;
  color: #8c5d14;
  background: #fff1c1;
  border: 1.5px solid #f4d16b;
  box-shadow: 0 2px 0 #f8e19c;
}
.step:nth-child(2) .step-num { background: #ffe8cf; border-color: #f2c18b; color: #94511b; box-shadow: 0 2px 0 #f8dbb8; }
.step:nth-child(3) .step-num { background: #fff8da; border-color: #f0dda0; color: #8b6822; box-shadow: 0 2px 0 #f7ebc2; }
.step b { font-family: var(--font-display); font-size: 13.5px; font-weight: 500; color: #573a20; }
.step div span { font-size: 12px; font-weight: 600; color: var(--muted); line-height: 1.45; }
.footer { border-top: 1.5px dashed #f0dcb9; color: #9e805a; font-weight: 600; }
.footer b { font-family: var(--font-display); font-weight: 500; color: #9e805a; }

.avatar { background: #fff; border: 1.5px solid #f1dcb8; }
.you-tag {
  font-family: var(--font-display);
  font-size: 9px;
  font-weight: 500;
  letter-spacing: .06em;
  color: #7f5819;
  background: #fff0c4;
  border: 1.5px solid #f1d07b;
  border-radius: 999px;
  padding: 2px 6px;
}
.privacy-pill {
  font-family: var(--font-display);
  font-weight: 500;
  font-size: 10.5px;
  letter-spacing: .06em;
  padding: 7px 11px;
  background: #fff0c6;
  border: 1.5px solid #efcd78;
  color: #8a5c14;
}
.privacy-pill::before { background: var(--pink); }
.privacy-pill.is-public { background: #fff0c8; border-color: #efd081; color: #815b12; }
.privacy-pill.is-public::before { background: #e9b41f; }
.room-pill {
  background: #fffef4;
  border: 1.5px solid #f1d767;
  border-radius: 26px;
  box-shadow: 0 4px 0 #f8e796, 0 20px 30px -26px rgba(146, 104, 24, .42);
  padding: 12px 18px;
  gap: 13px;
}
.room-label { font-weight: 800; letter-spacing: .1em; color: #9c7620; }
.room-code {
  font-family: var(--font-display);
  font-size: 30px;
  font-weight: 600;
  letter-spacing: 6px;
  color: #b57d08;
}
.count-pill {
  font-family: var(--font-display);
  font-size: 11.5px;
  font-weight: 500;
  background: #fff6c8;
  border: 1.5px solid #f0d67a;
  color: #85600f;
  padding: 3px 10px;
}
.lobby-players { gap: 8px; }
.lobby-player {
  background: #fffdf7;
  border: 1.5px solid #f6e6c9;
  border-radius: 16px;
  padding: 8px 11px;
  font-weight: 700;
  color: #57391f;
}
.lobby-player.is-host { background: #fff4d3; border-color: #f0d085; }
.lp-name { font-weight: 700; }
.lobby-empty { font-weight: 600; color: var(--muted); }
.host-badge {
  font-family: var(--font-display);
  font-size: 9.5px;
  font-weight: 500;
  letter-spacing: .06em;
  background: #ffefbe;
  border: 1.5px solid #eecb76;
  color: #825511;
  border-radius: 999px;
  padding: 3px 8px;
}
.setting-row { border-bottom: 1.5px dashed #f1e0c2; padding: 13px 0; }
.setting-name { font-family: var(--font-display); font-size: 14px; font-weight: 500; color: #53371f; }
.setting-desc { font-weight: 600; color: var(--muted); }
.stepper { gap: 7px; }
.stepper-btn {
  width: 32px;
  height: 32px;
  font-family: var(--font-display);
  font-size: 18px;
  font-weight: 500;
  background: #fffaf0;
  border: 1.5px solid #eed7af;
  border-radius: 50%;
  color: #b57a1f;
  box-shadow: 0 2px 0 #f7e8cb;
}
.stepper-btn:hover:not(:disabled) { background: #fff3da; border-color: #e7be73; transform: translateY(-1px); }
.stepper-btn:active:not(:disabled) { transform: translateY(1px); box-shadow: 0 1px 0 #f7e8cb; }
.stepper-val {
  min-width: 54px;
  font-family: var(--font-display);
  font-size: 14px;
  font-weight: 500;
  background: #fff4d6;
  border: 1.5px solid #f3d68e;
  border-radius: 12px;
  color: #815718;
  padding: 7px 8px;
}
.lobby-cta { border-top: 1.5px dashed #f1dfc1; }

.game-top {
  background: rgba(255, 252, 243, .93);
  border-bottom: 1.5px dashed #efdcb8;
  backdrop-filter: blur(8px);
}
.brand-mini .brand-goose { width: 36px; height: 36px; border-radius: 13px; padding: 5px; }
.round-pill {
  font-family: var(--font-display);
  font-size: 12.5px;
  font-weight: 500;
  background: #fff6c4;
  border: 1.5px solid #efd16e;
  border-radius: 999px;
  padding: 7px 12px;
  color: #85600f;
}
.round-pill b { font-family: var(--font-display); font-weight: 600; color: #6e4811; }
.word-display { font-family: var(--font-display); font-weight: 600; letter-spacing: .08em; color: #52361e; }
.word-display.is-drawer { color: #b07708; }
.word-sub { font-weight: 600; color: var(--muted); }
.timer-ring .ring-bg { stroke: #f7e8ac; }
.ring-fg { stroke: var(--pink); }
.timer-ring.low .ring-fg { stroke: var(--red); }
.timer-text { font-family: var(--font-display); font-weight: 600; font-size: 13px; color: #52361e; }
.icon-btn {
  width: 40px;
  height: 40px;
  background: #fffaf0;
  border: 1.5px solid #efd9b2;
  border-radius: 50%;
  color: #9f6f27;
  box-shadow: 0 2px 0 #f7e7c9;
}
.icon-btn:hover { background: #fff2d6; border-color: #e8bd78; }
.icon-btn.muted { background: #fff1db; color: #b17b34; border-color: #f0d6b0; }
.players-panel, .chat-panel { padding: 16px; border-radius: 24px; }
.players-panel .card-title, .chat-panel .card-title {
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 500;
  letter-spacing: .08em;
  color: #a07a42;
}
.game-players { gap: 6px; }
.gp { border-radius: 14px; padding: 7px 6px; gap: 6px; }
.gp.is-you { border-color: #f0dbb9; background: #fffaf2; }
.gp.is-drawer { background: #fff3d8; border-color: #efc67a; }
.gp.is-guessed { background: #fff1dc; border-color: #f0cd99; }
.gp-rank { font-family: var(--font-display); font-weight: 500; color: #b9a27e; width: 10px; }
.gp-name { font-weight: 700; color: #573a20; }
.gp-name .you-tag { margin-left: 2px; padding: 1px 5px; font-size: 8.5px; }
.gp-score { font-family: var(--font-display); font-weight: 600; color: #573a20; }
.gp-draw { width: 8px; height: 8px; background: var(--pink); }
.gp-ok { color: #a26c12; }
.board-col { gap: 12px; }
.canvas-wrap {
  background: #fffdf6;
  border: 1.5px solid #f2dba9;
  border-radius: 26px;
  box-shadow: 0 4px 0 #f9e8c5, 0 18px 34px -28px rgba(149, 102, 34, .38);
}
#draw-canvas { background: #fffef9; border: 1.5px dashed #f0dcb2; border-radius: 18px; }
.turn-banner { background: rgba(255, 250, 238, .9); border-radius: 18px; }
.turn-banner-card {
  border: 1.5px solid #f2d6a0;
  border-radius: 20px;
  box-shadow: 0 4px 0 #f9e7c0, 0 16px 32px -18px rgba(131, 87, 27, .35);
  padding: 16px 24px;
}
#turn-banner-text { font-family: var(--font-display); font-weight: 500; font-size: 20px; color: #55381f; }
#turn-banner-text b { font-family: var(--font-display); font-weight: 600; color: #c06f0a; }
.turn-banner-sub { font-weight: 600; }
.toolbar {
  background: #fffdf7;
  border-color: #f3e0bd;
  border-radius: 22px;
  padding: 11px 13px;
  box-shadow: 0 3px 0 #faeacb, 0 14px 26px -26px rgba(139, 94, 28, .35);
}
.tool-label { font-family: var(--font-display); font-size: 10px; font-weight: 500; letter-spacing: .06em; color: #a37b3e; }
.swatch { width: 21px; height: 21px; border: 2px solid #fff; box-shadow: 0 0 0 1px #ecd8b2; }
.swatch:hover { transform: scale(1.14); }
.swatch.selected { outline: 2.5px solid var(--pink); outline-offset: 1px; transform: scale(1.08); box-shadow: 0 0 0 1px #fff; }
.size-btn {
  width: 34px;
  height: 34px;
  background: #fff9ee;
  border: 1.5px solid #efd8b1;
  border-radius: 12px;
}
.size-btn:hover { background: #fff1d6; border-color: #e9bd79; }
.size-btn.selected { background: #fff0c8; border-color: #ecb24c; box-shadow: 0 2px 0 #f4d996; }
.size-dot { background: #6b4520; }
.tool-btn {
  font-family: var(--font-display);
  font-size: 12.5px;
  font-weight: 500;
  padding: 8px 12px;
  background: #fffaf0;
  border: 1.5px solid #edcf9c;
  border-radius: 999px;
  color: #7b551e;
  box-shadow: 0 2px 0 #f7e4c2;
}
.tool-btn:hover { background: #fff1d8; border-color: #e7b766; }
.tool-btn:active { transform: translateY(1px); box-shadow: 0 1px 0 #f7e4c2; }
.tool-btn.active { background: #ffe066; border-color: #dfb02b; color: #4b2f12; }
.chat-panel { gap: 9px; }
.chat-log {
  padding: 9px;
  gap: 6px;
  background: #fffaf0;
  border: 1.5px solid #f5e4c6;
  border-radius: 18px;
  scrollbar-color: #eccd8e transparent;
  scrollbar-width: thin;
}
.chat-sys { font-size: 11px; font-weight: 600; color: #ae9270; }
.chat-guess { gap: 7px; padding: 2px; font-weight: 600; color: #684a2d; }
.chat-correct {
  background: #fff3d8;
  border: 1.5px solid #f0cf8f;
  border-radius: 12px;
  padding: 7px 9px;
  color: #805416;
}
.chat-avatar { border-color: #f0d9b3; background: #fff; }
.chat-pts { font-family: var(--font-display); font-weight: 600; color: #a86e12; }
.guess-note {
  background: #fff5dc;
  border: 1.5px dashed #efd48f;
  border-radius: 14px;
  color: #88611c;
  font-weight: 600;
  padding: 9px 11px;
}
.guess-input {
  height: 40px;
  border: 1.5px solid #eed6ab;
  border-radius: 14px;
  background: #fffefa;
  font-weight: 600;
  padding: 8px 12px;
}
.guess-input:focus { border-color: var(--pink); box-shadow: 0 0 0 3px rgba(242, 165, 31, .2); }
.guess-input::placeholder { color: #bfae8e; font-weight: 600; }
.guess-form .btn { border-radius: 14px; padding: 8px 13px; font-size: 12.5px; }

.overlay { background: rgba(68, 48, 22, .38); backdrop-filter: blur(4px); }
.modal {
  background: #fffef9;
  border: 1.5px solid #f4d89f;
  border-radius: 30px;
  box-shadow: 0 6px 0 #f8e6bd, 0 30px 70px -28px rgba(82, 56, 20, .5);
  padding: 26px;
  scrollbar-color: #eacb8a transparent;
  scrollbar-width: thin;
}
.modal-title {
  font-family: var(--font-display);
  font-size: 23px;
  font-weight: 600;
  letter-spacing: 0;
  color: #4f331c;
}
.word-modal .muted { font-weight: 600; font-size: 13px; color: var(--muted); }
.word-choices { gap: 12px; margin: 20px 0 14px; }
.word-choice {
  gap: 7px;
  padding: 18px 10px;
  border-width: 2px;
  border-radius: 22px;
  box-shadow: 0 4px 0 rgba(0, 0, 0, .04);
  transition: transform .13s ease, box-shadow .13s ease, background-color .13s ease, border-color .13s ease;
}
.word-choice.diff-1 { background: #fff9e3; border-color: #f0db9f; box-shadow: 0 4px 0 #f7ebc6; }
.word-choice.diff-2 { background: #fff2c9; border-color: #f1d070; box-shadow: 0 4px 0 #f8e3a4; }
.word-choice.diff-3 { background: #ffe7cc; border-color: #eebe85; box-shadow: 0 4px 0 #f6d7b3; }
.word-choice:hover:not(:disabled) { background: #fffdf5; border-color: #e7b44a; transform: translateY(-3px) rotate(-.6deg); box-shadow: 0 7px 0 #f4dea4; }
.word-choice.diff-1:hover:not(:disabled) { background: #fffcf0; border-color: #e5c257; box-shadow: 0 7px 0 #f3e4b0; }
.word-choice.diff-2:hover:not(:disabled) { background: #fff7e2; border-color: #e7b037; box-shadow: 0 7px 0 #f2d992; }
.word-choice.diff-3:hover:not(:disabled) { background: #fff1e2; border-color: #e39c50; box-shadow: 0 7px 0 #f1d0aa; }
.word-choice:active:not(:disabled) { transform: translateY(1px); box-shadow: 0 2px 0 #f4dea4; }
.word-choice.picked { outline: 3px solid var(--accent); outline-offset: 2px; transform: none; }
.wc-word { font-family: var(--font-display); font-size: 18px; font-weight: 600; color: #4f341d; line-height: 1.2; }
.wc-diff { font-family: var(--font-display); font-size: 10px; font-weight: 500; letter-spacing: .09em; color: #9c8059; }
.choose-count { font-weight: 700; color: #9f835a; }
.results-title { font-family: var(--font-display); font-size: 27px; font-weight: 600; color: #4f331c; }
.results-podium { gap: 14px; margin: 8px 0 18px; }
.podium-medal { font-family: var(--font-display); font-size: 10.5px; font-weight: 500; color: #a98b61; }
.podium-name { font-weight: 700; color: #56391f; }
.podium-score {
  font-family: var(--font-display);
  font-size: 12px;
  font-weight: 500;
  background: #fff4d4;
  border: 1.5px solid #efd391;
  border-radius: 999px;
  padding: 2px 9px;
  color: #885d1c;
}
.podium-block {
  font-family: var(--font-display);
  font-weight: 600;
  border-width: 1.5px;
  border-radius: 18px;
  margin-top: 7px;
}
.place-1 .podium-block { background: #ffe28c; border-color: #ecbf5a; color: #7f5510; box-shadow: 0 4px 0 #f2d68c; }
.place-2 .podium-block { background: #ffe9cf; border-color: #f1d0a3; color: #80511e; box-shadow: 0 4px 0 #f7ddc0; }
.place-3 .podium-block { background: #fff5dc; border-color: #f0dfb6; color: #87652a; box-shadow: 0 4px 0 #f8ead0; }
.result-row {
  background: #fffaf0;
  border: 1.5px solid #f5e5c9;
  border-radius: 14px;
  padding: 7px 11px;
  font-weight: 600;
}
.rr-rank { font-family: var(--font-display); font-weight: 500; color: #ad9066; }
.rr-name { font-weight: 700; color: #55381f; }
.rr-score { font-family: var(--font-display); font-weight: 600; color: #55381f; }
.disconnect-modal { text-align: center; }
.disconnect-modal code { background: #fff0c8; border-color: #efd081; border-radius: 7px; color: #8a5a14; }
.toast {
  font-family: var(--font-display);
  font-weight: 500;
  color: #4b2e12;
  background: #ffe066;
  border: 1.5px solid #f2dc7c;
  border-radius: 999px;
  padding: 10px 18px;
  box-shadow: 0 4px 0 #dfb63c, 0 14px 28px -14px rgba(95, 66, 18, .4);
}

body::before {
  content: "";
  position: fixed;
  top: -190px;
  right: -160px;
  width: 610px;
  height: 610px;
  border-radius: 50%;
  background:
    radial-gradient(circle at 50% 50%, rgba(255, 243, 176, .96) 0 22%, rgba(255, 221, 98, .58) 34%, rgba(255, 221, 98, 0) 61%),
    repeating-conic-gradient(from 4deg, rgba(239, 174, 35, .26) 0deg 4deg, transparent 4deg 15deg);
  -webkit-mask-image: radial-gradient(circle, #000 0 56%, transparent 72%);
  mask-image: radial-gradient(circle, #000 0 56%, transparent 72%);
  pointer-events: none;
  z-index: 0;
}
body::after {
  content: "";
  position: fixed;
  left: -180px;
  bottom: -220px;
  width: 600px;
  height: 600px;
  border-radius: 50%;
  background: repeating-radial-gradient(circle at 50% 50%, rgba(232, 171, 38, .28) 0 2px, transparent 2px 25px);
  -webkit-mask-image: radial-gradient(circle, transparent 0 14%, #000 35%, rgba(0, 0, 0, .65) 52%, transparent 74%);
  mask-image: radial-gradient(circle, transparent 0 14%, #000 35%, rgba(0, 0, 0, .65) 52%, transparent 74%);
  pointer-events: none;
  z-index: 0;
}
.brand-goose {
  width: 48px;
  height: 48px;
  padding: 7px;
  border-radius: 16px;
  background: linear-gradient(180deg, #fff7be 0%, #ffe57a 100%);
  border: 2px solid #e7b73c;
  box-shadow: 0 3px 0 #dcae35, inset 0 2px 0 rgba(255, 255, 255, .72);
}
.brand:hover .brand-goose { transform: rotate(-5deg) scale(1.04); }
.brand-text h1 {
  position: relative;
  display: inline-block;
  padding-bottom: 5px;
  font-size: 25px;
  font-weight: 600;
  letter-spacing: -.02em;
}
.brand-text h1::after {
  content: "";
  position: absolute;
  left: 1px;
  bottom: 0;
  width: 56px;
  height: 4px;
  border-radius: 999px;
  background: linear-gradient(90deg, #ffd54a, #f1aa1c);
}
.topbar-note::before {
  content: "";
  display: inline-block;
  width: 7px;
  height: 7px;
  border-radius: 50%;
  margin-right: 6px;
  background: #efab1d;
  box-shadow: 0 0 0 2px #ffe38a;
  vertical-align: 1px;
}
.home-card, .lobby-grid .card, .players-panel, .chat-panel {
  background: linear-gradient(180deg, #fffce8 0%, #fffef7 108px);
  border: 2px solid #efd37d;
  box-shadow: 0 5px 0 #f4df98, 0 26px 46px -30px rgba(125, 83, 14, .36), inset 0 1px 0 rgba(255, 255, 255, .9);
}
.home-card { background: linear-gradient(180deg, #fffbe0 0%, #fffef7 128px); }
.players-panel, .chat-panel { background: linear-gradient(180deg, #fffbe2 0%, #fffef7 116px); }
.home-card::after {
  content: "";
  position: absolute;
  top: 24px;
  right: 24px;
  width: 12px;
  height: 12px;
  border-radius: 50%;
  background: #ffd54a;
  border: 1.5px solid #db9e16;
  box-shadow:
    0 -9px 0 -4.5px #e4a91d,
    0 9px 0 -4.5px #e4a91d,
    -9px 0 0 -4.5px #e4a91d,
    9px 0 0 -4.5px #e4a91d,
    -7px -7px 0 -4.8px #efbd36,
    7px -7px 0 -4.8px #efbd36,
    -7px 7px 0 -4.8px #efbd36,
    7px 7px 0 -4.8px #efbd36;
  pointer-events: none;
  transform: rotate(8deg);
  transition: transform .35s ease;
}
.home-card:hover::after { transform: rotate(40deg) scale(1.08); }
.card-head { align-items: center; }
.home-card .card-head { padding-right: 30px; }
.goose-note {
  display: inline-flex;
  align-items: center;
  padding: 4px 10px;
  font-family: var(--font-display);
  font-size: 10.5px;
  font-weight: 500;
  letter-spacing: .01em;
  white-space: nowrap;
  color: #7f5a10;
  background: #fff3b5;
  border: 1.5px solid #eccf6a;
  border-radius: 999px;
  box-shadow: 0 2px 0 #f3df98;
  transform: rotate(-1.5deg);
}
.join-card .goose-note { transform: rotate(1.5deg); }
.chat-panel .goose-note { display: none; }
.home-card .card-title, .lobby-grid .card-title {
  padding: 0 3px;
  margin-left: -3px;
  font-size: 22px;
  font-weight: 600;
  color: #4d341b;
  background: linear-gradient(180deg, transparent 58%, #ffe57a 58%, #ffe57a 92%, transparent 92%);
  border-radius: 4px;
}
.players-panel .card-title, .chat-panel .card-title { color: #7e5a12; font-weight: 600; letter-spacing: .1em; }
.players-panel .card-title::before, .chat-panel .card-title::before {
  content: "";
  display: inline-block;
  width: 8px;
  height: 8px;
  margin-right: 6px;
  border-radius: 50%;
  background: #f2b51f;
  box-shadow: 0 0 0 3px #f8e3a1;
  vertical-align: 1px;
}
.text-input {
  background: #fffef7;
  box-shadow: inset 0 2px 0 rgba(203, 157, 48, .08);
}
.text-input:hover { border-color: #e3c15b; }
.code-input {
  font-family: var(--font-display);
  font-weight: 600;
  color: #6d4b08;
  background: #fff8cf;
  border-color: #eac64e;
  box-shadow: inset 0 2px 0 rgba(196, 143, 22, .10), 0 2px 0 #f5e3a0;
}
.code-input::placeholder { color: #b38b22; }
.btn-primary {
  position: relative;
  overflow: hidden;
  text-shadow: 0 1px 0 rgba(255, 255, 255, .35);
}
.btn-primary::after {
  content: "";
  position: absolute;
  top: -60%;
  left: -20%;
  width: 24%;
  height: 220%;
  background: linear-gradient(90deg, transparent, rgba(255, 255, 255, .58), transparent);
  transform: skewX(-18deg) translateX(-300%);
  transition: transform .65s ease;
  pointer-events: none;
}
.btn-primary:hover::after { transform: skewX(-18deg) translateX(820%); }
.btn-primary:disabled::after { display: none; }
.btn-secondary {
  background: linear-gradient(180deg, #fff8cf 0%, #ffeb9d 100%);
  border-color: #e6c052;
  color: #5c3c0d;
  box-shadow: 0 3px 0 #f0d889;
}
.btn-secondary:hover {
  background: linear-gradient(180deg, #fffbe0 0%, #fff2b8 100%);
  border-color: #dcb13a;
  box-shadow: 0 4px 0 #eed27a;
}
.btn-light {
  background: #fff9df;
  border-color: #e7ca71;
  color: #6e4b0f;
}
.btn-light:hover { background: #fff4c2; border-color: #dcb645; }
.btn:focus-visible, .privacy-btn:focus-visible, .avatar-option:focus-visible, .stepper-btn:focus-visible, .icon-btn:focus-visible, .swatch:focus-visible, .size-btn:focus-visible, .tool-btn:focus-visible, .word-choice:focus-visible {
  outline: 3px solid rgba(185, 130, 12, .55);
  outline-offset: 2px;
}
.avatar, .chat-avatar { background: transparent; border: 0; }
.avatar-option { position: relative; overflow: visible; }
.avatar-option.selected { z-index: 1; }
.avatar-option.selected::after {
  content: "✓";
  position: absolute;
  top: -5px;
  right: -5px;
  width: 19px;
  height: 19px;
  display: grid;
  place-items: center;
  border-radius: 50%;
  background: #5b3d16;
  border: 2px solid #fff5bf;
  color: #ffe36a;
  font-family: var(--font-ui);
  font-size: 10px;
  font-weight: 800;
  line-height: 1;
  box-shadow: 0 2px 0 rgba(130, 85, 16, .3);
}
.privacy-btn.active {
  background: linear-gradient(180deg, #fffbe0 0%, #fff2b0 100%);
}
.step { position: relative; }
.step:not(:last-child)::after {
  content: "";
  position: absolute;
  left: 11px;
  top: 27px;
  bottom: -9px;
  border-left: 2px dotted #e7c766;
  opacity: .8;
}
.room-pill {
  background: linear-gradient(180deg, #fffef3 0%, #fff6c8 100%);
  border: 2px solid #efcb58;
  box-shadow: 0 5px 0 #f0d576, 0 22px 32px -28px rgba(129, 86, 16, .42);
}
.room-code { color: #b07606; text-shadow: 0 2px 0 #fff; }
.room-pill .btn.mini {
  background: #fff9dc;
  border-color: #e6c14d;
  box-shadow: 0 2px 0 #f0d77c;
}
.lobby-empty {
  display: block;
  padding: 12px 14px;
  text-align: center;
  border: 1.5px dashed #e9ce7e;
  border-radius: 14px;
  background: #fffbe7;
  color: #92773f;
}
.game-top {
  background: linear-gradient(180deg, rgba(255, 253, 241, .96) 0%, rgba(255, 248, 215, .93) 100%);
  border-bottom: 1.5px dashed #e7cc7d;
}
.timer-ring {
  border-radius: 50%;
  background: #fff9dd;
  box-shadow: 0 2px 0 #eed982, inset 0 0 0 2px #fffef4;
}
.word-display {
  padding: 2px 16px 3px;
  border-radius: 15px;
  background: linear-gradient(180deg, #fffef0 0%, #fff5c0 100%);
  border: 1.5px solid #ecd06c;
  box-shadow: 0 3px 0 #f0d983;
  text-shadow: 0 1px 0 #fff;
}
.canvas-wrap {
  background: #fffef8;
  border: 2px solid #ebc85a;
  box-shadow: 0 6px 0 #f2d87f, 0 28px 44px -30px rgba(130, 86, 14, .38);
}
.toolbar {
  background: linear-gradient(180deg, #fffdf0 0%, #fff8d9 100%);
  border: 2px solid #edd27f;
  box-shadow: 0 4px 0 #f2da8e, 0 16px 28px -26px rgba(139, 94, 20, .35);
}
.tool-group + .tool-group {
  padding-left: 12px;
  border-left: 1.5px dashed #e9d28b;
}
.tool-label { color: #91702a; }
.tool-btn {
  background: #fffef6;
  border-color: #e5c66b;
  color: #6e4b14;
  box-shadow: 0 2px 0 #efd88f;
}
.tool-btn:hover { background: #fff6cc; border-color: #dab747; }
.tool-btn.active {
  background: linear-gradient(180deg, #ffe877 0%, #ffd147 100%);
  border-color: #d9a625;
  box-shadow: 0 2px 0 #e4b637;
}
.turn-banner { background: rgba(255, 251, 231, .88); }
.turn-banner-card {
  background: linear-gradient(180deg, #fffef5 0%, #fff6c7 100%);
  border: 2px solid #eac856;
  box-shadow: 0 5px 0 #f1d885, 0 20px 36px -18px rgba(131, 87, 27, .35);
}
.turn-banner-card::before {
  content: "✦";
  display: block;
  margin-bottom: 4px;
  color: #dba117;
  font-size: 14px;
  line-height: 1;
}
.guess-note {
  text-align: center;
  font-family: var(--font-display);
  font-weight: 500;
  color: #7e5a0f;
  background: #fff6c7;
  border-color: #e3be4c;
  box-shadow: inset 0 1px 0 #fffef2;
}
.chat-log {
  background: #fffdf2;
  border-color: #eed792;
  box-shadow: inset 0 2px 0 rgba(207, 161, 50, .07);
}
.chat-log:empty {
  justify-content: center;
  align-items: center;
  padding: 18px;
}
.chat-log:empty::before {
  content: "No guesses yet — give it a honk!";
  max-width: 170px;
  text-align: center;
  font-family: var(--font-display);
  font-size: 12.5px;
  font-weight: 500;
  line-height: 1.35;
  color: #b1975f;
}
.modal {
  background: linear-gradient(180deg, #fffef6 0%, #fffdf5 100%);
  border: 2px solid #eccd73;
  box-shadow: 0 6px 0 #f0d77b, 0 34px 70px -30px rgba(82, 56, 20, .5);
}
.word-modal .modal-title::after, .results-title::after {
  content: "";
  display: block;
  width: 54px;
  height: 4px;
  margin: 9px auto 0;
  border-radius: 999px;
  background: linear-gradient(90deg, #ffd54a, #eeaa1e);
}
.word-choice {
  position: relative;
  overflow: hidden;
}
.word-choice::before {
  content: "";
  position: absolute;
  inset: 0 0 auto 0;
  height: 5px;
  background: #ffe066;
}
.word-choice.diff-1 { background: #fffbe2; border-color: #efdb8b; box-shadow: 0 4px 0 #f6e9b5; }
.word-choice.diff-2 { background: #fff4c2; border-color: #efce64; box-shadow: 0 4px 0 #f7e18d; }
.word-choice.diff-3 { background: #ffedcf; border-color: #f0c27a; box-shadow: 0 4px 0 #f7d9ad; }
.word-choice.diff-1::before { background: #ffe066; }
.word-choice.diff-2::before { background: #ffc843; }
.word-choice.diff-3::before { background: #f49a32; }
.word-choice.diff-1:hover:not(:disabled) { background: #fffef2; border-color: #e5c44f; box-shadow: 0 7px 0 #f2e4a6; }
.word-choice.diff-2:hover:not(:disabled) { background: #fff9da; border-color: #e3b234; box-shadow: 0 7px 0 #f1d982; }
.word-choice.diff-3:hover:not(:disabled) { background: #fff5e2; border-color: #e39a48; box-shadow: 0 7px 0 #f0d0a2; }
.wc-diff {
  display: inline-flex;
  align-self: center;
  padding: 2px 8px;
  font-size: 9px;
  font-weight: 600;
  letter-spacing: .12em;
  color: #7e5a10;
  background: rgba(255, 255, 255, .7);
  border: 1px solid rgba(180, 130, 25, .28);
  border-radius: 999px;
}
.podium-medal {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 2px 8px;
  background: #fff2ba;
  border: 1.5px solid #ecd17a;
  border-radius: 999px;
  color: #805a10;
}
.place-1 .podium-medal { background: #ffe36b; border-color: #e0b32b; color: #684608; }
.place-1 .podium-medal::before { content: "✦"; font-size: 9px; line-height: 1; }
.place-1 .podium-block {
  background: linear-gradient(180deg, #ffe877 0%, #ffd147 100%);
  border-color: #dfae27;
  color: #714a06;
  box-shadow: 0 5px 0 #e9bd42, inset 0 2px 0 rgba(255, 255, 255, .45);
}
.place-2 .podium-block {
  background: linear-gradient(180deg, #ffe8b5 0%, #ffcf83 100%);
  border-color: #e8ba66;
  color: #7a5310;
  box-shadow: 0 5px 0 #f0d383;
}
.place-3 .podium-block {
  background: linear-gradient(180deg, #fff9e1 0%, #ffefbf 100%);
  border-color: #e8d28a;
  color: #84631e;
  box-shadow: 0 5px 0 #f2e2af;
}
.result-row { background: #fffdf5; border-color: #f0dfae; }
.rr-rank {
  display: inline-grid;
  place-items: center;
  width: 23px;
  height: 23px;
  flex: none;
  border-radius: 50%;
  background: #fff2bf;
  border: 1.5px solid #ecd078;
  color: #805b12;
  font-size: 9.5px;
}
.footer-links {
  padding: 3px 10px;
  background: #fff4b8;
  border: 1.5px solid #ebd06f;
  border-radius: 999px;
  color: #7d5a0f;
}
@media (prefers-reduced-motion: reduce) {
  .btn-primary::after { display: none; }
  .home-card::after { transition: none; }
}

@media (max-width: 1200px) {
  .game-layout { grid-template-columns: 200px minmax(0, 1fr) 258px; gap: 12px; padding: 14px 16px 20px; }
  .game-top { padding: 10px 16px; }
  .chat-log { min-height: 220px; }
}
@media (max-width: 900px) {
  .home-grid, .lobby-grid { grid-template-columns: 1fr; }
  .game-layout { grid-template-columns: 1fr; gap: 12px; }
  .board-col { order: 1; }
  .players-panel { order: 2; }
  .chat-panel { order: 3; }
  .game-players { flex-direction: row; flex-wrap: wrap; }
  .gp { flex: 1 1 150px; }
  .chat-log { flex: none; height: 240px; min-height: 0; }
  .word-bar { order: 5; flex-basis: 100%; min-width: 0; }
  .tool-actions { margin-left: 0; }
  .tool-group + .tool-group { padding-left: 0; border-left: 0; }
  .footer { justify-content: center; text-align: center; }
  .home-inner, .lobby-inner { padding-left: 16px; padding-right: 16px; }
  .lobby-inner { padding-bottom: 32px; }
}
@media (max-width: 560px) {
  body::before { width: 340px; height: 340px; top: -150px; right: -140px; opacity: .8; }
  body::after { width: 380px; height: 380px; left: -160px; bottom: -180px; opacity: .65; }
  .home-inner { padding: 16px 14px 14px; gap: 16px; }
  .lobby-inner { padding: 16px 14px 28px; }
  .home-topbar, .lobby-top { padding-bottom: 12px; }
  .card, .home-card { padding: 18px; border-radius: 24px; }
  .home-card::after { top: 22px; right: 22px; }
  .home-card .card-head { padding-right: 26px; }
  .home-card .card-title, .lobby-grid .card-title { font-size: 20px; }
  .goose-note { padding: 3px 8px; font-size: 9.5px; }
  .brand-goose { width: 42px; height: 42px; border-radius: 15px; padding: 6px; }
  .brand-text h1 { font-size: 22px; }
  .brand-text h1::after { width: 44px; height: 3px; }
  .brand-text p { font-size: 11px; }
  .topbar-note { display: none; }
  .avatar-grid { grid-template-columns: repeat(6, minmax(0, 1fr)); gap: 6px; }
  .avatar-option { border-radius: 11px; padding: 0; }
  .avatar-option .avatar-img { border-radius: 11px; }
  .avatar-option.selected::after { top: -4px; right: -4px; width: 17px; height: 17px; font-size: 9px; }
  .join-row { gap: 6px; }
  .code-input { font-size: 18px; letter-spacing: 4px; padding-left: 10px; }
  .join-row .btn { min-width: 78px; padding: 9px 12px; }
  .privacy-btn { padding: 10px; border-radius: 15px; }
  .room-pill { width: 100%; padding: 11px 12px; gap: 8px; justify-content: center; border-radius: 22px; border-width: 1.5px; box-shadow: 0 4px 0 #f0d576; }
  .room-code { font-size: 24px; letter-spacing: 4px; }
  .game-top { padding: 10px 12px; gap: 8px; }
  .game-layout { padding: 12px 12px 20px; gap: 10px; }
  .players-panel, .chat-panel { padding: 14px; border-radius: 22px; }
  .gp { flex-basis: 100%; padding: 9px 10px; gap: 8px; }
  .gp-name .you-tag { padding: 2px 6px; font-size: 9px; }
  .word-display { padding: 1px 12px 2px; border-radius: 13px; font-size: clamp(20px, 6vw, 28px); }
  .canvas-wrap { border-width: 1.5px; box-shadow: 0 4px 0 #f2d87f; }
  .toolbar { padding: 10px; border-radius: 20px; border-width: 1.5px; box-shadow: 0 3px 0 #f2da8e; }
  .modal { padding: 22px 16px; border-radius: 24px; }
  .modal-title { font-size: 21px; }
  .results-title { font-size: 24px; }
  .word-choices { gap: 8px; }
  .word-choice { padding: 14px 6px; border-radius: 18px; }
  .wc-word { font-size: 14px; }
  .results-podium { gap: 8px; }
  .podium-spot { max-width: 120px; }
  .podium-medal { padding: 1px 6px; }
}

:root {
  --bg: #f4f5f7;
  --surface: #ffffff;
  --surface-2: #f8f9fb;
  --ink: #1f2937;
  --muted: #667085;
  --faint: #98a2b3;
  --line: #e4e7ec;
  --line-soft: #eef0f4;
  --line-strong: #d0d5dd;
  --accent: #3563e9;
  --accent-strong: #244bc4;
  --accent-soft: #eef4ff;
  --pink: #3563e9;
  --pink-deep: #244bc4;
  --lavender: #eef4ff;
  --lavender-soft: #f5f8ff;
  --mint: #067647;
  --mint-soft: #ecfdf3;
  --sky: #3563e9;
  --sky-soft: #eef4ff;
  --butter: #f2f4f7;
  --butter-soft: #f8f9fb;
  --green: #067647;
  --green-soft: #ecfdf3;
  --green-line: #abefc6;
  --blue: #3563e9;
  --blue-soft: #eef4ff;
  --red: #d92d20;
  --font-ui: "Segoe UI", system-ui, -apple-system, BlinkMacSystemFont, Roboto, Helvetica, Arial, sans-serif;
  --font-display: var(--font-ui);
  --font-mono: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}
body { font-family: var(--font-ui); color: var(--ink); background-color: var(--bg); background-image: none; }
h1, h2, h3, h4, button, input { font-family: var(--font-ui); }
body::before, body::after, .paper-grain { display: none !important; content: none !important; }
code { font-family: var(--font-mono); background: var(--surface-2); border: 1px solid var(--line); border-radius: 4px; color: var(--ink); }

.topbar { background: transparent; border-bottom: 1px solid var(--line); }
.home-topbar, .lobby-top { padding: 0 0 16px; }
.brand { gap: 10px; }
.brand-goose { width: 36px; height: 36px; padding: 5px; background: #fff; border: 1px solid var(--line); border-radius: 9px; box-shadow: none; transform: none; }
.brand:hover .brand-goose { transform: none; }
.brand-small .brand-goose { width: 32px; height: 32px; }
.brand-mini .brand-goose { width: 32px; height: 32px; padding: 4px; border-radius: 8px; }
.brand-goose path:first-child { fill: #f9fafb; stroke: #344054; }
.brand-goose path:nth-of-type(2) { fill: #3563e9; stroke: #344054; }
.brand-goose path:nth-of-type(3) { stroke: #3563e9; }
.brand-goose circle { fill: #344054; }
.brand-text h1 { display: inline-block; position: static; padding-bottom: 0; font-size: 20px; font-weight: 700; line-height: 1.15; letter-spacing: -.02em; color: var(--ink); text-shadow: none; }
.brand-small .brand-text h1 { font-size: 18px; }
.brand-text h1::after { display: none !important; content: none !important; }
.brand-dot { color: var(--accent); }
.brand-text p { margin-top: 2px; font-size: 12px; font-weight: 400; color: var(--muted); }
.topbar-note { display: none; }
.topbar-actions { gap: 8px; }

.home-inner { padding: 32px 24px 24px; gap: 24px; }
.home-grid { gap: 20px; }
.lobby-inner { padding: 28px 24px 40px; gap: 16px; }
.lobby-grid { gap: 18px; }
.game-layout { gap: 16px; padding: 16px 20px 24px; }

#app .card, #app .players-panel, #app .chat-panel { background: #fff; border: 1px solid var(--line); border-radius: 12px; box-shadow: 0 1px 2px rgba(16, 24, 40, .04); transform: none; }
#app .home-card, #app .join-card { padding: 24px; }
#app .players-panel, #app .chat-panel { padding: 14px; }
.home-card::after, .join-card::after, .goose-note { display: none !important; content: none !important; }
.card-head { align-items: center; }
.home-card .card-head { padding-right: 0; }
.card-sub { font-size: 12.5px; font-weight: 400; color: var(--muted); }
#app .card-title { padding: 0; margin-left: 0; background: none; border-radius: 0; font-size: 18px; font-weight: 600; letter-spacing: -.01em; color: var(--ink); text-shadow: none; }
.players-panel .card-title, .chat-panel .card-title { font-size: 11px; font-weight: 600; text-transform: uppercase; letter-spacing: .06em; color: var(--muted); }
.players-panel .card-title::before, .chat-panel .card-title::before { display: none !important; content: none !important; }
#app .home-card .card-title, #app .lobby-grid .card-title { font-size: 18px; font-weight: 600; letter-spacing: -.01em; color: var(--ink); }

.field-label { margin: 16px 0 6px; font-size: 12.5px; font-weight: 600; letter-spacing: 0; text-transform: none; color: #475467; }
.home-card .card-head + .field-label { margin-top: 0; }
.text-input { font-size: 14px; font-weight: 400; color: var(--ink); background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; }
.text-input:hover { border-color: #98a2b3; }
.text-input:focus { background: #fff; border-color: var(--accent); box-shadow: 0 0 0 3px rgba(53, 99, 233, .14); }
.text-input::placeholder { color: var(--faint); font-weight: 400; }
.code-input { height: 42px; padding: 8px 8px 8px 13px; font-family: var(--font-mono); font-size: 20px; font-weight: 600; letter-spacing: 5px; color: var(--ink); background: #fff; border-color: var(--line-strong); box-shadow: none; }
.code-input::placeholder { color: var(--faint); }
.field-hint { font-size: 12px; font-weight: 400; color: var(--muted); }
.muted { font-weight: 400; color: var(--muted); }

.btn { padding: 9px 14px; font-size: 13.5px; font-weight: 600; color: var(--ink); background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; text-shadow: none; transform: none; }
.btn:hover { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; transform: none; }
.btn:active { transform: translateY(1px); box-shadow: none; }
.btn:disabled { opacity: .5; transform: none; box-shadow: none; }
.btn-primary { position: static; overflow: visible; background: var(--accent); border-color: var(--accent); color: #fff; font-weight: 600; }
.btn-primary:hover { background: var(--accent-strong); border-color: var(--accent-strong); color: #fff; }
.btn-primary::after, .btn-primary:disabled::after { display: none !important; content: none !important; }
.btn-primary:active { box-shadow: none; }
.btn-secondary, .btn-light { background: #fff; border-color: var(--line-strong); color: var(--ink); box-shadow: none; }
.btn-secondary:hover, .btn-light:hover { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; }
.btn-ghost { background: transparent; border-color: var(--line-strong); color: var(--muted); box-shadow: none; }
.btn-ghost:hover { background: var(--surface-2); border-color: var(--line-strong); color: var(--ink); box-shadow: none; }
.btn.mini { padding: 6px 10px; font-size: 12px; border-radius: 7px; box-shadow: none; }
.btn-sm { padding: 8px 12px; font-size: 12.5px; }
.btn-lg { padding: 10px 18px; font-size: 14px; }
.btn-xl { padding: 11px 16px; font-size: 14px; font-weight: 600; border-radius: 8px; box-shadow: none; }
.sticker-goose, .sticker-pond, .sticker-sky, .sticker-berry { background: #fff; border-color: var(--line-strong); color: var(--ink); box-shadow: none; }
.sticker-goose:hover, .sticker-pond:hover, .sticker-sky:hover, .sticker-berry:hover { background: var(--surface-2); border-color: #98a2b3; color: var(--ink); box-shadow: none; }
#btn-copy { background: #fff; border-color: var(--line-strong); color: var(--ink); box-shadow: none; }
#btn-copy:hover { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; }
#btn-join-public { width: 100%; font-weight: 500; background: #fff; border-color: var(--line-strong); color: var(--ink); box-shadow: none; }
#btn-join-public:hover { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; }
.btn:focus-visible, .privacy-btn:focus-visible, .avatar-option:focus-visible, .stepper-btn:focus-visible, .icon-btn:focus-visible, .swatch:focus-visible, .size-btn:focus-visible, .tool-btn:focus-visible, .word-choice:focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }

.or-row { margin: 14px 0; font-size: 11.5px; font-weight: 400; color: var(--faint); }
.or-row::before, .or-row::after { border-top: 1px solid var(--line); }
.steps { gap: 10px; padding-top: 14px; border-top: 1px solid var(--line); }
.step { position: static; gap: 10px; }
.step:not(:last-child)::after { display: none !important; content: none !important; }
.step-num, .step:nth-child(2) .step-num, .step:nth-child(3) .step-num { width: 22px; height: 22px; background: var(--surface-2); border: 1px solid var(--line); border-radius: 50%; box-shadow: none; color: var(--muted); font-family: var(--font-ui); font-size: 11px; font-weight: 600; transform: none; }
.step b { margin-bottom: 1px; font-family: var(--font-ui); font-size: 12.5px; font-weight: 600; color: var(--ink); }
.step div span { font-size: 12px; font-weight: 400; color: var(--muted); }

.privacy-row { gap: 10px; }
.privacy-btn { padding: 11px 12px; background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; transform: none; }
.privacy-btn:hover { background: var(--surface-2); border-color: #98a2b3; }
.privacy-text b { font-family: var(--font-ui); font-size: 13px; font-weight: 600; color: var(--ink); }
.privacy-text small { font-size: 11.5px; font-weight: 400; color: var(--muted); }
.privacy-btn::after { width: 10px; height: 10px; background: transparent; border: 1px solid var(--line-strong); box-shadow: none; }
.privacy-btn.active, #privacy-public.active { background: var(--accent-soft); border-color: var(--accent); box-shadow: none; transform: none; }
.privacy-btn.active .privacy-text small, #privacy-public.active .privacy-text small { color: var(--muted); }
.privacy-btn.active::after, #privacy-public.active::after { background: var(--accent); border-color: var(--accent); box-shadow: inset 0 0 0 2px #fff; }
.privacy-pill { padding: 5px 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: 6px; color: var(--muted); font-size: 10.5px; font-weight: 600; letter-spacing: .05em; }
.privacy-pill::before { background: var(--muted); }
.privacy-pill.is-public { background: var(--accent-soft); border-color: #c7d7fe; color: var(--accent-strong); }
.privacy-pill.is-public::before { background: var(--accent); }
.privacy-pill.is-private { color: var(--muted); }

.avatar-grid { gap: 8px; }
.avatar-option { padding: 0; background: transparent; border: 0; border-radius: 10px; box-shadow: none; transform: none; filter: none; }
.avatar-option .avatar-img { border-radius: 10px; }
.avatar-option:hover { background: transparent; border-color: transparent; box-shadow: none; transform: translateY(-1px); filter: none; }
.avatar-option.selected { background: transparent; border-color: transparent; box-shadow: none; transform: none; filter: none; }
.avatar-option.selected::after { top: -3px; right: -3px; width: 18px; height: 18px; font-family: var(--font-ui); font-size: 10px; font-weight: 700; background: var(--accent); border: 2px solid #fff; color: #fff; box-shadow: 0 1px 2px rgba(16, 24, 40, .16); }
.avatar, .chat-avatar { background: transparent; border: 0; box-shadow: none; }

.room-pill { gap: 10px; padding: 10px 14px; background: #fff; border: 1px solid var(--line); border-radius: 10px; box-shadow: none; }
.room-label { font-size: 10px; font-weight: 600; letter-spacing: .06em; color: var(--muted); }
.room-code { font-family: var(--font-mono); font-size: 24px; font-weight: 700; letter-spacing: 5px; color: var(--ink); text-shadow: none; }
.count-pill { padding: 2px 8px; font-family: var(--font-ui); font-size: 11px; font-weight: 600; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); box-shadow: none; }
.lobby-players { gap: 6px; }
.lobby-player { padding: 8px 10px; font-size: 13.5px; font-weight: 500; color: var(--ink); background: #fff; border: 1px solid var(--line); border-radius: 8px; }
.lobby-player.is-host { background: var(--surface-2); border-color: var(--line); box-shadow: none; transform: none; }
.lobby-empty { padding: 16px 12px; font-size: 12px; font-weight: 400; font-style: normal; color: var(--muted); background: transparent; border: 1px dashed var(--line-strong); border-radius: 8px; }
.host-badge { padding: 2px 6px; font-size: 9.5px; font-weight: 600; letter-spacing: .04em; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 4px; }
.you-tag { padding: 1px 4px; font-family: var(--font-ui); font-size: 9px; font-weight: 600; letter-spacing: .03em; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 4px; }

.setting-row { padding: 13px 0; border-bottom: 1px solid var(--line-soft); }
.setting-name { font-family: var(--font-ui); font-size: 13.5px; font-weight: 600; color: var(--ink); }
.setting-desc { font-size: 11.5px; font-weight: 400; color: var(--muted); }
.stepper { gap: 6px; }
.stepper-btn { width: 30px; height: 30px; background: #fff; border: 1px solid var(--line-strong); border-radius: 7px; box-shadow: none; color: var(--ink); font-family: var(--font-ui); }
.stepper-btn:hover:not(:disabled) { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; transform: none; }
.stepper-btn:active:not(:disabled) { box-shadow: none; transform: translateY(1px); }
""",
        """
.stepper-val { min-width: 52px; padding: 6px 8px; font-family: var(--font-ui); font-size: 13px; font-weight: 600; color: var(--ink); background: var(--surface-2); border: 1px solid var(--line); border-radius: 7px; }
.lobby-cta { border-top: 1px solid var(--line); }

.game-top { background: #fff; border-bottom: 1px solid var(--line); }
.round-pill { padding: 5px 10px; font-family: var(--font-ui); font-weight: 500; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 7px; box-shadow: none; transform: none; }
.round-pill b { font-family: var(--font-ui); font-weight: 600; color: var(--ink); }
.word-display { padding: 0; font-family: var(--font-ui); font-size: clamp(20px, 2.4vw, 28px); font-weight: 700; letter-spacing: .06em; color: var(--ink); background: transparent; border: 0; border-radius: 0; box-shadow: none; text-shadow: none; }
.word-display.is-drawer { color: var(--accent-strong); }
.word-sub { font-size: 11.5px; font-weight: 400; font-style: normal; color: var(--muted); }
.timer-ring { background: transparent; border-radius: 50%; box-shadow: none; }
.timer-ring .ring-bg, .ring-bg { stroke: #e4e7ec; }
.ring-fg { stroke: var(--accent); }
.timer-text { font-family: var(--font-ui); font-size: 12px; font-weight: 600; color: var(--ink); }
.timer-ring.low .timer-text { color: var(--red); }
.icon-btn { width: 36px; height: 36px; background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; color: var(--ink); }
.icon-btn:hover { background: var(--surface-2); border-color: #98a2b3; }
.icon-btn.muted { background: var(--surface-2); border-color: var(--line); color: var(--muted); }

.game-players { gap: 4px; }
.gp { gap: 8px; padding: 7px 8px; background: transparent; border: 1px solid transparent; border-radius: 8px; box-shadow: none; transform: none; }
.gp.is-you { background: var(--surface-2); border-color: var(--line); }
.gp.is-drawer { background: var(--accent-soft); border-color: #c7d7fe; box-shadow: none; transform: none; }
.gp.is-guessed { background: var(--green-soft); border-color: var(--green-line); }
.gp-rank { width: 12px; font-family: var(--font-ui); font-size: 11px; font-weight: 500; color: var(--faint); }
.gp-name { font-weight: 500; color: var(--ink); }
.gp-name .you-tag { margin-left: 4px; padding: 1px 5px; font-size: 9px; }
.gp-score { font-family: var(--font-ui); font-weight: 600; color: var(--ink); }
.gp-draw { width: 7px; height: 7px; background: var(--accent); }
.gp-ok { color: var(--green); }

.board-col { gap: 12px; }
.canvas-wrap { padding: 10px; background: #fff; border: 1px solid var(--line); border-radius: 12px; box-shadow: none; }
.canvas-wrap::before, .canvas-wrap::after { display: none !important; content: none !important; }
#draw-canvas { background: #fff; border: 1px solid var(--line); border-radius: 8px; }
.turn-banner { background: rgba(255, 255, 255, .84); border-radius: 8px; }
.turn-banner-card { padding: 16px 22px; background: #fff; border: 1px solid var(--line); border-radius: 10px; box-shadow: 0 8px 24px rgba(16, 24, 40, .12); transform: none; }
.turn-banner-card::before { display: none !important; content: none !important; }
#turn-banner-text { font-family: var(--font-ui); font-size: 18px; font-weight: 600; color: var(--ink); text-shadow: none; }
#turn-banner-text b { font-family: var(--font-ui); font-weight: 700; letter-spacing: .02em; color: var(--accent-strong); }
.turn-banner-sub { margin-top: 4px; font-size: 12px; font-weight: 400; font-style: normal; color: var(--muted); }

.toolbar { padding: 12px; background: #fff; border: 1px solid var(--line); border-radius: 12px; box-shadow: none; }
.tool-group + .tool-group { padding-left: 14px; border-left: 1px solid var(--line); }
.tool-label { font-family: var(--font-ui); font-size: 10.5px; font-weight: 600; letter-spacing: .05em; color: var(--muted); }
.swatch { width: 20px; height: 20px; border: 2px solid #fff; box-shadow: 0 0 0 1px var(--line-strong); }
.swatch:hover { transform: scale(1.08); }
.swatch.selected { outline: 2px solid var(--accent); outline-offset: 2px; box-shadow: 0 0 0 1px #fff; transform: scale(1.05); }
.size-btn { width: 32px; height: 32px; background: #fff; border: 1px solid var(--line-strong); border-radius: 7px; box-shadow: none; }
.size-btn:hover { background: var(--surface-2); border-color: #98a2b3; transform: none; }
.size-btn.selected { background: var(--accent-soft); border-color: var(--accent); box-shadow: none; transform: none; }
.size-dot { background: #344054; }
.tool-btn { padding: 7px 11px; font-family: var(--font-ui); font-size: 12px; font-weight: 500; color: var(--ink); background: #fff; border: 1px solid var(--line-strong); border-radius: 7px; box-shadow: none; }
.tool-btn:hover { background: var(--surface-2); border-color: #98a2b3; box-shadow: none; }
.tool-btn:active { box-shadow: none; transform: translateY(1px); }
.tool-btn.active { background: var(--accent); border-color: var(--accent); color: #fff; box-shadow: none; transform: none; }

.chat-panel { gap: 8px; }
.chat-log { gap: 6px; padding: 10px; background: var(--surface-2); border: 1px solid var(--line); border-radius: 8px; scrollbar-color: #cbd5e1 transparent; }
.chat-log:empty { padding: 18px; }
.chat-log:empty::before { max-width: 170px; font-family: var(--font-ui); font-size: 12px; font-weight: 400; color: var(--faint); }
.chat-sys { font-size: 11px; font-weight: 400; color: var(--faint); }
.chat-guess { gap: 6px; padding: 1px 2px; font-size: 12.5px; font-weight: 400; color: var(--ink); }
.chat-correct { padding: 7px 9px; background: var(--green-soft); border: 1px solid var(--green-line); border-radius: 8px; color: #05603a; }
.chat-correct b { font-weight: 600; color: #05603a; }
.chat-pts { font-family: var(--font-ui); font-weight: 600; color: var(--green); }
.chat-avatar { background: transparent; border: 0; }
.guess-note { padding: 9px 11px; font-family: var(--font-ui); font-weight: 400; text-align: center; color: var(--muted); background: var(--surface-2); border: 1px dashed var(--line-strong); border-radius: 8px; box-shadow: none; }
.guess-input { height: 38px; padding: 8px 10px; font-family: var(--font-ui); font-size: 13px; font-weight: 400; background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; }
.guess-input:focus { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(53, 99, 233, .14); }
.guess-input::placeholder { font-weight: 400; color: var(--faint); }
.guess-form .btn { padding: 8px 12px; font-size: 12.5px; border-radius: 8px; }

.overlay { padding: 16px; background: rgba(16, 24, 40, .45); backdrop-filter: none; -webkit-backdrop-filter: none; }
.modal { padding: 24px; font-family: var(--font-ui); background: #fff; border: 1px solid var(--line); border-radius: 12px; box-shadow: 0 20px 40px -16px rgba(16, 24, 40, .25); animation: fade-up .12s ease; }
.modal-title { font-family: var(--font-ui); font-size: 19px; font-weight: 600; letter-spacing: -.01em; color: var(--ink); text-shadow: none; }
.word-modal .modal-title::after, .results-title::after { display: none !important; content: none !important; }
.word-modal .muted { font-size: 12.5px; font-weight: 400; color: var(--muted); }
.word-choices { gap: 10px; margin: 18px 0 12px; }
.word-choice { gap: 6px; padding: 14px 10px; font-family: var(--font-ui); background: #fff; border: 1px solid var(--line-strong); border-radius: 8px; box-shadow: none; transform: none; }
.word-choice::before { display: none !important; content: none !important; }
.word-choice.diff-1, .word-choice.diff-2, .word-choice.diff-3 { background: #fff; border-color: var(--line-strong); box-shadow: none; }
.word-choice:hover:not(:disabled), .word-choice.diff-1:hover:not(:disabled), .word-choice.diff-2:hover:not(:disabled), .word-choice.diff-3:hover:not(:disabled) { background: var(--surface-2); border-color: var(--accent); box-shadow: none; transform: none; }
.word-choice:active:not(:disabled), .word-choice.diff-1:active:not(:disabled), .word-choice.diff-2:active:not(:disabled), .word-choice.diff-3:active:not(:disabled) { box-shadow: none; transform: translateY(1px); }
.word-choice.picked { outline: 2px solid var(--accent); outline-offset: 1px; transform: none; }
.wc-word { font-family: var(--font-ui); font-size: 16px; font-weight: 600; line-height: 1.25; color: var(--ink); }
.wc-diff { display: inline-flex; align-self: center; padding: 1px 6px; font-family: var(--font-ui); font-size: 9.5px; font-weight: 600; letter-spacing: .06em; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 4px; }
.choose-count { font-size: 12px; font-weight: 400; font-style: normal; color: var(--muted); }

.results-title { margin-bottom: 14px; font-family: var(--font-ui); font-size: 22px; font-weight: 600; letter-spacing: -.01em; color: var(--ink); text-shadow: none; }
.results-podium { gap: 12px; margin: 8px 0 18px; }
.podium-medal { display: inline-block; padding: 0; font-family: var(--font-ui); font-size: 10.5px; font-weight: 600; letter-spacing: .02em; color: var(--muted); background: transparent; border: 0; border-radius: 0; }
.place-1 .podium-medal { color: var(--accent-strong); background: transparent; border: 0; }
.place-1 .podium-medal::before { display: none !important; content: none !important; }
.podium-name { font-weight: 500; color: var(--ink); }
.podium-score { padding: 1px 7px; font-family: var(--font-ui); font-size: 11.5px; font-weight: 500; color: var(--muted); background: var(--surface-2); border: 1px solid var(--line); border-radius: 5px; }
.podium-block { margin-top: 6px; font-family: var(--font-ui); font-size: 16px; font-weight: 600; color: var(--ink); background: var(--surface-2); border: 1px solid var(--line); border-radius: 6px; box-shadow: none; }
.place-1 .podium-block { background: #eef4ff; border-color: #c7d7fe; color: var(--accent-strong); box-shadow: none; }
.place-2 .podium-block { background: #f2f4f7; border-color: #e4e7ec; color: #344054; box-shadow: none; }
.place-3 .podium-block { background: #f9fafb; border-color: #e4e7ec; color: #475467; box-shadow: none; }
.results-list { gap: 6px; }
.result-row { padding: 7px 10px; font-size: 13px; font-weight: 500; background: #fff; border: 1px solid var(--line); border-radius: 8px; }
.rr-rank { display: inline; width: 22px; height: auto; flex: none; font-family: var(--font-ui); font-size: 11px; font-weight: 500; color: var(--muted); background: transparent; border: 0; border-radius: 0; }
.rr-name { font-weight: 500; color: var(--ink); }
.rr-score { font-family: var(--font-ui); font-weight: 600; color: var(--ink); }
.disconnect-modal { text-align: center; }
.disconnect-modal code { border-radius: 5px; color: var(--ink); background: var(--surface-2); border-color: var(--line); }

.footer { padding-top: 14px; font-size: 11.5px; font-weight: 400; color: var(--muted); border-top: 1px solid var(--line); }
.footer b { font-family: var(--font-ui); font-weight: 600; color: var(--muted); }
.footer-links { padding: 0; color: var(--muted); background: transparent; border: 0; border-radius: 0; }
.toast { padding: 10px 14px; font-family: var(--font-ui); font-size: 12.5px; font-weight: 500; color: #fff; background: #1f2937; border: 1px solid #1f2937; border-radius: 8px; box-shadow: 0 8px 24px rgba(16, 24, 40, .2); }

@media (max-width: 900px) {
  .home-inner, .lobby-inner { padding-left: 16px; padding-right: 16px; }
  .home-inner { padding-top: 20px; padding-bottom: 16px; gap: 18px; }
  .lobby-inner { padding-top: 20px; padding-bottom: 32px; }
  .tool-group + .tool-group { padding-left: 0; border-left: 0; }
}
@media (max-width: 560px) {
  .home-inner { padding: 16px 12px 14px; gap: 16px; }
  .lobby-inner { padding: 16px 12px 28px; gap: 14px; }
  .home-topbar, .lobby-top { padding-bottom: 12px; }
  .brand-goose { width: 34px; height: 34px; }
  .brand-text h1 { font-size: 19px; }
  .brand-text p { font-size: 11px; }
  .brand-small .brand-goose { width: 30px; height: 30px; }
  .brand-small .brand-text h1 { font-size: 17px; }
  #app .home-card, #app .join-card, .modal { padding: 16px; border-radius: 10px; }
  #app .players-panel, #app .chat-panel { padding: 12px; border-radius: 10px; }
  #app .home-card .card-title, #app .lobby-grid .card-title { font-size: 17px; }
  .avatar-grid { gap: 6px; }
  .avatar-option, .avatar-option .avatar-img { border-radius: 9px; }
  .avatar-option.selected::after { top: -3px; right: -3px; width: 17px; height: 17px; font-size: 9px; }
  .join-row { gap: 6px; }
  .code-input { font-size: 18px; letter-spacing: 4px; padding-left: 10px; }
  .join-row .btn { min-width: 76px; padding: 9px 11px; }
  .privacy-row { gap: 8px; }
  .privacy-btn { padding: 10px; border-radius: 8px; }
  .room-pill { width: 100%; gap: 8px; justify-content: center; padding: 10px 12px; border-radius: 9px; }
  .room-code { font-size: 22px; letter-spacing: 4px; }
  .game-top { gap: 8px; padding: 10px 12px; }
  .game-layout { gap: 10px; padding: 12px 12px 20px; }
  .gp { gap: 7px; padding: 8px 9px; }
  .gp-name .you-tag { padding: 1px 5px; font-size: 9px; }
  .word-display { padding: 0; font-size: clamp(20px, 6vw, 26px); border-radius: 0; }
  .canvas-wrap { padding: 8px; border-radius: 10px; box-shadow: none; }
  .toolbar { padding: 10px; border-radius: 10px; box-shadow: none; }
  .modal-title { font-size: 18px; }
  .results-title { font-size: 20px; }
  .word-choices { gap: 8px; }
  .word-choice { padding: 12px 6px; border-radius: 8px; }
  .wc-word { font-size: 14px; }
  .results-podium { gap: 8px; }
  .podium-spot { max-width: 120px; }
  .podium-medal { padding: 0; }
  .footer { justify-content: center; text-align: center; }
}

:root {
  --bg: #faf6e8;
  --surface: #ffffff;
  --surface-2: #f8f4e8;
  --ink: #3a3427;
  --muted: #776f5e;
  --faint: #a79f8e;
  --line: #e8dfca;
  --line-soft: #f4eee0;
  --line-strong: #d7cdb7;
  --accent: #e3b32d;
  --accent-strong: #8a6207;
  --accent-soft: #fff4cb;
  --pink: #e3b32d;
  --pink-deep: #b78717;
  --lavender: #f9ecb8;
  --lavender-soft: #fff9df;
  --mint: #c99712;
  --mint-soft: #fff3c4;
  --sky: #d9a61a;
  --sky-soft: #fff3c4;
  --butter: #f6dc7a;
  --butter-soft: #fff8dc;
  --green: #8a6207;
  --green-soft: #fff4cb;
  --green-line: #e3d4ab;
  --blue: #d9a61a;
  --blue-soft: #fff3c4;
  --red: #c0442f;
}
body { background-color: var(--bg); background-image: none; }
.topbar { border-bottom-color: var(--line); }
.brand-goose { background: transparent; border-color: transparent; }
.brand-goose path:first-child { fill: #fffefa; stroke: #4a3a17; }
.brand-goose path:nth-of-type(2) { fill: #ecc044; stroke: #4a3a17; }
.brand-goose path:nth-of-type(3) { stroke: #b78717; }
.brand-goose circle { fill: #4a3a17; }
.brand-dot { color: #d9a61a; }

#app .card, #app .players-panel, #app .chat-panel, #app .toolbar, #app .join-card { box-shadow: none; }
.field-label { color: #5d5140; }
.text-input:focus, .guess-input:focus { border-color: var(--accent); box-shadow: 0 0 0 3px rgba(227, 179, 45, .22); }
.code-input { background: #fff; }
#btn-create { margin-top: 12px; }
.btn-primary { background: #f2c84a; border-color: #dcae25; color: #3f3108; }
.btn-primary:hover { background: #e8b92d; border-color: #c99712; color: #3a2c06; }
.tool-btn.active { background: #f3cb55; border-color: #dcae25; color: #483608; }

#btn-copy { background: #fff; border-color: var(--line-strong); color: var(--ink); }
#btn-copy:hover { background: var(--surface-2); border-color: var(--line-strong); }
.privacy-pill, .privacy-pill.is-private, .privacy-pill.is-public { background: #fff; border-color: var(--line); color: var(--muted); }
.privacy-pill::before, .privacy-pill.is-private::before, .privacy-pill.is-public::before { display: none; }
.avatar-option.selected::after { background: #f0c13d; border-color: #fff; color: #4a3706; box-shadow: 0 1px 2px rgba(92, 72, 24, .2); }

.room-pill { background: #fff; border-color: var(--line); box-shadow: none; }
.room-code { color: var(--ink); }
.lobby-player.is-host { background: #fff; border-color: var(--line); }
.host-badge { background: transparent; border-color: var(--line); color: var(--muted); }
.you-tag { background: #fff4cc; border-color: #e6cf8b; color: #624b0d; }

.game-top { background: #fff; border-bottom-color: var(--line); }
.timer-ring .ring-bg, .ring-bg { stroke: var(--line); }
.word-display.is-drawer { color: var(--accent-strong); }
.gp.is-drawer { background: #fff6d8; border-color: #ecd48c; }
.gp.is-drawer .you-tag { background: #fff; border-color: var(--line); }
.gp-draw { background: var(--accent); }
.gp-ok { color: var(--green); }
.wc-diff { background: transparent; border-color: var(--line); color: var(--muted); }
.chat-correct { background: var(--green-soft); border-color: var(--green-line); color: #6b500d; }
.chat-correct b { color: #5d4307; }
.chat-pts { color: #8a6207; }
.overlay { background: rgba(42, 37, 26, .42); }
.modal { box-shadow: 0 12px 30px -18px rgba(42, 34, 14, .28); }
.place-1 .podium-medal { color: var(--muted); }
.place-1 .podium-block { background: #fff2c2; border-color: #e8d08c; color: #5d4508; }
.place-2 .podium-block, .place-3 .podium-block { background: #fff; border-color: var(--line); color: var(--muted); }
.toast { background: #3a3427; border-color: #3a3427; }
`;
  const __host = this;
  try {
    const style = document.createElement('style');
    style.id = 'gd-style';
    style.textContent = STYLE_CSS;
    document.head.appendChild(style);
    const icon = document.createElement('link');
    icon.rel = 'icon';
    icon.type = 'image/svg+xml';
    icon.href = '/favicon.svg';
    document.head.appendChild(icon);
  } catch {}

  const $ = (id) => document.getElementById(id);

  const AVATARS = Array.from({ length: 25 }, (_, i) => 'goose_' + String(i + 1).padStart(2, '0'))
    .filter((id) => !['goose_01', 'goose_04', 'goose_13', 'goose_14', 'goose_17', 'goose_19', 'goose_21'].includes(id));
  const PALETTE = [
    '#1f2937', '#6b7280', '#ef4444', '#f97316', '#eab308', '#84cc16',
    '#22c55e', '#14b8a6', '#06b6d4', '#3b82f6', '#6366f1', '#8b5cf6',
    '#d946ef', '#ec4899', '#f43f5e', '#92400e'
  ];
  const SIZES = [4, 10, 20];
  const ROUNDS = [2, 3, 4, 5];
  const TIMES = [60, 80, 100, 120];
  const RING_C = 2 * Math.PI * 18;

  let sessionWanted = false;
  let room = null;
  let inRoom = false;
  let prevPhase = null;
  let lastTurnKey = null;
  let prevLeft = null;
  let choicesKey = null;
  let resultsKey = null;
  let selectedAvatar = AVATARS[0];
  let roomIsPublic = false;
  let confettiRAF = null;
  let confettiPieces = [];
  let confettiEnd = 0;

  function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, (ch) => ({
      '&': '&amp;',
      '<': '&lt;',
      '>': '&gt;',
      '"': '&quot;',
      "'": '&#39;'
    }[ch]));
  }

  function avatarSrc(avatar) {
    const id = AVATARS.includes(avatar) ? avatar : AVATARS[0];
    return '/avatars/' + id + '.png';
  }

  function send(obj) {
    try {
      __host.$server.handle(JSON.stringify(obj));
    } catch {}
  }

  function toast(message) {
    const wrap = $('toast-wrap');
    const el = document.createElement('div');
    el.className = 'toast';
    el.textContent = message;
    wrap.appendChild(el);
    setTimeout(() => {
      el.classList.add('out');
      setTimeout(() => el.remove(), 280);
    }, 3200);
    while (wrap.children.length > 4) wrap.removeChild(wrap.firstChild);
  }

  function showScreen(name) {
    ['home', 'lobby', 'game'].forEach((n) => {
      $('screen-' + n).classList.toggle('hidden', n !== name);
    });
  }

  function showOverlay(id) {
    $(id).classList.remove('hidden');
  }

  function hideOverlay(id) {
    $(id).classList.add('hidden');
  }

  function setHomeBusy(busy) {
    $('btn-create').disabled = busy;
    $('btn-join').disabled = busy;
    $('btn-join-public').disabled = busy;
    ['privacy-private', 'privacy-public'].forEach((id) => {
      $(id).disabled = busy;
    });
    $('screen-home').classList.toggle('is-busy', busy);
  }

  function updatePrivacyUI() {
    $('privacy-private').classList.toggle('active', !roomIsPublic);
    $('privacy-public').classList.toggle('active', roomIsPublic);
    $('privacy-private').setAttribute('aria-pressed', String(!roomIsPublic));
    $('privacy-public').setAttribute('aria-pressed', String(roomIsPublic));
    $('btn-create').textContent = roomIsPublic ? 'Create public room' : 'Create private room';
  }

  const board = new CanvasBoard($('draw-canvas'));
  board.setColor(PALETTE[0]);
  board.setSize(10);
  board.onSeg = (seg) => send({ t: 'seg', ...seg });
  board.onUndo = (sid) => send({ t: 'undo', sid });
  board.onClear = () => send({ t: 'clear' });

  function loadPrefs() {
    let savedName = '';
    let savedAvatar = null;
    try {
      savedName = localStorage.getItem('gd-name') || '';
      savedAvatar = localStorage.getItem('gd-avatar');
    } catch {}
    $('name-input').value = savedName;
    if (savedAvatar && AVATARS.includes(savedAvatar)) {
      selectedAvatar = savedAvatar;
    } else {
      selectedAvatar = AVATARS[Math.floor(Math.random() * AVATARS.length)];
    }
    try {
      const code = (new URLSearchParams(location.search).get('room') || '')
        .toUpperCase()
        .replace(/[^A-Z0-9]/g, '')
        .slice(0, 4);
      if (code) $('code-input').value = code;
    } catch {}
  }

  function savePrefs(name) {
    try {
      localStorage.setItem('gd-name', name);
      localStorage.setItem('gd-avatar', selectedAvatar);
    } catch {}
  }

  function buildAvatarGrid() {
    const grid = $('avatar-grid');
    grid.innerHTML = '';
    AVATARS.forEach((avatar) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'avatar-option';
      btn.dataset.avatar = avatar;
      const number = Number(avatar.slice('goose_'.length));
      btn.title = 'Goose ' + number;
      btn.setAttribute('aria-label', 'Goose avatar ' + number);
      const img = document.createElement('img');
      img.className = 'avatar-img';
      img.src = avatarSrc(avatar);
      img.alt = '';
      img.draggable = false;
      btn.appendChild(img);
      btn.addEventListener('click', () => selectAvatar(avatar));
      grid.appendChild(btn);
    });
    selectAvatar(selectedAvatar);
  }

  function selectAvatar(avatar) {
    selectedAvatar = avatar;
    [...$('avatar-grid').children].forEach((b) => {
      const on = b.dataset.avatar === avatar;
      b.classList.toggle('selected', on);
      b.setAttribute('aria-pressed', on ? 'true' : 'false');
    });
  }

  function buildToolbar() {
    const palette = $('palette');
    palette.innerHTML = '';
    PALETTE.forEach((color, i) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'swatch' + (i === 0 ? ' selected' : '');
      btn.style.background = color;
      btn.title = color;
      btn.setAttribute('aria-label', 'Color ' + color);
      btn.addEventListener('click', () => {
        board.setColor(color);
        palette.querySelectorAll('.swatch').forEach((s) => s.classList.remove('selected'));
        btn.classList.add('selected');
        $('btn-eraser').classList.remove('active');
      });
      palette.appendChild(btn);
    });

    const sizes = $('sizes');
    sizes.innerHTML = '';
    SIZES.forEach((size, i) => {
      const btn = document.createElement('button');
      btn.type = 'button';
      btn.className = 'size-btn' + (size === 10 ? ' selected' : '');
      btn.title = 'Brush ' + size;
      btn.setAttribute('aria-label', 'Brush size ' + size);
      const dot = document.createElement('span');
      dot.className = 'size-dot';
      const px = size === 4 ? 6 : size === 10 ? 11 : 17;
      dot.style.width = px + 'px';
      dot.style.height = px + 'px';
      btn.appendChild(dot);
      btn.addEventListener('click', () => {
        board.setSize(size);
        sizes.querySelectorAll('.size-btn').forEach((b) => b.classList.remove('selected'));
        btn.classList.add('selected');
        $('btn-eraser').classList.remove('active');
        board.setEraser(false);
      });
      sizes.appendChild(btn);
    });
  }

  function initEvents() {
    $('btn-create').addEventListener('click', () => {
      Sound.unlock();
      startConnect('create');
    });
    $('btn-join').addEventListener('click', () => {
      Sound.unlock();
      startConnect('join');
    });
    $('btn-join-public').addEventListener('click', () => {
      Sound.unlock();
      startConnect('public');
    });
    ['privacy-private', 'privacy-public'].forEach((id) => {
      $(id).addEventListener('click', () => {
        if ($(id).disabled) return;
        roomIsPublic = $(id).dataset.privacy === 'public';
        updatePrivacyUI();
      });
    });
    const mascot = $('mascot');
    let mascotTimer = null;
    let bubbleTimer = null;
    mascot.addEventListener('click', () => {
      Sound.unlock();
      Sound.play('pop');
      mascot.classList.remove('honk');
      void mascot.offsetWidth;
      mascot.classList.add('honk');
      clearTimeout(mascotTimer);
      mascotTimer = setTimeout(() => mascot.classList.remove('honk'), 480);
      const lines = ['Honk!', 'Honk honk!', 'Hooonk!', 'Honk if you love doodling!', 'Beep honk!', 'Honk! Your turn to draw.'];
      const bubble = $('mascot-bubble');
      bubble.textContent = lines[Math.floor(Math.random() * lines.length)];
      bubble.classList.add('show');
      clearTimeout(bubbleTimer);
      bubbleTimer = setTimeout(() => bubble.classList.remove('show'), 1700);
    });
    $('name-input').addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        startConnect('create');
      }
    });
    $('code-input').addEventListener('keydown', (e) => {
      if (e.key === 'Enter') {
        e.preventDefault();
        startConnect('join');
      }
    });
    $('code-input').addEventListener('input', () => {
      $('code-input').value = $('code-input').value.toUpperCase().replace(/[^A-Z0-9]/g, '');
    });
    $('btn-leave-lobby').addEventListener('click', leaveRoom);
    $('btn-leave-game').addEventListener('click', leaveRoom);
    $('btn-reload').addEventListener('click', () => {
      location.href = location.pathname;
    });

    $('btn-copy').addEventListener('click', async () => {
      if (!room) return;
      const url = location.origin + location.pathname + '?room=' + room.code;
      try {
        await navigator.clipboard.writeText(url);
        toast('Invite link copied');
      } catch {
        toast('Invite link: ' + url);
      }
    });

    document.querySelectorAll('.stepper-btn').forEach((btn) => {
      btn.addEventListener('click', () => {
        if (!room || room.phase !== 'lobby' || room.youId !== room.hostId) return;
        const kind = btn.dataset.setting;
        const delta = Number(btn.dataset.delta);
        const next = { rounds: room.settings.rounds, drawTime: room.settings.drawTime };
        if (kind === 'rounds') {
          const idx = ROUNDS.indexOf(room.settings.rounds);
          const ni = Math.max(0, Math.min(ROUNDS.length - 1, (idx < 0 ? 1 : idx) + delta));
          next.rounds = ROUNDS[ni];
        } else {
          const idx = TIMES.indexOf(room.settings.drawTime);
          const ni = Math.max(0, Math.min(TIMES.length - 1, (idx < 0 ? 1 : idx) + delta));
          next.drawTime = TIMES[ni];
        }
        send({ t: 'settings', ...next });
      });
    });

    $('btn-start').addEventListener('click', () => send({ t: 'start' }));

    $('btn-mute').addEventListener('click', () => {
      Sound.unlock();
      Sound.toggle();
      updateMuteIcon();
    });
    updateMuteIcon();

    $('btn-eraser').addEventListener('click', () => {
      const btn = $('btn-eraser');
      const turnOn = !btn.classList.contains('active');
      btn.classList.toggle('active', turnOn);
      board.setEraser(turnOn);
    });
    $('btn-undo').addEventListener('click', () => board.undo());
    $('btn-clear').addEventListener('click', () => board.clearAll());

    $('guess-form').addEventListener('submit', (e) => {
      e.preventDefault();
      const input = $('guess-input');
      const text = input.value.trim();
      if (!text || !room || room.phase !== 'drawing') return;
      send({ t: 'guess', text });
      input.value = '';
    });
  }

  function updateMuteIcon() {
    const muted = Sound.isMuted();
    $('mute-icon').innerHTML = muted
      ? '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 9v6h4l5 4V5L8 9H4Z" fill="currentColor"/><path d="m17 9 5 6m0-6-5 6" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>'
      : '<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M4 9v6h4l5 4V5L8 9H4Z" fill="currentColor"/><path d="M16 8.5a5 5 0 0 1 0 7M18.5 6a8.5 8.5 0 0 1 0 12" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round"/></svg>';
    $('btn-mute').classList.toggle('muted', muted);
  }

  function startConnect(kind) {
    const name = $('name-input').value.trim().slice(0, 16);
    if (!name) {
      toast('Please enter a nickname first.');
      $('name-input').focus();
      return;
    }
    let code = '';
    if (kind === 'join') {
      code = $('code-input').value.trim().toUpperCase();
      if (code.length !== 4) {
        toast('Enter the 4-letter room code.');
        $('code-input').focus();
        return;
      }
    }
    if (!location.host) {
      toast('Start the server first with: node server.js, then open http://localhost:3000');
      return;
    }
    savePrefs(name);
    setHomeBusy(true);
    let payload;
    if (kind === 'create') {
      payload = { t: 'create', name, avatar: selectedAvatar, isPublic: roomIsPublic };
    } else if (kind === 'public') {
      payload = { t: 'public', name, avatar: selectedAvatar };
    } else {
      payload = { t: 'join', code, name, avatar: selectedAvatar };
    }
    sessionWanted = true;
    connect(payload);
  }

  function connect(payload) {
    send(payload);
  }

  function handleMessage(msg) {

    switch (msg.t) {
      case 'state':
        onState(msg.state);
        break;
      case 'chat':
        addChat(msg.entry);
        break;
      case 'chatReset':
        $('chat-log').innerHTML = '';
        break;
      case 'seg':
        board.applyRemoteSeg({
          sid: msg.sid,
          x1: msg.x1,
          y1: msg.y1,
          x2: msg.x2,
          y2: msg.y2,
          color: msg.color,
          size: msg.size
        });
        break;
      case 'undo':
        board.applyRemoteUndo(msg.sid);
        break;
      case 'clear':
        board.applyRemoteClear();
        break;
      case 'error':
        if (!inRoom) sessionWanted = false;
        toast(msg.message);
        setHomeBusy(false);
        break;
      default:
        break;
    }
  }

  function leaveRoom() {
    sessionWanted = false;
    send({ t: 'leave' });
    resetToHome();
  }

  function resetToHome() {
    sessionWanted = false;
    inRoom = false;
    room = null;
    prevPhase = null;
    lastTurnKey = null;
    prevLeft = null;
    choicesKey = null;
    resultsKey = null;
    hideOverlay('overlay-word');
    hideOverlay('overlay-results');
    hideOverlay('overlay-disconnect');
    stopConfetti();
    $('turn-banner').classList.add('hidden');
    board.setEnabled(false);
    board.clearLocal();
    $('chat-log').innerHTML = '';
    $('guess-form').classList.add('hidden');
    $('guess-note').classList.add('hidden');
    $('guess-input').value = '';
    $('word-choices').innerHTML = '';
    showScreen('home');
    setHomeBusy(false);
    try {
      history.replaceState(null, '', location.pathname);
    } catch {}
  }

  function onState(st) {
    if (!sessionWanted) return;
    const firstJoin = !inRoom;
    inRoom = true;
    room = st;
    setHomeBusy(false);
    if (firstJoin) {
      try {
        history.replaceState(null, '', location.pathname + '?room=' + st.code);
      } catch {}
    }
    hideOverlay('overlay-disconnect');
    const prev = prevPhase;
    if (st.phase === 'lobby') {
      showScreen('lobby');
      hideOverlay('overlay-word');
      hideOverlay('overlay-results');
      stopConfetti();
      $('turn-banner').classList.add('hidden');
      board.setEnabled(false);
      choicesKey = null;
      resultsKey = null;
      lastTurnKey = null;
      prevLeft = null;
      renderLobby(st);
      prevPhase = 'lobby';
      return;
    }
    showScreen('game');
    renderGame(st, prev);
    prevPhase = st.phase;
  }

  function renderLobby(st) {
    $('lobby-code').textContent = st.code;
    const isHost = st.youId === st.hostId;
    const isPublic = Boolean(st.isPublic);
    const badge = $('lobby-privacy');
    badge.textContent = isPublic ? 'public room' : 'private room';
    badge.className = 'privacy-pill ' + (isPublic ? 'is-public' : 'is-private');
    $('lobby-share-hint').textContent = isPublic
      ? 'Anyone can join this room from the home page or with the code above.'
      : 'Share the code with friends so they can join.';
    $('lobby-count').textContent = st.players.length + '/10';
    const list = st.players
      .map(
        (p) => `<div class="lobby-player ${p.isHost ? 'is-host' : ''}">
          <span class="avatar avatar-md" style="--c:${p.color}"><img class="avatar-img" src="${avatarSrc(p.avatar)}" alt="" draggable="false"></span>
          <span class="lp-name">${esc(p.name)}${p.id === st.youId ? ' <em class="you-tag">you</em>' : ''}</span>
          ${p.isHost ? '<span class="host-badge">Host</span>' : ''}
        </div>`
      )
      .join('');
    $('lobby-players').innerHTML =
      list + (st.players.length < 10 ? '<div class="lobby-empty">Waiting for more players...</div>' : '');
    $('rounds-val').textContent = st.settings.rounds;
    $('time-val').textContent = st.settings.drawTime + 's';
    document.querySelectorAll('.stepper-btn').forEach((b) => {
      b.disabled = !isHost;
    });
    $('btn-start').classList.toggle('hidden', !isHost);
    $('lobby-wait').classList.toggle('hidden', isHost);
    $('lobby-need').classList.toggle('hidden', !isHost || st.players.length >= 2);
    $('btn-start').disabled = st.players.length < 2;
  }

  function renderGame(st, prev) {
    const you = st.youId;
    const iAmDrawer = st.drawerId === you;
    const players = st.players;
    const drawer = players.find((p) => p.id === st.drawerId);
    const activeTurn =
      st.phase === 'choosing' || st.phase === 'drawing' || st.phase === 'turnEnd';

    $('round-now').textContent = st.round;
    $('round-total').textContent = st.totalRounds;

    const wd = $('word-display');
    const wsub = $('word-sub');
    wd.classList.remove('is-mask', 'is-drawer');
    let display = '';
    let sub = '';
    if (st.phase === 'choosing') {
      if (iAmDrawer) {
        display = 'Your turn';
        sub = 'Pick a word to draw';
        wd.classList.add('is-drawer');
      } else {
        display = (drawer ? drawer.name : 'Someone') + ' is picking a word';
        sub = 'Get ready to guess';
      }
    } else if (st.phase === 'drawing') {
      if (iAmDrawer) {
        display = st.wordDisplay;
        sub = 'You are drawing';
        wd.classList.add('is-drawer');
      } else {
        display = st.wordDisplay;
        sub = 'Guess what ' + (drawer ? drawer.name : 'they') + ' is drawing';
        wd.classList.add('is-mask');
      }
    } else if (st.phase === 'turnEnd') {
      display = 'Turn over';
      sub = '';
    } else if (st.phase === 'gameEnd') {
      display = 'Game over';
      sub = '';
    }
    wd.textContent = display;
    wsub.textContent = sub;

    const ring = $('timer-ring');
    const arc = $('timer-arc');
    const ttext = $('timer-text');
    const totalTime = st.turn.totalTime || 0;
    const left = st.turn.timeLeft || 0;
    const frac = totalTime > 0 ? Math.max(0, Math.min(1, left / totalTime)) : 0;
    arc.style.strokeDasharray = String(RING_C);
    arc.style.strokeDashoffset = String(RING_C * (1 - frac));
    ttext.textContent =
      st.phase === 'choosing' || st.phase === 'drawing' || st.phase === 'turnEnd'
        ? String(left)
        : '-';
    ring.classList.toggle('low', st.phase === 'drawing' && left <= 10);
    ring.classList.toggle('idle', st.phase === 'gameEnd');

    const sorted = [...players].sort((a, b) => b.score - a.score || a.name.localeCompare(b.name));
    $('game-players').innerHTML = sorted
      .map((p, i) => {
        const cls = ['gp'];
        if (activeTurn && p.id === st.drawerId) cls.push('is-drawer');
        if (p.guessed && (st.phase === 'drawing' || st.phase === 'turnEnd')) cls.push('is-guessed');
        if (p.id === you) cls.push('is-you');
        const drawIcon = activeTurn && p.id === st.drawerId ? '<span class="gp-draw" title="Drawing"></span>' : '';
        const okIcon =
          p.guessed && (st.phase === 'drawing' || st.phase === 'turnEnd')
            ? '<span class="gp-ok" title="Guessed it">✓</span>'
            : '';
        return `<li class="${cls.join(' ')}">
          <span class="gp-rank">${i + 1}</span>
          <span class="avatar avatar-sm" style="--c:${p.color}"><img class="avatar-img" src="${avatarSrc(p.avatar)}" alt="" draggable="false"></span>
          <span class="gp-name">${esc(p.name)}${p.id === you ? ' <em class="you-tag">you</em>' : ''}</span>
          <span class="gp-icons">${drawIcon}${okIcon}</span>
          <span class="gp-score">${p.score}</span>
        </li>`;
      })
      .join('');

    const canDraw = st.phase === 'drawing' && iAmDrawer;
    board.setEnabled(canDraw);
    $('toolbar').classList.toggle('hidden', !canDraw);

    const banner = $('turn-banner');
    if (st.phase === 'turnEnd') {
      banner.classList.remove('hidden');
      const bt = $('turn-banner-text');
      if (st.wordDisplay) {
        bt.innerHTML = `${iAmDrawer ? 'Your word was' : 'The word was'} <b>${esc(st.wordDisplay)}</b>`;
      } else {
        bt.textContent = 'Turn over!';
      }
      const reasons = {
        timeUp: "Time's up!",
        allGuessed: 'Everyone guessed it!',
        drawerLeft: 'The drawer left the game.'
      };
      $('turn-banner-sub').textContent =
        (reasons[st.turn.reason] || '') + (st.phase === 'turnEnd' ? ' Next turn loading...' : '');
    } else {
      banner.classList.add('hidden');
    }

    const form = $('guess-form');
    const note = $('guess-note');
    const me = players.find((p) => p.id === you);
    let canGuess = false;
    let noteText = '';
    if (st.phase === 'drawing') {
      if (iAmDrawer) {
        noteText = "You're drawing this turn.";
      } else if (me && me.guessed) {
        noteText = 'You guessed it! Waiting for the next turn.';
      } else {
        canGuess = true;
      }
    } else if (st.phase === 'choosing') {
      noteText = 'Waiting for a word to be picked...';
    } else if (st.phase === 'turnEnd') {
      noteText = 'Next turn coming up...';
    }
    form.classList.toggle('hidden', !canGuess);
    note.classList.toggle('hidden', canGuess);
    if (!canGuess) note.textContent = noteText || '';
    if (canGuess) {
      $('guess-input').placeholder = `Guess ${drawer ? drawer.name + "'s" : 'the'} word...`;
    }

    handleWordChoices(st, iAmDrawer);
    handleResults(st, prev);
    handleTransitions(st, prev);
  }

  function handleWordChoices(st, iAmDrawer) {
    if (st.phase === 'choosing' && iAmDrawer) {
      showOverlay('overlay-word');
      const key = st.gameId + ':' + st.turnIndex;
      if (choicesKey !== key) {
        choicesKey = key;
        const wrap = $('word-choices');
        wrap.innerHTML = '';
        (st.wordChoices || []).forEach((c) => {
          const btn = document.createElement('button');
          btn.type = 'button';
          btn.className = 'word-choice diff-' + c.diff;
          const label = c.diff === 1 ? 'easy' : c.diff === 2 ? 'medium' : 'hard';
          btn.innerHTML = `<span class="wc-word">${esc(c.word)}</span><span class="wc-diff">${label}</span>`;
          btn.addEventListener('click', () => {
            if (!room || room.phase !== 'choosing' || room.youId !== room.drawerId) return;
            send({ t: 'pick', word: c.word });
            wrap.querySelectorAll('button').forEach((b) => {
              b.disabled = true;
            });
            btn.classList.add('picked');
          });
          wrap.appendChild(btn);
        });
      }
      $('choose-count').textContent = `Auto-picking in ${st.turn.timeLeft}s...`;
    } else {
      hideOverlay('overlay-word');
      choicesKey = null;
      if ($('word-choices').children.length) $('word-choices').innerHTML = '';
    }
  }

  function handleResults(st, prev) {
    if (st.phase === 'gameEnd' && st.results) {
      showOverlay('overlay-results');
      const key = st.gameId + '-' + st.results.map((r) => r.id + r.score).join(',');
      if (resultsKey !== key) {
        resultsKey = key;
        renderResults(st);
      }
    } else {
      hideOverlay('overlay-results');
      resultsKey = null;
      if (prev === 'gameEnd' || st.phase === 'lobby') stopConfetti();
    }
  }

  function renderResults(st) {
    const results = st.results;
    const podium = $('results-podium');
    const slots = [2, 1, 3]
      .filter((rank) => results[rank - 1])
      .map((rank) => results[rank - 1]);
    podium.innerHTML = slots
      .map((r) => {
        const placeLabel = r.rank === 1 ? '1st' : r.rank === 2 ? '2nd' : '3rd';
        return `<div class="podium-spot place-${r.rank}">
          <div class="podium-medal">${placeLabel}</div>
          <div class="avatar avatar-lg" style="--c:${r.color}"><img class="avatar-img" src="${avatarSrc(r.avatar)}" alt="" draggable="false"></div>
          <div class="podium-name">${esc(r.name)}${r.id === st.youId ? ' <em class="you-tag">you</em>' : ''}</div>
          <div class="podium-score">${r.score} pts</div>
          <div class="podium-block">${r.rank}</div>
        </div>`;
      })
      .join('');
    const rest = results.slice(3);
    $('results-list').innerHTML = rest.length
      ? rest
          .map(
            (r) => `<div class="result-row">
              <span class="rr-rank">#${r.rank}</span>
              <span class="avatar avatar-sm" style="--c:${r.color}"><img class="avatar-img" src="${avatarSrc(r.avatar)}" alt="" draggable="false"></span>
              <span class="rr-name">${esc(r.name)}${r.id === st.youId ? ' <em class="you-tag">you</em>' : ''}</span>
              <span class="rr-score">${r.score} pts</span>
            </div>`
          )
          .join('')
      : '';
    const isHost = st.youId === st.hostId;
    $('results-wait').classList.toggle('hidden', isHost);
    const actions = $('results-actions');
    actions.innerHTML = '';
    if (isHost) {
      const again = document.createElement('button');
      again.type = 'button';
      again.className = 'btn btn-primary btn-lg';
      again.textContent = 'Play again';
      again.addEventListener('click', () => send({ t: 'again' }));
      const lobbyBtn = document.createElement('button');
      lobbyBtn.type = 'button';
      lobbyBtn.className = 'btn btn-light btn-lg';
      lobbyBtn.textContent = 'Back to lobby';
      lobbyBtn.addEventListener('click', () => send({ t: 'lobby' }));
      actions.append(again, lobbyBtn);
    }
  }

  function handleTransitions(st, prev) {
    const tk = st.gameId + ':' + st.turnIndex;
    if (st.phase === 'choosing' && lastTurnKey !== tk) {
      lastTurnKey = tk;
      board.clearLocal();
      $('guess-input').value = '';
      Sound.play('pop');
    }
    if (st.phase === 'drawing' && prev === 'choosing') {
      Sound.play('turn');
    }
    if (st.phase === 'drawing') {
      const left = st.turn.timeLeft;
      if (left <= 5 && left > 0 && left !== prevLeft) Sound.play('tick');
      prevLeft = left;
    } else {
      prevLeft = null;
    }
    if (st.phase === 'gameEnd' && prev !== 'gameEnd') {
      Sound.play('end');
      startConfetti();
    }
  }

  function addChat(entry) {
    const log = $('chat-log');
    const el = document.createElement('div');
    if (entry.type === 'system') {
      el.className = 'chat-entry chat-sys';
      el.textContent = entry.text;
    } else if (entry.type === 'correct') {
      el.className = 'chat-entry chat-correct';
      el.innerHTML = `<span class="chat-avatar" style="--c:${entry.color}"><img class="avatar-img" src="${avatarSrc(entry.avatar)}" alt="" draggable="false"></span>
        <span class="chat-text"><b>${esc(entry.name)}</b> guessed the word! <span class="chat-pts">+${entry.points}</span></span>`;
      Sound.play('correct');
    } else {
      el.className = 'chat-entry chat-guess';
      el.innerHTML = `<span class="chat-dot" style="--c:${entry.color}"></span>
        <span class="chat-text"><b style="color:${entry.color}">${esc(entry.name)}</b> ${esc(entry.text)}</span>`;
    }
""",
        """
    log.appendChild(el);
    while (log.children.length > 120) log.removeChild(log.firstChild);
    log.scrollTop = log.scrollHeight;
  }

  function startConfetti() {
    const canvas = $('confetti-canvas');
    const ctx = canvas.getContext('2d');
    canvas.width = window.innerWidth;
    canvas.height = window.innerHeight;
    const colors = ['#f2c84a', '#e3b32d', '#f6dc7a', '#d9a61a', '#ffeaa2', '#fff0b8', '#c99712', '#fff9e2'];
    confettiPieces = [];
    for (let i = 0; i < 170; i++) {
      confettiPieces.push({
        x: Math.random() * canvas.width,
        y: -20 - Math.random() * canvas.height * 0.6,
        w: 6 + Math.random() * 8,
        h: 8 + Math.random() * 10,
        color: colors[i % colors.length],
        vy: 2 + Math.random() * 4,
        vx: -1.5 + Math.random() * 3,
        rot: Math.random() * Math.PI,
        vr: -0.15 + Math.random() * 0.3,
        shape: i % 3
      });
    }
    confettiEnd = performance.now() + 5200;
    cancelAnimationFrame(confettiRAF);
    const frame = (now) => {
      const alive = now < confettiEnd;
      ctx.clearRect(0, 0, canvas.width, canvas.height);
      if (!alive) {
        confettiRAF = null;
        return;
      }
      for (const p of confettiPieces) {
        p.x += p.vx;
        p.y += p.vy;
        p.rot += p.vr;
        if (p.y > canvas.height + 20) {
          p.y = -20;
          p.x = Math.random() * canvas.width;
        }
        ctx.save();
        ctx.translate(p.x, p.y);
        ctx.rotate(p.rot);
        ctx.fillStyle = p.color;
        if (p.shape === 0) {
          ctx.fillRect(-p.w / 2, -p.h / 2, p.w, p.h);
        } else if (p.shape === 1) {
          ctx.beginPath();
          ctx.arc(0, 0, p.w / 2, 0, Math.PI * 2);
          ctx.fill();
        } else {
          ctx.beginPath();
          ctx.moveTo(0, -p.h / 2);
          ctx.lineTo(p.w / 2, p.h / 2);
          ctx.lineTo(-p.w / 2, p.h / 2);
          ctx.closePath();
          ctx.fill();
        }
        ctx.restore();
      }
      confettiRAF = requestAnimationFrame(frame);
    };
    confettiRAF = requestAnimationFrame(frame);
  }

  function stopConfetti() {
    if (confettiRAF) {
      cancelAnimationFrame(confettiRAF);
      confettiRAF = null;
    }
    const canvas = $('confetti-canvas');
    if (canvas) {
      const ctx = canvas.getContext('2d');
      ctx.clearRect(0, 0, canvas.width, canvas.height);
    }
  }

  function applyCopy() {
    const setText = (selector, text) => {
      const el = document.querySelector(selector);
      if (el) el.textContent = text;
    };
    setText('.home-topbar .topbar-note', '2-10 players, no account needed');
    setText('#make-title', 'Create a room');
    setText('#join-title', 'Join a room');
    setText('#btn-join-public', 'Join a public room');
    setText('#privacy-private small', 'Code only');
    setText('#privacy-public small', 'Anyone can join');
    setText('.word-modal .modal-title', 'Pick a word');
    setText('.word-modal > .muted', 'Choose a word for everyone else to guess.');
    setText('.results-title', 'Game over');
    setText('.disconnect-modal .modal-title', 'Connection lost');
    setText('.disconnect-modal > .muted', 'The connection dropped or the server stopped responding. Reload to get back in.');
    setText('#lobby-wait', 'Waiting for the host to start...');
    setText('#lobby-need', 'At least 2 players are needed to start.');
  }

  window.GD = {
    receive(json) {
      if (!sessionWanted) return;
      let msg;
      try {
        msg = JSON.parse(json);
      } catch {
        return;
      }
      if (msg) handleMessage(msg);
    }
  };

  applyCopy();
  loadPrefs();
  buildAvatarGrid();
  buildToolbar();
  initEvents();
  updatePrivacyUI();
})();
"""
    };

    static final String JS = String.join("", PARTS);

    private ClientScripts() {
    }
}
