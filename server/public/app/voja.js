/* «Вожаҷӯ»: луғат, маҷмӯаҳо, машқ, маълумот. Runs inside #vj of index.html (Tajik only) and uses its helpers: $, esc, api, store, toast, dcAr, dcTj, dcMark, unIso. */
const VJ = (() => {
  const FILES = ["lughat.json", "lughat2.json", "lughat3.json", "lughat4.json", "lughat5.json", "lughat6.json", "lughat7.json", "lughat8.json"];
  let E = null, X = null, TOP = null, busy = false, tab = "dict", N = 30, mode = null, kb = false, stack = [], game = null, timer = 0;
  const box = () => $("vj"), q = () => $("vjq"), ar = (s, c = "") => `<bdi class="arx ${c}" dir="rtl">${s}</bdi>`;
  const icon = { mark: '<svg width="24" height="24" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8" stroke-linejoin="round"><path d="M6 4h12v17l-6-4.5L6 21z"/></svg>' };
  const stem = (h) => S0(h).replace(/(?:[\u064B-\u064D\u064F\u0650]|\u064B?ى\u064B)$/, (m) => (/ى/.test(m) ? "ى" : "")), S0 = (h) => (Sarf.clean(h)[0] || h);
  const sp = (r) => [...r.replace(/^ء/, "ء")].join(" ");

  /* ---------- loading ---------- */
  async function load() {
    const get = (f) => fetch(f).then((r) => { if (!r.ok) throw new TypeError(f); return r.json(); });
    const [x, app, ...vols] = await Promise.all([get("voja.json"), api("/api/dict").catch(() => ({ words: [] })), ...FILES.map(get)]);
    const L = []; vols.forEach((es, v) => { const at = L.length; es.forEach((e) => { e.r += at; e.v = v + 1; L.push(e); }); });
    const rt = x.r.split(",");
    L.forEach((e, i) => {
      e.i = i; e.root = rt[i] || ""; e.w = x.wi[i] >= 0 ? x.w[x.wi[i]] : ""; e.po = +x.po[i]; e.f = Sarf.clean(e.h);
      e.a = e.f.map((w) => dcAr(w).replace(/[()]/g, "").trim());
      const t = e.b.replace(/⟦.*?⟧/gs, "|").replace(/[‹›]/g, "");
      e.seg = " " + dcTj(t.replace(/(\d+\)|[;,()|.:!?\n])/g, ";")).replace(/\s*;\s*/g, ";") + ";";
      e.ph = [...e.b.matchAll(/⟦(.*?)⟧/gs)].map((m) => dcAr(m[1]).trim());
    });
    const by = new Map(); L.forEach((e) => e.f.forEach((w) => { const k = key(w); if (!by.has(k)) by.set(k, e); }));
    app.words.forEach(([w, ms, , ph]) => { // the meaning and the examples of our own lessons stay in the card
      const k = key(unIso(w).split("،")[0].replace(/\s*\(.*$/, "")), n = k.replace(/^ال\u0652?(?=.)/, "").replace(/^(.)\u0651/, "$1"), e = by.get(k) || (n.length > 2 && by.get(n));
      if (e) (e.app = e.app || []).push([ms, ph || []]);
    });
    TOP = {}; for (const [n, l] of Object.entries(x.t)) TOP[n] = new Set(l);
    X = { ...x, by, day: new Set(x.d) }; E = L;
  }
  const key = (w) => w.replace(/[¹²³⁴()]/g, "").replace(/\u0640/g, "").replace(/([\u064B-\u0650\u0652])\u0651/g, "\u0651$1").replace(/اَ/g, "\u064Eا").replace(/\u064E\u064E/g, "\u064E").trim().replace(/[\u064B-\u064D\u064F\u0650\u0652]+$/, "");
  async function open() {
    view("vDict");
    if (E) return draw();
    if (busy) return; busy = true; shell(); main(`<div class="vjload">Луғат кушода мешавад…</div>`);
    try { await load(); draw(); } catch (er) { E = null; main(`<div class="note" style="margin:12px 0">${er instanceof TypeError ? "Интернет нест. Пайвастшавиро санҷед." : esc(er.message)}</div><button class="big" data-a="retry">Аз нав кӯшиш кардан</button>`); }
    busy = false;
  }

  /* ---------- meanings and examples ---------- */
  /* the book writes the verb forms and centuries with Roman numerals; on the page they are 1, 2, 3 (the data keeps them: Sarf reads the forms by them) */
  const ROM = { I: 1, II: 2, III: 3, IV: 4, V: 5, VI: 6, VII: 7, VIII: 8, IX: 9, X: 10, XI: 11, XII: 12, XIII: 13, XIV: 14 };
  const num = (s) => (/I II III/.test(s) ? s : s.replace(/(⟦[^⟧]*⟧?|\(X\))|(= ?)?(^|[^A-Za-z\u0400-\u04FF0-9])(XIV|XIII|XII|XI|IX|IV|VIII|VII|VI|V|X|III|II|I)(?![A-Za-z\u0400-\u04FF0-9])/g, (m, keep, eq, p, r) => (keep ? m : (eq || "") + p + (eq || p === "=" ? "боби " : "") + ROM[r])));
  const plain = (s) => num(s).replace(/[‹›]/g, "").replace(/\s+/g, " ").replace(/\s+([,;.)])/g, "$1").replace(/\(\s+/g, "(").trim();
  function info(e) {
    if (e.I) return e.I;
    const F = Sarf.forms(e.h, e.b, X.k), f = F[0];
    let t = e.b; if (f) { const sg = Sarf.split(e.b); t = (sg.find((x) => x[0] === f.form) || sg[0])[1]; t = t.replace(/^\s*(\([^)⟦]*\)|⟦[^⟧]*⟧|[,،:]|ё(?=\s)|\s)+/, ""); }
    let pl = [];
    if (!f) { const m = t.match(/^(?:‹[^›]*›\s*)*?‹(?:[^›]*[ (])?ҷ\.?›?\.?\s*((?:⟦[^⟧~]*⟧[,،]?\s*)+)/); if (m) { pl = [...m[1].matchAll(/⟦([^⟧]*)⟧/g)].flatMap((x) => x[1].split(/[،,]/)).map((x) => x.trim()).filter(Boolean).map((x) => (x[0] === "–" || x[0] === "-" ? stem(e.h).replace(/\u064E?ة$/, "").replace(/([^\u064E\u0651])$/, "$1\u064E") + x.slice(1).replace(/^\u064E/, "") : x)); t = t.slice(m[0].length); } }
    const ms = t.replace(/\([^()]*⟦[^()]*\)/g, "").split(/(?:^|\s)\d{1,2}\)\s/).map((x) => plain(x.split(/⟦|✧|\sа\)/)[0]).replace(/[\s;:,=]+$/, "").replace(/\s+(ё|низ|ва)$/, "")).filter((x) => /[а-яӣӯқғҳҷё]{2}/i.test(x) && !/^[а-яёӣӯқғҳҷ]{1,6}\.$/.test(x) && !/^(низ|ниг|маҷ|з|ҷ|мас|дуг|гуфт|дин|тиб)\.?$/.test(x));
    const ex = [], s = stem(e.h);
    for (const m of e.b.matchAll(/⟦([^⟧]*~[^⟧]*)⟧\s*([^;⟦✧]+)/g)) { const tj = plain(m[2]).replace(/[\s,:]+$/, "").replace(/([^кшбғ\s].|\s.)\.$/, (q) => (/(^|\s)[кшбғ]\.$/.test(q) ? q : q.slice(0, -1))), a = m[1].replace(/(^|\s)(و?[بل]?ال|ل|ب)\s*~/g, "$1$2~").replace(/~\s*(?=(ة|ته|نا|وا|ا|ات|ين|ون|ت|ه|ها|هم|ك|ي)(\s|$))/g, "~").replace(/~/g, s).trim(); if (/[а-я]{2}/i.test(tj) && !/^(ё|низ)\b/.test(tj) && tj.length < 80 && a.length < 50 && (tj.match(/\(/g) || []).length === (tj.match(/\)/g) || []).length) ex.push([a, tj]); if (ex.length > 2) break; }
    const c = f ? Sarf.run(f) : null;
    return (e.I = { F, f, c, pl, ms, ex });
  }
  const isV = (e) => e.po === 1;
  const fullA = (e) => { const f = info(e).f; return f && f.form === 1 ? f : null; };
  const has = (w) => w && X.by.get(key(w));
  /** the passive participle is shown when the verb takes an object or the dictionary has the word */
  const maful = (f, c) => c && c.maful && (Sarf.trans((f.text || "").replace(/\(маҷҳ[^)]*\)/g, "")) || has(c.maful)) ? c.maful : null;
  const kv = (l) => l.filter((x) => x && x[0]).map(([a, n]) => `<span class="vjf">${ar(a)}<small>${n}</small></span>`).join("");
  function short(e) { const m = info(e).ms[0]; if (!m) return ""; const s = m.split(/[;,]/)[0].replace(/\([^)]*\)/g, "").replace(/\b(гуфт|маҷ|дин|тиб|гиёш|з|м|ҷонвш|мус|хим|физ|тех)\./g, "").replace(/\s+/g, " ").trim(); return s.length > 1 && s.length < 34 && !/[()=…:0-9]|(^|\s)-/.test(s) ? s.replace(/\sк\.$/, " кардан").replace(/\sш\.$/, " шудан").replace(/\sб\.$/, " будан") : ""; }

  /* ---------- pages ---------- */
  function shell() {
    box().innerHTML = `<header class="vjh"><button class="refresh" data-a="reload" aria-label="Навсозии луғат"><svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#fff" stroke-width="2.2" stroke-linecap="round"><path d="M20 11a8 8 0 1 0-2.3 5.7"/><path d="M20 4v7h-7"/></svg></button><h1>Вожаҷӯ</h1><div class="sub">Луғати арабӣ-тоҷикӣ</div>
      <div class="vjs"><input id="vjq" type="search" dir="auto" placeholder="Арабӣ ё тоҷикӣ" autocomplete="off" autocapitalize="off" spellcheck="false"><button data-a="kb" aria-label="Клавиатураи арабӣ">ع</button></div><div id="vjkb" class="hide">${[..."ضصثقفغعهخحجدذشسيبلاتنمكطظزروةىءأإآؤئ"].map((c) => `<button data-k="${c}">${c}</button>`).join("")}<button data-k=" " aria-label="Фосила">␣</button><button data-k="<" aria-label="Пок кардан">⌫</button></div></header>
      <div class="vjt">${[["dict", "Луғат"], ["sets", "Маҷмӯаҳо"], ["game", "Машқ"], ["info", "Маълумот"]].map(([k, n]) => `<button data-t="${k}">${n}</button>`).join("")}</div><div id="vjm"></div>`;
    q().oninput = () => { mode = null; N = 30; tab = "dict"; clearTimeout(timer); timer = setTimeout(draw, 130); };
  }
  const main = (h) => { $("vjm").innerHTML = h; };
  function draw() {
    if (!q()) shell(); document.querySelectorAll("#vj .vjt button").forEach((b) => b.classList.toggle("on", b.dataset.t === tab));
    box().querySelector(".vjs").classList.toggle("hide", tab !== "dict"); $("vjkb").classList.toggle("hide", tab !== "dict" || !kb);
    if (tab !== "game" && game) stopGame();
    ({ dict: dictPage, sets: setsPage, game: gamePage, info: infoPage })[tab]();
  }
  const chip = (d, n, c = "") => `<button class="vjc ${c}" ${d}>${n}</button>`;
  function dictPage() {
    const raw = q().value.trim(); if (raw) return results(raw); if (mode) return listPage();
    const day = E[X.d[Math.floor((Date.now() - new Date().getTimezoneOffset() * 6e4) / 864e5) % X.d.length]];
    main(`<button class="vjday" data-e="${day.i}"><small>Калимаи рӯз</small><span class="arx">${esc(S0(day.h))}</span><b>${esc(short(day) || info(day).ms[0] || "")}</b></button>
      <h2>Мавзӯъҳо</h2><div class="vjcs">${Object.keys(TOP).map((n) => chip(`data-top="${n}"`, n)).join("")}</div>
      <h2>Вазнҳо</h2><div class="vjcs">${["فَاعِلٌ", "مَفْعُولٌ", "فَعِيلٌ", "فَعَّالٌ", "مِفْعَالٌ", "تَفْعِيلٌ", "اِسْتِفْعَالٌ", "أَفْعَلُ"].map((w) => chip(`data-w="${w}"`, w, "arx")).join("")}</div><p><button class="link" data-a="wazn">Ҳамаи вазнҳо</button></p>
      <h2>Ҳарфҳо</h2><div class="vjcs vjl">${letters().map((l) => chip(`data-l="${l}"`, l, "arx")).join("")}</div>
      <p class="muted">${E.length} калима. Ҳамааш аз худи луғат.</p>`);
  }
  const letters = () => [...new Set(E.map((e) => e.l))];
  const back = `<button class="vjb" data-a="home">← Саҳифаи аввал</button>`;
  function listPage() {
    if (mode.k === "wazns") { const c = new Map(); E.forEach((e) => e.w && c.set(e.w, (c.get(e.w) || 0) + 1)); return main(back + `<h2>Ҳамаи вазнҳо</h2><div class="vjcs">${[...c].sort((a, b) => b[1] - a[1]).map(([w, n]) => `<button class="vjc" data-w="${w}">${ar(w)} <small>${n}</small></button>`).join("")}</div>`); }
    const L = mode.k === "top" ? E.filter((e) => TOP[mode.v].has(e.i)) : mode.k === "w" ? E.filter((e) => e.w === mode.v) : mode.k === "root" ? E.filter((e) => e.root === mode.v) : mode.k === "l" ? E.filter((e) => e.l === mode.v) : mode.k === "set" ? setOf(mode.v) : [];
    const name = { top: esc(mode.v), w: "Вазни " + ar(mode.v), root: "Решаи " + ar(sp(mode.v || "")), l: "Ҳарфи " + ar(mode.v), set: esc(mode.v) }[mode.k];
    cards(L, `${back}<h2>${name}</h2>`, `Калимаҳо: ${L.length}`, "", "");
  }
  function cards(L, head, status, a, t) {
    main(`${head}<p class="muted">${status}</p>` + (L.slice(0, N).map((e) => card(e, a, t)).join("") || `<div class="note" style="margin:0">Ҳеҷ чиз ёфт нашуд</div>`) + (L.length > N ? `<button class="big" data-a="more">Боз нишон деҳ</button>` : ""));
  }
  function card(e, a, t) {
    const I = info(e), c = I.c, f = I.f, other = I.F.filter((x) => x.form > 1 && x.form < 11 && x !== f).map((x) => x.form);
    const fs = f ? [[f.form < 11 ? `<i>${f.form}</i>` : "", "боби феъл"], c && [c.pres[0], "музореъ"], c && [c.amr[0], "амр"], [f.form === 1 ? (f.masdar || []).slice(0, 2).join("، ") : c && c.masdar, "масдар"], c && [c.fail, "исми фоил"], [maful(f, c), "исми мафъул"]] : [[I.pl.slice(0, 3).join("، "), "ҷамъ"]];
    fs.push([e.root ? sp(e.root) : "", "реша"]);
    const m4 = I.ms.slice(0, 4), x = I.ex[0];
    return `<article class="vjk" data-e="${e.i}"><div class="vj1"><div class="vjfs">${kv(fs)}</div><button class="vjw arx" data-e="${e.i}">${dcMark(e.h, a)}</button></div><div class="vj2"><div>${m4.length ? `<ul>${m4.map((m) => `<li>${dcMark(m.length > 130 ? m.slice(0, 120).replace(/\s\S*$/, "") + "…" : m, t)}</li>`).join("")}</ul>` : `<div>${rich(e.b.length > 160 ? e.b.slice(0, 160).replace(/⟦[^⟧]*$/, "") + "…" : e.b, e, a, t)}</div>`}${I.ms.length > 4 ? `<small>ва боз ${I.ms.length - 4} маъно</small>` : ""}${x ? `<p class="vjx">${ar(dcMark(x[0], a))} ${dcMark(x[1], t)}</p>` : ""}${other.length ? `<small>Бобҳои дигар: ${[...new Set(other)].join(", ")}</small>` : ""}</div><div class="vj3">${e.po ? `<span class="vjp ${isV(e) ? "v" : ""}">${["", "феъл", "исм", "ҳарф"][e.po]}</span>` : "<span></span>"}<button class="vjm ${inSet(FAV, e) ? "on" : ""}" data-fav="${e.i}" aria-label="Ба «Интихобшуда»">${icon.mark}</button></div></div></article>`;
  }
  /* the full text of the book: Arabic parts can be pressed, italics as in the book */
  function rich(b, e, a = "", t = "") {
    let it = false; b = num(b);
    return b.split(/(⟦.*?⟧|[‹›])/s).map((x) => (x === "‹" ? ((it = true), "<i>") : x === "›" ? (it ? ((it = false), "</i>") : "") : x[0] === "⟦" ? `<button class="vja arx" dir="rtl" data-s="${esc(x.slice(1, -1).replace(/~/g, stem(e.h)))}">${dcMark(x.slice(1, -1), a)}</button>` : dcMark(x, t))).join("") + (it ? "</i>" : "");
  }
  const scoreAr = (e, a) => (e.a[0] === a ? 9 : e.a.includes(a) ? 8 : dcAr(e.root) === a ? 7 : e.a.some((x) => x.startsWith(a)) ? 4 : e.ph.includes(a) ? 3 : a.length > 2 && e.a.some((x) => x.includes(a)) ? 2 : a.length > 2 && e.ph.some((w) => (" " + w).includes(" " + a)) ? 1 : 0);
  function results(raw) {
    const a = dcAr(raw).trim(), t = dcTj(raw).trim(), isA = /[ء-ي]/.test(a), hits = []; let nr = 0;
    const re = !isA && t && new RegExp("(^|[^\\p{L}])" + t.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "($|[^\\p{L}])", "u");
    E.forEach((e) => {
      let s = 0;
      if (isA) { s = scoreAr(e, a); if (e.root && dcAr(e.root) === a) { nr++; if (isV(e) && s >= 7) s += 0.5; } if (/[\u064B-\u0652]/.test(raw) && e.f.some((w) => key(w) === key(raw))) s += 5; }
      else if (t) { const i = e.seg.search(re); s = e.seg.startsWith(" " + t + ";") ? 6 : e.seg.includes(";" + t + ";") ? 4 + 1 / (1 + i / 40) : i >= 0 ? 2 + 1 / (2 + i / 40) : t.length > 2 && e.seg.includes(t) ? 1 : 0; }
      if (s) hits.push([s + (e.app && s >= 4 ? 1.2 : 0) + (!isA && s >= 4.4 && X.day.has(e.i) ? 3 : 0) + Math.min(e.b.length, 1500) / 3000, e]);
    });
    hits.sort((x, y) => y[0] - x[0] || x[1].i - y[1].i);
    cards(hits.map((x) => x[1]), back, `Ёфт шуд: ${hits.length}` + (nr ? `, аз решаи ${ar(a)}: ${nr}` : ""), isA ? a : "", isA ? "" : t);
  }

  /* ---------- the page of a word ---------- */
  function parts(b) { // every meaning and every form on a line of its own
    const o = []; let dep = 0, cur = "", cls = "", inA = false;
    const push = (c) => { if (cur.trim()) o.push([cls, cur.trim()]); cur = ""; cls = c; };
    for (let i = 0; i < b.length; i++) {
      const c = b[i]; if (c === "⟦") inA = true; else if (c === "⟧") inA = false;
      if (!inA && !dep && (!i || /\s/.test(b[i - 1]))) {
        const m = b.slice(i, i + 5).match(/^\d{1,2}\) /); if (m) { push("s"); cur = m[0]; i += m[0].length - 1; continue; }
        const r = b.slice(i, i + 7).match(/^(VIII|VII|VI|IV|V|IX|X|I{1,3})(?= ⟦| \(| \d\))/); if (r) { push("f"); cur = r[1]; i += r[1].length - 1; continue; }
        if (c === "✧") push("d");
      }
      if (!inA) dep = c === "(" ? dep + 1 : c === ")" ? Math.max(0, dep - 1) : dep;
      if (c === "\n") push(""); else cur += c;
    }
    push(""); return o;
  }
  const FW = { II: "فَعَّلَ", III: "فَاعَلَ", IV: "أَفْعَلَ", V: "تَفَعَّلَ", VI: "تَفَاعَلَ", VII: "اِنْفَعَلَ", VIII: "اِفْتَعَلَ", IX: "اِفْعَلَّ", X: "اِسْتَفْعَلَ" };
  function wordHtml(e) {
    const I = info(e), tw = (w, n) => (w ? `<span class="vjf">${has(w) && has(w) !== e ? `<button class="arx vjgo" data-e="${has(w).i}">${w}</button>` : ar(w)}<small>${n}</small></span>` : "");
    const table = (c) => { const A = [6, 7, 8, 9, 10, 11], ia = [0, 1, 2, 3, 1, 4]; return `<table dir="rtl"><tr><th></th><th>мозӣ</th><th>музореъ</th><th>амр</th></tr>${Sarf.PERSONS.map((p, k) => `<tr><th class="arx">${p}</th><td class="arx">${c.past[k]}</td><td class="arx">${c.pres[k]}</td><td class="arx">${A.includes(k) ? c.amr[ia[A.indexOf(k)]] : ""}</td></tr>`).join("")}</table>`; };
    const conj = I.F.map((f) => { const c = f === I.f ? I.c : Sarf.run(f); return c || (f.masdar || []).length ? `<div class="vjcj"><div><b class="vjr">${f.form < 11 ? f.form : "рубоӣ"}</b> ${ar(Sarf.tidy(f.past))}</div><div class="vjfs">${f.form === 1 ? (f.masdar || []).map((m) => tw(m, "масдар")).join("") : tw(c && c.masdar, "масдар")}${tw(c && c.fail, "исми фоил")}${tw(maful(f, c), "исми мафъул")}</div>${c ? `<details><summary>Тасриф: ${ar(c.past[0] + "، " + c.pres[0])}</summary>${table(c)}</details>` : ""}</div>` : ""; }).join("");
    const fam = E.filter((x) => x !== e && ((e.root && x.root === e.root) || x.r === e.r)).slice(0, 60), sets = Object.keys(sets_());
    const pos = ["", "феъл", "исм", "ҳарф"][e.po] + (I.f && I.f.form < 11 ? `, боби ${I.f.form}` : "");
    return `<div class="vjbar"><button class="vjb" data-a="back">← Бозгашт</button><button class="vjb" data-copy="${e.i}">Нусха</button></div><div class="vjp0"><div class="vjH arx">${esc(e.h)}</div>
      <div class="vjcs">${e.w ? `<button class="vjc" data-w="${e.w}">Вазн: ${ar(e.w)}</button>` : ""}${e.root ? `<button class="vjc" data-root="${e.root}">Реша: ${ar(sp(e.root))}</button>` : ""}</div>${pos ? `<p class="muted">${pos}</p>` : ""}${e.x ? `<div class="note" style="margin:0 0 10px">Матни ин калима аз саҳифаи вайрон барқарор шудааст, эҳтимоли хато ҳаст.</div>` : ""}
      ${I.ex[0] ? `<div class="muted">Мисол</div><p class="vjx">${ar(esc(I.ex[0][0]))} ${esc(I.ex[0][1])}</p>` : ""}
      <div class="vjbk">${parts(e.b).map(([c, t]) => (c === "f" ? `<p class="f">${t.replace(/^([IVX]+)(.*)$/s, (_, r, rest) => `<b class="vjr">${ROM[r]}</b> ${FW[r] ? ar(FW[r], "vjg") + " " : ""}${rich(rest, e)}`)}</p>` : `<p class="${c}">${rich(t, e)}</p>`)).join("")}</div>
      ${(e.app || []).map(([ms, ph]) => `<div class="vjcj"><div class="muted">Дар дарсҳои мо</div><div>${esc(ms.join("; "))}</div>${ph.slice(0, 6).map((p) => `<p class="vjx">${ar(esc(unIso(p[0])))} ${esc(unIso(p[1]))}</p>`).join("")}</div>`).join("")}
      ${conj ? `<h2>Масдар ва тасриф</h2>${conj}<p class="muted">Тасриф, исми фоил, исми мафъул ва масдари бобҳои 2–10 аз рӯйи қоидаи сарф сохта шудаанд, дар луғат нестанд.</p>` : ""}
      <h2>Ба маҷмӯа</h2>${sets.map((n) => `<label class="vjch"><input type="checkbox" data-set="${esc(n)}" ${inSet(n, e) ? "checked" : ""}> ${esc(n)}</label>`).join("")}
      ${fam.length ? `<h2>Калимаҳои ҳамреша</h2>${fam.map((x) => `<button class="vjrow" data-e="${x.i}"><span>${esc((info(x).ms.slice(0, 2).join("; ") || plain(x.b.replace(/[⟦⟧]/g, ""))).slice(0, 90))}</span><b class="arx">${esc(S0(x.h))}</b></button>`).join("")}` : ""}
      <p class="muted">Луғат, ҷилди ${e.v}, саҳ. ${e.p}</p></div>`;
  }
  function show(i, push = true) { const e = E[i]; if (!e) return; if (push) stack.push(i); let d = $("vjd"); if (!d) { d = document.createElement("div"); d.id = "vjd"; d.onclick = click; d.onchange = change; document.body.append(d); } d.innerHTML = wordHtml(e); d.scrollTop = 0; document.body.classList.add("vjopen"); }
  function close(all) { stack.pop(); if (all) stack = []; if (stack.length) return show(stack[stack.length - 1], false); const d = $("vjd"); if (d) d.remove(); document.body.classList.remove("vjopen"); if (tab !== "game") { const y = scrollY; draw(); scrollTo(0, y); } }
  const shut = () => { stack = []; const d = $("vjd"); if (d) d.remove(); document.body.classList.remove("vjopen"); };

  /* ---------- collections, kept on this phone ---------- */
  const FAV = "Интихобшуда", sets_ = () => { const s = store.get("vjsets", null) || {}; if (!s[FAV]) s[FAV] = []; return s; }, id = (e) => `${e.v}.${e.p}.${e.h}`;
  const inSet = (n, e) => (sets_()[n] || []).includes(id(e));
  const setOf = (n) => { const s = new Set(sets_()[n] || []); return E.filter((e) => s.has(id(e))); };
  function put(n, e, on) { const s = sets_(), l = s[n] || (s[n] = []), k = id(e), i = l.indexOf(k); if (on === undefined) on = i < 0; if (on && i < 0) l.push(k); if (!on && i >= 0) l.splice(i, 1); store.set("vjsets", s); return on; }
  function setsPage() {
    if (mode && mode.k === "set") return listPage();
    main(`<h2>Маҷмӯаҳои ман</h2><div class="vjadd"><input class="in" id="vjn" maxlength="40" placeholder="Номи маҷмӯаи нав"><button class="big" data-a="add">Илова</button></div>${Object.entries(sets_()).map(([n, l]) => `<div class="vjset"><b>${esc(n)}</b><span>${l.length}</span><button class="vjb" data-open="${esc(n)}">Кушодан</button><button class="vjb" data-del="${esc(n)}">Нест</button></div>`).join("")}<p class="muted">Маҷмӯаҳо дар хотираи ҳамин телефон нигоҳ дошта мешаванд.</p>`);
  }

  /* ---------- practice ---------- */
  const rnd = (l) => l[Math.floor(Math.random() * l.length)], mix = (l) => { l = [...l]; for (let i = l.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [l[i], l[j]] = [l[j], l[i]]; } return l; };
  let src = "";
  const pool = () => (src[0] === "s" ? setOf(src.slice(2)) : src[0] === "l" ? E.filter((e) => e.l === src.slice(2)) : E);
  function pick(P, not = [], ok = () => true) { for (let k = 0; k < 400; k++) { const e = rnd(P); if (!e || e.x || not.includes(e) || / /.test(S0(e.h)) || !/[\u064B-\u0650]/.test(e.h)) continue; const s = short(e); if (s && !not.some((o) => short(o) === s || S0(o.h) === S0(e.h)) && ok(e)) return e; } return null; }
  function gamePage() {
    if (game) return drawGame();
    main(`<h2>Машқ</h2><label class="f" for="vjsrc">Калимаҳо аз куҷо</label><select class="in" id="vjsrc"><option value="">Ҳамаи луғат</option>${letters().map((l) => `<option value="l:${l}">Ҳарфи ${l}</option>`).join("")}${Object.entries(sets_()).map(([n, l]) => `<option value="s:${esc(n)}" ${l.length < 4 ? "disabled" : ""}>${esc(n)} (${l.length})</option>`).join("")}</select>
      <div class="vjgs">${[["at", "Арабӣ – тоҷикӣ", "Маъноро интихоб кунед"], ["ta", "Тоҷикӣ – арабӣ", "Калимаи арабиро ёбед"], ["sp", "Спринт", "Дуруст ё нодуруст, 60 сония"], ["co", "Конструктор", "Калимаро аз ҳарфҳо созед"]].map(([k, n, d]) => `<button data-g="${k}"><b>${n}</b><span>${d}</span></button>`).join("")}</div><p class="muted">Барои машқ гирифтан аз маҷмӯа, дар он ақаллан 4 калима лозим аст.</p>`);
    $("vjsrc").value = src; if ($("vjsrc").selectedIndex < 0) { src = ""; $("vjsrc").value = ""; } $("vjsrc").onchange = (e) => (src = e.target.value);
  }
  function start(k) { game = { k, n: 0, ok: 0, P: pool(), bad: [], t: 60, used: [] }; if (!next()) { game = null; toast("Дар ин ҷо калимаи мувофиқ кам аст"); return; } if (k === "sp") game.iv = setInterval(() => { game.t--; if (game.t <= 0) finish(); else { const x = $("vjtm"); if (x) x.textContent = game.t + " с"; } }, 1000); drawGame(); scrollTo(0, 0); }
  function stopGame() { clearInterval(game && game.iv); game = null; }
  function next() {
    const g = game; g.done = null; const lone = g.P.length < 60 ? g.used.slice(-Math.max(0, g.P.length - 4)) : g.used;
    const e = pick(g.P, lone, g.k === "co" ? (x) => { const n = dcAr(S0(x.h)).length; return n > 2 && n < 9; } : undefined) || pick(g.P); if (!e) return false;
    g.e = e; g.used.push(e); g.n++;
    if (g.k === "at" || g.k === "ta") { const o = [e]; while (o.length < 4) { const x = pick(g.P, o) || pick(E, o); if (!x) return false; o.push(x); } g.o = mix(o); }
    if (g.k === "sp") { g.tr = Math.random() < 0.5; g.m = g.tr ? e : pick(g.P, [e]) || pick(E, [e]); }
    if (g.k === "co") { g.w = letters0(S0(e.h)); do g.o = mix(g.w.map((c, i) => [c, i])); while (g.w.length > 2 && g.o.every((x, i) => x[1] === i)); g.p = []; }
    return true;
  }
  const letters0 = (w) => w.replace(/[\u064B-\u0652\u0670\u0640]/g, "").split("");
  const bar = () => `<div class="vjbar in"><button class="vjb" data-a="stop">Бас</button><span ${game.k === "sp" ? 'id="vjtm"' : ""}>${game.k === "sp" ? game.t + " с" : `${game.n} аз 10`}</span><b>${game.ok}</b></div>`;
  function drawGame() {
    const g = game, e = g.e, A = `<div class="vjq arx">${esc(S0(e.h))}</div>`, T = (x) => `<div class="vjq">${esc(short(x))}</div>`;
    if (g.end) return main(`<div class="dq" style="margin:14px 0;text-align:center"><div style="font-size:48px">${g.ok >= (g.k === "sp" ? 10 : 8) ? "🎉" : "📖"}</div><h3>Натиҷа: ${g.ok}${g.k === "sp" ? " дуруст" : " аз 10"}</h3><button class="big" data-g="${g.k}">Боз як бор</button><button class="big sec" data-a="stop">Ба машқҳо</button></div>${g.bad.length ? `<h2>Такрор кунед</h2>${[...new Set(g.bad)].map((x) => `<button class="vjrow" data-e="${x.i}"><span>${esc(short(x))}</span><b class="arx">${esc(S0(x.h))}</b></button>`).join("")}` : ""}`);
    const nx = g.done && g.k !== "sp" ? `<p class="${g.done === "y" ? "vjy" : "vjn"}">${g.done === "y" ? "✓ Дуруст!" : `✗ Нодуруст. ${ar(esc(S0(e.h)))} — ${esc(short(e))}`}</p><button class="big" data-a="next">${g.n < 10 ? "Навбатӣ" : "Натиҷа"}</button>` : "";
    if (g.k === "at" || g.k === "ta") return main(bar() + (g.k === "at" ? A : T(e)) + g.o.map((x) => `<button class="vjo ${g.k === "ta" ? "arx" : ""} ${g.done ? (x === e ? "y" : x === g.c ? "n" : "") : ""}" data-o="${x.i}">${esc(g.k === "at" ? short(x) : S0(x.h))}</button>`).join("") + nx);
    if (g.k === "sp") return main(bar() + A + T(g.m) + `<div class="vj22"><button class="vjo y" data-yn="1">Дуруст</button><button class="vjo n" data-yn="0">Нодуруст</button></div>`);
    main(bar() + T(e) + `<div class="vjans arx" dir="rtl">${g.p.map((i) => g.o[i][0]).join("") || "&nbsp;"}</div><div class="vjcs vjl" style="justify-content:center">${g.o.map(([c], i) => `<button class="vjc arx" data-c="${i}" ${g.p.includes(i) || g.done ? "disabled" : ""}>${c}</button>`).join("")}</div>${g.done ? nx : `<button class="big sec" data-a="undo">⌫ Ҳарфи охирро бардоштан</button>`}`);
  }
  function answer(y) { const g = game; if (g.done) return; g.done = y ? "y" : "n"; if (y) g.ok++; else g.bad.push(g.e); if (g.k === "sp") next(); drawGame(); }
  function finish() { clearInterval(game.iv); game.end = true; if (tab === "game" && $("vjm")) drawGame(); }

  function infoPage() {
    main(`<h2>Дар бораи «Вожаҷӯ»</h2><p>${E.length} калима аз 8 ҷилди луғат, ҳарфҳои ${ar(letters().join(" "))}.</p>
      <h2>Ҷустуҷӯ</h2><p>Калимаи арабиро бо ҳаракат ё бе ҳаракат, реша ё маънои тоҷикиро нависед. Ба ҷойи ӣ, ӯ, қ, ғ, ҳ, ҷ метавонед и, у, к, г, х, ч нависед.</p>
      <h2>Мавзӯъҳо ва калимаи рӯз</h2><p>Мавзӯъҳо аз рӯйи нишонаҳои худи луғат ҷудо шудаанд, мисли «тиб.» ё «гиёш.». Калимаи бенишона ба мавзӯъ намедарояд. Калимаи рӯз аз калимаҳои серистеъмол аст, маънояш аз луғат.</p>
      <h2>Масдар ва тасриф</h2><p>Масдари боби 1 аз худи луғат аст. Тасриф, исми фоил, исми мафъул ва масдари бобҳои 2–10 аз рӯйи қоидаи сарф сохта шудаанд. Агар шакли феъл дар китоб норавшан бошад, тасриф нишон дода намешавад.</p>
      <h2>Вазн ва реша</h2><p>Вазн дар ${X.wi.filter((x) => x >= 0).length} ва реша дар ${E.filter((e) => e.root).length} калима ҳаст. Онҳоро барнома худкор ёфтааст, эҳтимоли хато ҳаст. Дар калимаҳои хориҷӣ ва ҷойҳои номуайян холӣ мондааст.</p>
      <h2>Ихтисораҳо</h2><p>${($("dcAbbr").textContent || "").replace(/^\s*Ихтисораҳо/, "")}</p>
      <h2>Саҳифаҳои вайрон</h2><p>Матни баъзе саҳифаҳои ҷилдҳои 1 ва 5 дар худи файлҳо вайрон буд. Калимаҳои барқароршудаи онҳо бо огоҳӣ нишон дода мешаванд ва ба машқ намедароянд.</p>`);
  }

  /* ---------- presses ---------- */
  async function copy(t) {
    try { await navigator.clipboard.writeText(t); return true; } catch { const a = document.createElement("textarea"); a.value = t; a.style.cssText = "position:fixed;opacity:0"; document.body.append(a); a.select(); let ok = false; try { ok = document.execCommand("copy"); } catch {} a.remove(); return ok; }
  }
  function go(m) { shut(); mode = m; tab = "dict"; q().value = ""; N = 30; draw(); scrollTo(0, 0); }
  function click(ev) {
    const b = ev.target.closest("button,[data-e]"); if (!b || b.disabled) return; const d = b.dataset;
    if (d.a) return ({ kb: () => { kb = !kb; q().inputMode = kb ? "none" : ""; $("vjkb").classList.toggle("hide", !kb); q().focus(); }, retry: open, reload: () => { if (busy) return; shut(); stopGame(); E = null; open().then(() => E && toast("Луғат нав карда шуд ✓")); }, home: () => { mode = null; q().value = ""; N = 30; draw(); scrollTo(0, 0); }, more: () => { N += 30; draw(); }, wazn: () => go({ k: "wazns" }), back: () => close(), add: () => { const n = $("vjn").value.trim(), s = sets_(); if (!n || s[n]) return; s[n] = []; store.set("vjsets", s); draw(); }, stop: () => { stopGame(); draw(); }, next: () => { if (game.n >= 10) return finish(); next(); drawGame(); }, undo: () => { game.p.pop(); drawGame(); } })[d.a]();
    if (d.k) { const el = q(), s = el.selectionStart ?? el.value.length, z = el.selectionEnd ?? s; const v = el.value; let p; if (d.k === "<") { p = s === z ? Math.max(0, s - 1) : s; el.value = v.slice(0, p) + v.slice(z); } else { el.value = v.slice(0, s) + d.k + v.slice(z); p = s + 1; } el.focus(); el.setSelectionRange(p, p); return el.oninput(); }
    if (d.fav) { const on = put(FAV, E[+d.fav]); b.classList.toggle("on", on); return toast(on ? "Ба «Интихобшуда» илова шуд" : "Аз «Интихобшуда» гирифта шуд"); }
    if (d.t) { tab = d.t; mode = null; N = 30; if (d.t === "dict") q().value = ""; draw(); return scrollTo(0, 0); }
    if (d.top) return go({ k: "top", v: d.top }); if (d.w) return go({ k: "w", v: d.w }); if (d.root) return go({ k: "root", v: d.root }); if (d.l) return go({ k: "l", v: d.l });
    if (d.open) { mode = { k: "set", v: d.open }; N = 30; return draw(); }
    if (d.del) { // asked once more on the button itself: the app's web view has no question windows
      if (!sets_()[d.del].length && d.del === FAV) return;
      if (!b.dataset.sure) { b.dataset.sure = 1; b.textContent = "Аниқ?"; b.classList.add("sure"); setTimeout(() => { delete b.dataset.sure; b.textContent = "Нест"; b.classList.remove("sure"); }, 3000); return; }
      const s = sets_(); delete s[d.del]; store.set("vjsets", s); return draw();
    }
    if (d.copy) { const e = E[+d.copy], t = `${e.h}\n${e.b.replace(/[⟦⟧‹›]/g, "").replace(/~/g, stem(e.h))}`; return copy(t).then((ok) => toast(ok ? "Нусха бардошта шуд ✓" : "Нусха бардошта нашуд")); }
    if (d.s) { const w = d.s.trim(), e = has(w); if (e && e.i !== stack[stack.length - 1]) return show(e.i); if (e) return; shut(); tab = "dict"; mode = null; N = 30; q().value = w.replace(/…/g, "").trim(); draw(); return scrollTo(0, 0); }
    if (d.g) return stopGame(), start(d.g); if (d.o) { game.c = E[+d.o]; return answer(game.c === game.e); } if (d.yn) return answer((d.yn === "1") === game.tr);
    if (d.c) { const g = game; g.p.push(+d.c); if (g.p.length === g.w.length) return answer(g.p.map((i) => g.o[i][0]).join("") === g.w.join("")); return drawGame(); }
    if (d.e) return show(+d.e);
  }
  function change(ev) { const n = ev.target.dataset.set; if (n) put(n, E[stack[stack.length - 1]], ev.target.checked); }
  function init() { box().onclick = click; }
  /** the phone's back button; true = handled */
  function goBack() { if (stack.length) { close(); return true; } if (game) { stopGame(); draw(); return true; } if (tab !== "dict") { if (mode) mode = null; else tab = "dict"; draw(); return true; } if (E && q() && (q().value || mode)) { q().value = ""; mode = null; draw(); return true; } return false; }
  return { open, init, goBack, shut };
})();
VJ.init();
