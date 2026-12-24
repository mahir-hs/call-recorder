const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
const fit = (c) => { const d = Math.min(devicePixelRatio, 2), r = c.getBoundingClientRect(); c.width = r.width * d; c.height = r.height * d; const x = c.getContext('2d'); x.setTransform(d, 0, 0, d, 0, 0); return [x, r.width, r.height]; };

// The handset hangs from a springy cord. Drag it, let go, and it swings.
{
  const hero = document.getElementById('hero'), canvas = document.getElementById('cord'), handset = document.getElementById('handset');
  const N = 22; let ctx, W, H, seg, socket, pts = [], held = null, visible = true, running = false;
  const reset = () => {
    [ctx, W, H] = fit(canvas);
    const small = W < 821, x = W * (small ? .56 : .82), len = small ? 190 : H * .4;
    const pitch = document.querySelector('.pitch'), top = small ? pitch.offsetTop + pitch.offsetHeight - 14 : -10;
    socket = small ? [x, top] : null;
    seg = len / N;
    pts = Array.from({ length: N + 1 }, (_, i) => { const a = still ? 0 : .38; const px = x + Math.sin(a) * seg * i, py = top + Math.cos(a) * seg * i; return { x: px, y: py, ox: px, oy: py }; });
  };
  const step = () => {
    for (let i = 1; i <= N; i++) { const p = pts[i], vx = (p.x - p.ox) * .992, vy = (p.y - p.oy) * .992; p.ox = p.x; p.oy = p.y; p.x += vx; p.y += vy + .55; }
    if (held) { const p = pts[N]; p.x = held.x; p.y = held.y; }
    for (let k = 0; k < 14; k++) for (let i = 0; i < N; i++) {
      const a = pts[i], b = pts[i + 1], dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || 1, f = (d - seg) / d * .5;
      const fa = i === 0 ? 0 : 1, fb = i + 1 === N ? (held ? 0 : .25) : 1, s = fa + fb || 1;
      a.x += dx * f * 2 * fa / s; a.y += dy * f * 2 * fa / s; b.x -= dx * f * 2 * fb / s; b.y -= dy * f * 2 * fb / s;
    }
  };
  const draw = () => {
    ctx.clearRect(0, 0, W, H);
    const turns = W < 821 ? 15 : 30, per = 22, coil = [], n = turns * per;
    for (let j = 0; j <= n; j++) {
      const u = j / n * N, i = Math.min(N - 1, u | 0), t = u - i, a = pts[i], b = pts[i + 1];
      const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || 1, r = 15 * Math.min(1, j / 40, (n - j) / 40), w = j / per * Math.PI * 2;
      const c = Math.cos(w) * r, s = Math.sin(w) * r * .55;
      coil.push([a.x + dx * t - dy / d * c + dx / d * s, a.y + dy * t + dx / d * c + dy / d * s, Math.sin(w)]);
    }
    if (socket) { ctx.fillStyle = '#dcefe5'; ctx.beginPath(); ctx.roundRect(socket[0] - 30, socket[1] - 26, 60, 60, 14); ctx.fill(); ctx.fillStyle = '#083328'; ctx.beginPath(); ctx.arc(socket[0], socket[1] + 4, 13, 0, 7); ctx.fill(); }
    ctx.lineCap = ctx.lineJoin = 'round';
    for (const front of [false, true]) {
      ctx.strokeStyle = front ? '#ff6b52' : '#b93c27'; ctx.lineWidth = 7; ctx.beginPath();
      coil.forEach((p, j) => { const q = coil[j - 1]; if (q && (p[2] >= 0) === front) { ctx.moveTo(q[0], q[1]); ctx.lineTo(p[0], p[1]); } });
      ctx.stroke();
    }
    const e = pts[N], q = pts[N - 3], a = Math.atan2(e.x - q.x, e.y - q.y);
    handset.style.transform = 'translate(' + e.x + 'px,' + e.y + 'px) rotate(' + -a + 'rad)';
  };
  let last = 0, spare = 0;
  const loop = (now) => { if (!visible || document.hidden) { running = false; return; } spare = Math.min(50, spare + now - last); last = now; while (spare >= 16) { step(); spare -= 16; } draw(); requestAnimationFrame(loop); };
  const start = () => { if (!running) { running = true; last = performance.now(); requestAnimationFrame(loop); } };
  const at = (e) => { const r = hero.getBoundingClientRect(); return { x: Math.max(30, Math.min(W - 30, e.clientX - r.left)), y: Math.max(40, Math.min(H - 60, e.clientY - r.top)) }; };
  handset.addEventListener('pointerdown', (e) => { handset.setPointerCapture(e.pointerId); held = at(e); start(); });
  handset.addEventListener('pointermove', (e) => { if (held) held = at(e); });
  for (const n of ['pointerup', 'pointercancel']) handset.addEventListener(n, () => { held = null; });
  new IntersectionObserver(([e]) => { visible = e.isIntersecting; if (visible) start(); }).observe(hero);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) start(); });
  let lastW = 0; addEventListener('resize', () => { if (innerWidth !== lastW) { lastW = innerWidth; reset(); start(); } });
  lastW = innerWidth; reset(); start();
}

// Two voices taking turns. The chosen way of holding the call sets how much of the other person is caught.
{
  const canvas = document.getElementById('wave'), rec = document.getElementById('rec'), verdict = document.getElementById('verdict');
  const modes = { speaker: [.95, 'On speaker, both voices are usually clear.'], ear: [.34, 'At your ear, it depends on the phone. The other person can be clear, quiet or missing.'], buds: [.04, 'With earphones or Bluetooth, the other person is often missing.'] };
  let [ctx, W, H] = fit(canvas), level = .95, target = .95, t = 40, on = false;
  const speech = (x, seed) => Math.abs(Math.sin(x * 1.7 + seed) * Math.sin(x * .63 + seed * 2) * .75 + Math.sin(x * 4.1 + seed) * .25);
  const draw = () => {
    ctx.clearRect(0, 0, W, H);
    const gap = W < 600 ? 11 : 17, n = Math.ceil(W / gap), mid = H / 2; ctx.lineCap = 'round'; ctx.lineWidth = gap * .56;
    for (let i = 0; i < n; i++) {
      const k = Math.floor(t) - n + i, x = i * gap + gap / 2 - (t % 1) * gap, turn = .5 + .5 * Math.sin(k * .11), room = mid - 34;
      for (const [who, amp, dir, colour] of [[1, turn, -1, '#06281f'], [2, (1 - turn) * level, 1, '#d8432b']]) {
        const h = Math.max(1, speech(k * .8, who * 9) * amp * room); ctx.strokeStyle = colour; ctx.beginPath(); ctx.moveTo(x, mid + dir * 7); ctx.lineTo(x, mid + dir * (7 + h)); ctx.stroke();
      }
    }
    ctx.font = '600 16px Onest, sans-serif'; ctx.fillStyle = '#06281f'; ctx.fillText('You', 0, 16); ctx.fillStyle = '#8f2310'; ctx.fillText('The other person', 0, H - 6);
  };
  const loop = () => { const moving = Math.abs(target - level) > .004; level += (target - level) * (still ? 1 : .1); if (on) t += .22; draw(); if (on || moving) requestAnimationFrame(loop); else busy = false; };
  let busy = false; const go = () => { if (!busy) { busy = true; requestAnimationFrame(loop); } };
  rec.addEventListener('click', () => { on = !on; rec.setAttribute('aria-pressed', on); rec.lastElementChild.textContent = on ? 'Stop the demo' : 'Start the demo'; go(); });
  document.querySelectorAll('[name=via]').forEach((r) => r.addEventListener('change', () => { [target, verdict.textContent] = modes[r.value]; go(); }));
  addEventListener('resize', () => { [ctx, W, H] = fit(canvas); draw(); });
  draw(); document.fonts.ready.then(draw);
}

// The same cord winds down past the install steps as you scroll.
{
  const line = document.getElementById('line'), svg = document.getElementById('coil'), path = svg.firstElementChild; let len = 0;
  const scroll = () => { const r = line.getBoundingClientRect(), p = still ? 1 : Math.max(0, Math.min(1, (innerHeight * .75 - r.top) / r.height)); path.style.strokeDashoffset = len * (1 - p); };
  const build = () => {
    const w = svg.getBoundingClientRect().width, h = line.offsetHeight, r = w * .36, pitch = w * .42, turns = Math.max(1, Math.round(h / pitch)); let d = '';
    for (let i = 0; i <= turns * 14; i++) { const a = i / 14 * Math.PI * 2; d += (i ? 'L' : 'M') + (w / 2 + Math.cos(a) * r).toFixed(1) + ' ' + (i / 14 / turns * h + Math.sin(a) * r * .5).toFixed(1); }
    path.setAttribute('d', d); path.setAttribute('stroke-width', Math.max(4, w * .07)); len = path.getTotalLength(); path.style.strokeDasharray = len; scroll();
  };
  addEventListener('scroll', scroll, { passive: true }); new ResizeObserver(build).observe(line); build();
  const io = new IntersectionObserver((es) => es.forEach((e) => { if (e.isIntersecting) { e.target.classList.add('go'); io.unobserve(e.target); } }), { threshold: .5 });
  document.querySelectorAll('.mock').forEach((m) => io.observe(m));
}
