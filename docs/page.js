const still = matchMedia('(prefers-reduced-motion: reduce)').matches;
const fit = (c) => { const d = Math.min(devicePixelRatio, 2), r = c.getBoundingClientRect(); c.width = r.width * d; c.height = r.height * d; const x = c.getContext('2d'); x.setTransform(d, 0, 0, d, 0, 0); return [x, r.width, r.height]; };

// The handset hangs from a springy cord. After a moment it rings: pick it up to start a pretend recording, let go to save it.
{
  const hero = document.getElementById('hero'), canvas = document.getElementById('cord'), handset = document.getElementById('handset');
  const N = 22; let ctx, W, H, seg, socket, pts = [], held = null, visible = true, running = false;
  const card = document.getElementById('call'), title = card.querySelector('strong'), note = card.querySelector('small'), trace = card.querySelector('canvas');
  let state = 'idle', began = 0, rings = 0, ringing = false, moved = 0, bars = [], grip = { x: 0, y: 0 }, pressed = 0, pointer = null;
  const show = (s, t, n) => { state = s; card.dataset.state = s; title.textContent = t; note.textContent = n; handset.setAttribute('aria-label', s === 'live' ? 'Hang up the phone' : 'Pick up the phone'); };
  const clock = (ms) => { const s = Math.floor(ms / 1000); return Math.floor(s / 60) + ':' + String(s % 60).padStart(2, '0'); };
  const paint = () => {
    const [x, w, h] = fit(trace), n = Math.floor(w / 6), few = bars.length > n && state === 'saved', from = few ? 0 : Math.max(0, bars.length - n);
    x.lineCap = 'round'; x.lineWidth = 3.4; x.strokeStyle = state === 'live' ? '#d8432b' : '#0d4a3a';
    for (let i = 0; i < n; i++) { const v = few ? bars[Math.floor(i * bars.length / n)] : bars[from + i]; const s = Math.max(.5, (v || 0) * (h / 2 - 3)); x.globalAlpha = v === undefined ? .25 : 1; x.beginPath(); x.moveTo(i * 6 + 3, h / 2 - s); x.lineTo(i * 6 + 3, h / 2 + s); x.stroke(); }
  };
  const pickUp = () => { ringing = false; bars = []; began = performance.now(); show('live', 'Recording', 'Just a demo. Your microphone is off.'); tick(); };
  const hangUp = () => { const t = clock(performance.now() - began); show('saved', 'Saved. ' + t, 'With the app, this happens by itself on every call.'); paint(); };
  const tick = () => { if (state !== 'live') return; const t = performance.now() - began; title.textContent = 'Recording ' + clock(t); const k = t / 100; bars.push(Math.min(1, .12 + Math.abs(Math.sin(k * .9) * Math.sin(k * .23)) * .6 + Math.min(.4, moved / 90))); moved = 0; paint(); setTimeout(tick, 100); };
  const ring = () => {
    if (state !== 'idle' && state !== 'ringing') return;
    if (!visible || document.hidden) { setTimeout(ring, 1500); return; }
    if (rings++ === 4) { show('missed', 'Missed call', 'You can still pick up the phone.'); return; }
    show('ringing', 'Incoming call', 'Pick up the phone to answer.');
    [0, 600].forEach((d) => { setTimeout(() => { ringing = state === 'ringing'; }, d); setTimeout(() => { ringing = false; }, d + 400); });
    setTimeout(ring, 3200);
  };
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
    if (ringing) pts[N].x += Math.sin(performance.now() * .09) * 1.7;
    if (held) { const p = pts[N]; p.x = held.x; p.y = held.y; }
    for (let k = 0; k < 14; k++) for (let i = 0; i < N; i++) {
      const a = pts[i], b = pts[i + 1], dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || 1, f = (d - seg) / d * .5;
      const fa = i === 0 ? 0 : 1, fb = i + 1 === N ? (held ? 0 : .25) : 1, s = fa + fb || 1;
      a.x += dx * f * 2 * fa / s; a.y += dy * f * 2 * fa / s; b.x -= dx * f * 2 * fb / s; b.y -= dy * f * 2 * fb / s;
    }
  };
  const draw = () => {
    ctx.clearRect(0, 0, W, H);
    const now = performance.now(), talk = state === 'live' && !still;
    const turns = W < 821 ? 15 : 30, per = 22, coil = [], n = turns * per;
    for (let j = 0; j <= n; j++) {
      const u = j / n * N, i = Math.min(N - 1, u | 0), t = u - i, a = pts[i], b = pts[i + 1];
      const dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy) || 1, r = 15 * Math.min(1, j / 40, (n - j) / 40) * (talk ? 1 + .6 * Math.max(0, Math.sin(u * .8 + now * .009)) ** 2 : 1), w = j / per * Math.PI * 2;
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
    handset.style.transform = 'translate(' + e.x + 'px,' + e.y + 'px) rotate(' + (-a + (ringing ? Math.sin(now * .07) * .07 : 0)) + 'rad)';
  };
  let last = 0, spare = 0;
  const loop = (now) => { if (!visible || document.hidden) { running = false; return; } spare = Math.min(50, spare + now - last); last = now; while (spare >= 16) { step(); spare -= 16; } draw(); requestAnimationFrame(loop); };
  const start = () => { if (!running) { running = true; last = performance.now(); requestAnimationFrame(loop); } };
  const at = (e) => { const r = hero.getBoundingClientRect(); return { x: Math.max(30, Math.min(W - 30, e.clientX - r.left)), y: Math.max(40, Math.min(H - 60, e.clientY - r.top)) }; };
  const pull = (e) => { const p = at(e); return { x: p.x - grip.x, y: Math.max(20, p.y - grip.y) }; };
  handset.addEventListener('pointerdown', (e) => {
    handset.setPointerCapture(e.pointerId); const p = at(e); grip = { x: p.x - pts[N].x, y: p.y - pts[N].y }; held = pull(e); start();
    if (state === 'live') pressed = 0; else { pressed = performance.now(); pickUp(); }
  });
  handset.addEventListener('pointermove', (e) => { if (held) { const h = pull(e); moved += Math.hypot(h.x - held.x, h.y - held.y); held = h; } });
  // A quick tap keeps the call going until the next tap. Holding ends it on release.
  for (const n of ['pointerup', 'pointercancel']) handset.addEventListener(n, () => { if (!held) return; held = null; if (state === 'live' && (!pressed || performance.now() - pressed > 450)) hangUp(); });
  handset.addEventListener('keydown', (e) => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); if (!e.repeat) { if (state === 'live') hangUp(); else pickUp(); } } });
  // Brushing the mouse across the cord makes it wobble.
  hero.addEventListener('pointermove', (e) => {
    if (e.pointerType !== 'mouse' || held) return; const p = at(e);
    if (pointer) for (let i = 1; i < N; i++) if (Math.hypot(pts[i].x - p.x, pts[i].y - p.y) < 26) { pts[i].x += Math.max(-9, Math.min(9, (p.x - pointer.x) * .45)); pts[i].y += Math.max(-9, Math.min(9, (p.y - pointer.y) * .45)); }
    pointer = p;
  });
  if (still) show('ringing', 'Incoming call', 'Pick up the phone to answer.'); else setTimeout(ring, 2500);
  new IntersectionObserver(([e]) => { visible = e.isIntersecting; if (visible) start(); }).observe(hero);
  document.addEventListener('visibilitychange', () => { if (!document.hidden) start(); });
  let lastW = 0; addEventListener('resize', () => { if (innerWidth !== lastW) { lastW = innerWidth; reset(); draw(); start(); } });
  lastW = innerWidth; reset(); draw(); start();
}

// A pretend call with two separate voices. The chosen way of holding the phone sets how much of the other person is heard.
{
  const canvas = document.getElementById('wave'), rec = document.getElementById('rec'), verdict = document.getElementById('verdict');
  const peaks = ["0001hnmj94inj4204nfbhzhml762dhe720000000000000000000000000000000000000002pnle4rja5110cm7h4ddei57df2000000000000000000000000000000000000015vpf61025nflno62000000000000000000000000000", "0000000000000000000000000000000000006vk42bshoa7qh410no2shkbhpa5i89oe10000000000000000000000000000000001hxa3lob35gjekb8103phca5g92jd81000000000000000000000002ixsforhrj31011zopc77100"].map((s) => [...s].map((c) => parseInt(c, 36) / 35));
  const modes = { speaker: [.95, .85, 3400, 'On speaker, both voices are usually clear.'], ear: [.3, .13, 1500, 'At your ear, it depends on the phone. The other person can be clear, quiet or missing.'], buds: [.03, 0, 1500, 'With earphones or Bluetooth, the other person is often missing.'] };
  let [ctx, W, H] = fit(canvas), mode = modes.speaker, level = mode[0], audio, clips, sources = [], gain, tone, began = 0, playing = false, busy = false, loading = false;
  const draw = () => {
    ctx.clearRect(0, 0, W, H);
    const gap = W < 600 ? 9 : 14, n = Math.floor(W / gap), mid = H / 2, at = playing ? (audio.currentTime - began) / clips[0].duration : 1; ctx.lineCap = 'round'; ctx.lineWidth = gap * .56;
    peaks.forEach((p, who) => {
      const dir = who ? 1 : -1, amp = who ? level : 1; ctx.strokeStyle = who ? '#d8432b' : '#06281f';
      for (let i = 0; i < n; i++) { const v = Math.max(...p.slice(Math.floor(i / n * p.length), Math.max(Math.floor(i / n * p.length) + 1, Math.floor((i + 1) / n * p.length)))), x = i * gap + gap / 2; ctx.globalAlpha = i / n <= at ? 1 : .28; ctx.beginPath(); ctx.moveTo(x, mid + dir * 7); ctx.lineTo(x, mid + dir * (8 + v * amp * (mid - 36))); ctx.stroke(); }
    });
    ctx.globalAlpha = 1;
    if (playing) { ctx.strokeStyle = '#06281f'; ctx.lineWidth = 2; ctx.beginPath(); ctx.moveTo(at * n * gap, 24); ctx.lineTo(at * n * gap, H - 24); ctx.stroke(); }
    ctx.font = '600 16px Onest, sans-serif'; ctx.fillStyle = '#06281f'; ctx.fillText('You', 0, 16); ctx.fillStyle = '#8f2310'; ctx.fillText('The other person', 0, H - 6);
  };
  const loop = () => { const gapTo = mode[0] - level; level += gapTo * (still ? 1 : .14); draw(); if (playing || Math.abs(gapTo) > .004) requestAnimationFrame(loop); else busy = false; };
  const go = () => { if (!busy) { busy = true; requestAnimationFrame(loop); } };
  const label = (t) => { rec.lastElementChild.textContent = t; rec.setAttribute('aria-pressed', playing); };
  const stop = () => { playing = false; sources.forEach((s) => { s.onended = null; s.stop(); }); sources = []; label('Play the call'); go(); };
  const mix = (soft) => { if (gain) { const t = audio.currentTime, k = soft ? .06 : .001; gain.gain.setTargetAtTime(mode[1], t, k); tone.frequency.setTargetAtTime(mode[2], t, k); } };
  const play = async () => {
    loading = true; label('Loading');
    try {
      audio ||= new AudioContext(); await audio.resume();
      clips ||= await Promise.all(['you', 'them'].map(async (n) => { const r = await fetch('audio/' + n + '.mp3'); if (!r.ok) throw new Error(r.status); return audio.decodeAudioData(await r.arrayBuffer()); }));
      if (!gain) { gain = audio.createGain(); tone = audio.createBiquadFilter(); tone.type = 'lowpass'; tone.connect(gain).connect(audio.destination); }
      mix(false); began = audio.currentTime + .05;
      sources = clips.map((b, i) => { const s = audio.createBufferSource(); s.buffer = b; s.connect(i ? tone : audio.destination); s.start(began); return s; });
      sources[0].onended = stop; playing = true; label('Stop'); go();
    } catch { clips = undefined; label('Play the call'); verdict.textContent = 'The sound couldn’t load. Check your connection and try again.'; }
    loading = false;
  };
  rec.addEventListener('click', () => { if (loading) return; if (playing) stop(); else play(); });
  document.querySelectorAll('[name=via]').forEach((r) => r.addEventListener('change', () => { mode = modes[r.value]; verdict.textContent = mode[3]; mix(true); go(); }));
  addEventListener('resize', () => { [ctx, W, H] = fit(canvas); draw(); });
  draw(); document.fonts.ready.then(draw);
}

// A meeting being recorded. It waits while a call comes in, then goes on.
{
  const canvas = document.getElementById('memo'), from = .4, to = .66, mark = .2; let [ctx, W, H] = fit(canvas), at = still ? 1 : 0;
  const draw = () => {
    ctx.clearRect(0, 0, W, H);
    const gap = W < 600 ? 9 : 12, n = Math.floor(W / gap), mid = H / 2; ctx.lineCap = 'round'; ctx.lineWidth = gap * .5;
    for (let i = 0; i < n; i++) {
      const u = i / n, x = i * gap + gap / 2, call = u >= from && u < to, on = u <= at;
      const v = call ? 0 : Math.abs(Math.sin(u * 61) * Math.sin(u * 23 + 1)) * .75 + Math.abs(Math.sin(i * 2.4)) * .25;
      ctx.strokeStyle = call ? '#ffb3a3' : '#ff6b52'; ctx.globalAlpha = on ? 1 : .25;
      const s = on ? Math.max(.5, v * (mid - 44) * Math.min(1, (at - u) * 25 + (at === 1 ? 1 : 0))) : .5;
      ctx.beginPath(); ctx.moveTo(x, mid - s); ctx.lineTo(x, mid + s); ctx.stroke();
    }
    const say = (t, u, y, c) => { ctx.globalAlpha = Math.max(0, Math.min(1, at === 1 ? 1 : (at - u) * 14)); ctx.fillStyle = c; ctx.fillText(t, u * W, y); };
    ctx.font = '600 ' + (W < 600 ? 14 : 16) + 'px Onest, sans-serif';
    say('Your meeting', 0, 18, '#fff'); ctx.textAlign = 'center'; say('A call: paused', (from + to) / 2, H - 11, '#ffb3a3'); ctx.textAlign = 'left'; say('Goes on by itself', to, 18, '#fff');
    if (at > mark) { ctx.globalAlpha = 1; ctx.fillStyle = '#fff'; const x = Math.round(mark * n) * gap - gap / 2, y = H - 26; ctx.beginPath(); ctx.moveTo(x - 7, y); ctx.lineTo(x + 7, y); ctx.lineTo(x + 7, y + 19); ctx.lineTo(x, y + 13); ctx.lineTo(x - 7, y + 19); ctx.fill(); }
  };
  if (!still) {
    let began = 0; const loop = (now) => { began ||= now; at = Math.min(1, (now - began) / 5200); draw(); if (at < 1) requestAnimationFrame(loop); };
    const io = new IntersectionObserver(([e]) => { if (e.isIntersecting) { io.disconnect(); requestAnimationFrame(loop); } }, { threshold: .6 }); io.observe(canvas);
  }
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
