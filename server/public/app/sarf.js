/* Сарфи феълҳо барои «Вожаҷӯ»: аз шакли мозии китоб музореъ, амр, исми фоил, исми мафъул ва масдарро месозад.
   Works from the vocalised past tense printed in the book, for sound, doubled, hamzated, hollow, assimilated and defective verbs.
   The output is checked against an independent conjugator before a release (tools in the commit message); verbs that differ are listed in voja.json and get no table. */
(function (root) {
  const a = "\u064E", u = "\u064F", i = "\u0650", o = "\u0652", S = "\u0651";
  const V = { a, u, i, o };
  const VN = { [a]: "a", [u]: "u", [i]: "i", [o]: "o" };
  /* text → letters: {c, s, v}; every hamza is ء until the end, where seat() writes it by the rules */
  function parse(w) {
    const T = [];
    for (const ch of w.replace(/\u0640/g, "").replace(/آ/g, "أ" + a + "ا")) {
      const t = T[T.length - 1];
      if (VN[ch]) { if (!t) return null; t.v = VN[ch]; } else if (ch === S) { if (!t) return null; t.s = true; } else if (/[ء-ي]/.test(ch)) T.push({ c: /[أإؤئء]/.test(ch) ? "ء" : ch, s: false, v: "" }); else return null;
    }
    T.forEach((t, k) => { if (t.c === "ا" && k) t.v = ""; });
    return T;
  }
  const str = (T) => T.map((t) => t.c + (t.s ? S : "") + (t.v ? V[t.v] : "")).join("");
  const cp = (T) => T.map((t) => ({ ...t }));
  function seat(s) {
    s = s.replace(/\u0650و\u0652/g, i + "ي").replace(/\u064Fي\u0652/g, u + "و").replace(/\u064Fو\u0652/g, u + "و").replace(/\u0650ي\u0652/g, i + "ي");
    s = s.replace(/^ء\u064Eء\u0652/, "آ").replace(/^ء\u0650ء\u0652/, "إ" + i + "ي").replace(/^ء\u064Fء\u0652/, "أ" + u + "و");
    s = s.replace(/([تن])\u0652\1(?!\u0651)/g, "$1" + S);
    let out = "";
    for (let k = 0; k < s.length; k++) {
      const ch = s[k];
      if (ch !== "ء") { out += ch; continue; }
      let j = k + 1, sh = ""; if (s[j] === S) { sh = S; j++; }
      const own = VN[s[j]] || (/[\u064B-\u064D]/.test(s[j] || "") ? { "\u064B": "a", "\u064C": "u", "\u064D": "i" }[s[j]] : ""), rest = s.slice(own ? j + 1 : j);
      if (!k) { out += own === "i" ? "إ" : "أ"; continue; }
      const p = out[out.length - 1], pv = VN[p] || "", long = !pv && /[اوي]/.test(p), pc = pv === "o" ? out[out.length - 2] : p;
      const last = !rest;
      let seatCh;
      if (last) seatCh = long || pv === "o" ? "ء" : pv === "i" ? "ئ" : pv === "u" ? "ؤ" : "أ";
      else if (long && p === "ي" || (pv === "o" && pc === "ي")) seatCh = "ئ";
      else if (own === "i" || pv === "i") seatCh = "ئ";
      else if (own === "u" || pv === "u") seatCh = long && p === "و" || (pv === "o" && pc === "و") ? "ء" : "ؤ";
      else seatCh = long || (pv === "o" && pc === "و") ? "ء" : "أ";
      out += seatCh;
    }
    return out.replace(/أ\u064Eا/g, "آ");
  }
  const PV = [a, a + "ا", u + "وا", a + "ت" + o, a + "ت" + a + "ا"];
  const PC = ["ن" + a, "ت" + a, "ت" + u + "م" + a + "ا", "ت" + u + "م" + o, "ت" + i, "ت" + u + "م" + a + "ا", "ت" + u + "ن" + S + a, "ت" + u, "ن" + a + "ا"];
  const PRE = ["ي", "ي", "ي", "ت", "ت", "ي", "ت", "ت", "ت", "ت", "ت", "ت", "ء", "ن"];
  const SUF = [u, a + "ان" + i, u + "ون" + a, u, a + "ان" + i, o + "ن" + a, u, a + "ان" + i, u + "ون" + a, i + "ين" + a, a + "ان" + i, o + "ن" + a, u, u];
  const DEF = { // endings of a defective verb in the present and the imperative
    i: { ind: i + "ي", du: i + "ي" + a + "ان" + i, mp: u + "ون" + a, fp: i + "ين" + a, fs: i + "ين" + a, amr: [i, i + "ي" + a + "ا", u + "وا", i + "ي", i + "ين" + a] },
    u: { ind: u + "و", du: u + "و" + a + "ان" + i, mp: u + "ون" + a, fp: u + "ون" + a, fs: i + "ين" + a, amr: [u, u + "و" + a + "ا", u + "وا", i + "ي", u + "ون" + a] },
    a: { ind: a + "ى", du: a + "ي" + a + "ان" + i, mp: a + "و" + o + "ن" + a, fp: a + "ي" + o + "ن" + a, fs: a + "ي" + o + "ن" + a, amr: [a, a + "ي" + a + "ا", a + "و" + o + "ا", a + "ي" + o, a + "ي" + o + "ن" + a] },
  };
  const DROP_W = ["وضع", "وقع", "وهب", "ودع", "وسع", "وطء", "ولغ", "وزع", "وذر", "وجء"]; // و is lost though the vowel is «а»: يَضَعُ
  const fixY = (x) => x.replace(/ي(\u0651?)\u064Eى/g, "ي$1" + a + "ا"); // أَحْيَا, يَحْيَا

  /** form: 1–10, 11 = فَعْلَلَ, 12 = تَفَعْلَلَ, 14 = اِفْعَلَلَّ; past: vocalised مَاضٍ; mv: vowel of the present of form I; r3: root letters of form I */
  function conj(form, past, mv, r3) {
    const T = parse(past); if (!T || T.length < 2) return null;
    if (form === 4 && T.length === 4 && T[0].c === "ء" && T[1].c === "ا") T[1] = { c: "ء", s: false, v: "o" }; // آمَنَ = أَأْمَنَ
    const n = T.length, L = T[n - 1], P = T[n - 2];
    if (T.some((t, k) => k < n - 1 && !t.v && !/[اوي]/.test(t.c))) return null;
    let kind = "s", w = "";
    if (/[اى]/.test(L.c) || (L.c === "ي" && L.v === "a" && P.v === "i") || (L.c === "و" && L.v === "a" && P.v === "u")) { kind = "f"; w = /[اى]/.test(L.c) ? "a" : L.c === "ي" ? "i" : "u"; }
    else if (L.s && ![2, 5].includes(form)) kind = "d";
    else if (P.c === "ا" && ![3, 6].includes(form)) kind = "h";
    if (kind !== "f" && L.v !== "a") return null;
    const len = { s: { 1: 3, 2: 3, 3: 4, 4: 4, 5: 4, 6: 5, 7: 5, 8: 5, 10: 6, 11: 4, 12: 5 }, d: { 1: 2, 3: 3, 4: 3, 6: 4, 7: 4, 8: 4, 9: 4, 10: 5, 14: 5 } };
    let exp = (len[kind === "d" ? "d" : "s"] || {})[form];
    if (form === 8 && T[1].s) exp--; // اِتَّخَذَ, اِدَّعَى
    if (n !== exp) return null;
    const c0 = T[0], c1 = T[1], c2 = T[2] || {}, wasl0 = c0.c === "ا" && !c0.s;
    const ok = form === 1 ? c0.v === "a" && !c0.s && !(kind === "s" && c1.s) : form === 2 ? c0.v === "a" && c1.s : form === 3 ? c1.c === "ا" : form === 4 ? c0.c === "ء" && c0.v === "a" && !c1.s
      : form === 5 ? c0.c === "ت" && c0.v === "a" && c2.s : form === 6 ? c0.c === "ت" && c2.c === "ا" : form === 7 ? wasl0 && c1.c === "ن" && c1.v === "o" && !c2.s : form === 8 ? wasl0 && (c1.s || /[تطدذ]/.test(c2.c) || c1.c === "ت")
      : form === 9 ? wasl0 && c1.v === "o" && L.s : form === 10 ? wasl0 && c1.c === "س" && c2.c === "ت" : form === 11 ? c0.v === "a" && c1.v === "o" && c2.v === "a" && !T.some((t) => t.s) : form === 12 ? c0.c === "ت" && c1.v === "a" && c2.v === "o" : form === 14 ? wasl0 && c1.v === "o" && L.s : false;
    if (!ok) return null;
    if (kind === "s" || kind === "f") { // a vowel misprinted in the book: the shape of the form decides
      if (form !== 1 && kind === "s") P.v = "a";
      if (form === 10) T[3].v = "o"; if (form === 4) T[1].v = "o"; if (form === 5) T[1].v = "a"; if (form === 8 && !T[1].s) { T[1].v = "o"; T[2].v = "a"; } if (form === 11 && (T[0].c === "ا" || /[وي]/.test(L.c))) return null; if (form === 1 && L.c === "ا" && mv === "a") return null;
    }
    const fa = T[0], first = (form === 1 ? r3 && r3[0] : "");
    const B = T.slice(0, n - 1), out = { form, kind };
    /* past */
    let op = null;
    if (kind === "s") { const b = str(B) + L.c + (L.s ? S : ""); out.past = PV.map((x) => b + x).concat(PC.map((x) => b + o + x)); }
    if (kind === "d") {
      const b = str(B) + L.c + S, ob = cp(B);
      if (form === 14) { ob[ob.length - 1].v = "o"; op = str(ob) + L.c + a + L.c; }
      else { if (form === 1) ob[0].v = "a"; const p = ob[ob.length - 1]; if (p.c === "ا") op = str(ob) + L.c + a + L.c; else if (form === 1) op = str(ob) + L.c + (mv === "a" ? i : a) + L.c; else { p.v = [4, 10].includes(form) ? "o" : p.v; op = str(ob) + L.c + a + L.c; } }
      out.past = PV.map((x) => b + x).concat(PC.map((x) => op + o + x));
    }
    if (kind === "h") {
      const b = str(B) + L.c, sb = cp(B.slice(0, -1)); sb[sb.length - 1].v = form === 1 ? (mv === "u" ? "u" : "i") : "a"; const short = str(sb) + L.c;
      out.past = PV.map((x) => b + x).concat(PC.map((x) => short + o + x));
    }
    if (kind === "f") {
      const bt = cp(B), pv = bt[bt.length - 1]; pv.v = ""; const b = str(bt);
      if (w === "a") { const W = form === 1 && (L.c === "ا" && pv.c !== "ي") ? "و" : "ي"; out.past = [b + a + (W === "و" ? "ا" : "ى"), b + a + W + a + "ا", b + a + "و" + o + "ا", b + a + "ت" + o, b + a + "ت" + a + "ا"].concat(PC.map((x) => b + a + W + o + x)); }
      else { const W = L.c, q = V[w]; out.past = [b + q + W + a, b + q + W + a + "ا", b + u + "وا", b + q + W + a + "ت" + o, b + q + W + a + "ت" + a + "ا"].concat(PC.map((x) => b + q + W + x)); }
    }
    /* present: st = stem before a vowel, so = stem before a consonant (without the last short vowel) */
    let st, so, def = "", pre = [2, 3, 4, 11].includes(form) ? u : a;
    const strong = [5, 6, 12].includes(form); // the past vowel is kept: يَتَفَعَّلُ
    if (form === 1) {
      if (!["a", "i", "u"].includes(mv)) return null;
      const F = { ...T[0], v: "o" }; let core = [F];
      const dropW = F.c === "و" && kind !== "h" && kind !== "d" && (mv === "i" || (mv === "a" && (T[1].v === "a" || (r3 && DROP_W.includes(r3))))); if (dropW) core = [];
      if (kind === "s") { st = so = str(core.concat([{ ...T[1], v: mv }])) + L.c; if (T[1].s) return null; }
      if (kind === "d") { st = F.c + V[mv] + L.c + S; so = F.c + o + L.c + V[mv] + L.c; }
      if (kind === "h") { st = F.c + V[mv] + { u: "و", i: "ي", a: "ا" }[mv] + L.c; so = F.c + V[mv] + L.c; }
      if (kind === "f") { def = mv; st = str(core.concat([{ ...T[1], v: "" }])); if (past.replace(/[\u064E-\u0652]/g, "") === "رأى") st = "ر"; }
    } else {
      let X = cp(T); if (form === 4 || [7, 8, 9, 10, 14].includes(form)) X = X.slice(1);
      const m = X.length;
      if (kind === "f") { X.pop(); X[X.length - 1].v = ""; def = strong ? "a" : "i"; st = str(X); }
      else {
        X[m - 1].v = "";
        if (kind === "s") { if (!strong) X[m - 2].v = "i"; st = so = str(X); }
        if (kind === "h") { const f = X[m - 3]; if ([4, 10].includes(form)) { const y = cp(X); y[m - 3].v = "i"; y[m - 2] = { c: "ي", s: false, v: "" }; st = str(y); const z = y.slice(0, m - 2).concat([X[m - 1]]); so = str(z); } else { st = str(X); const z = cp(X.slice(0, m - 2).concat([X[m - 1]])); z[z.length - 2].v = "a"; so = str(z); } }
        if (kind === "d") {
          const y = cp(X), p = y[m - 2];
          if ([4, 10, 14].includes(form)) p.v = "i"; st = str(y);
          const z = cp(X); z.pop(); const q = z[z.length - 1];
          if (q.c === "ا") so = str(z) + L.c + (strong ? a : i) + L.c; else { if ([4, 10, 14].includes(form)) q.v = "o"; so = str(z) + L.c + i + L.c; }
        }
      }
    }
    const pr = (k, x) => PRE[k] + pre + x;
    if (def) { const D = DEF[def], map = ["ind", "du", "mp", "ind", "du", "fp", "ind", "du", "mp", "fs", "du", "fp", "ind", "ind"]; out.pres = map.map((q, k) => pr(k, st + D[q])); }
    else out.pres = SUF.map((x, k) => pr(k, (k === 5 || k === 11 ? so : st) + x));
    /* imperative */
    const wasl = (x) => form === 4 ? "ء" + a + x : x[1] === o || (x[1] === S && form === 8) || (!VN[x[1]] && x[1] !== S && !/[اوي]/.test(x[1] || "ا")) ? "ا" + (form === 1 && (def ? def === "u" : mv === "u") ? u : i) + x : x;
    if (def) out.amr = DEF[def].amr.map((x) => wasl(st + x));
    else {
      const e = [o, a + "ا", u + "وا", i + "ي", o + "ن" + a];
      out.amr = kind === "s" ? e.map((x) => wasl(st + x)) : kind === "d" ? [a, e[1], e[2], e[3]].map((x) => wasl(st + x)).concat([wasl(so + e[4])]) : [wasl(so + o), wasl(st + e[1]), wasl(st + e[2]), wasl(st + e[3]), wasl(so + e[4])];
    }
    if (form === 1 && kind === "s" && ["ءخذ", "ءكل", "ءمر"].includes(T.map((t) => t.c).join("")) && T[1].v === "a" && mv === "u") { const y = T[1].c + u + T[2].c; out.amr = [o, a + "ا", u + "وا", i + "ي", o + "ن" + a].map((x) => y + x); }
    /* participles and the masdar of forms II–X */
    const un = "\u064C", in_ = "\u064D", an = "\u064B";
    if (form === 1) {
      const F = T[0].c, L1 = L.c;
      if (T[1] && T[1].v === "u" && kind !== "d") { out.fail = out.maful = null; }
      else if (kind === "s") { out.fail = F + a + "ا" + T[1].c + i + L1 + un; out.maful = "م" + a + F + o + T[1].c + u + "و" + L1 + un; }
      else if (kind === "d") { out.fail = F + a + "ا" + L1 + S + un; out.maful = "م" + a + F + o + L1 + u + "و" + L1 + un; }
      else if (kind === "h") { out.fail = L1 === "ء" ? F + a + "اء" + in_ : F + a + "ا" + "ء" + i + L1 + un; const y = mv === "i" || (mv === "a" && r3 && r3[1] === "ي"); out.maful = "م" + a + F + (y ? i + "ي" : u + "و") + L1 + un; }
      else { out.fail = F + a + "ا" + T[1].c + in_; const y = !(w === "a" && L.c === "ا" && T[1].c !== "ي"); out.maful = "م" + a + F + o + T[1].c + (y ? i + "ي" : u + "و") + S + un; }
    } else {
      const act = def ? st + in_ : (kind === "s" && strong ? (() => { const y = cp(T); y[n - 2].v = "i"; y[n - 1].v = ""; return str(y); })() : st) + un;
      out.fail = "م" + u + act;
      let ps;
      if (def) ps = st + an + "ى"; else { const y = cp(form === 4 || [7, 8, 9, 10, 14].includes(form) ? T.slice(1) : T); y[y.length - 1].v = ""; ps = str(y) + un; }
      out.maful = [9, 14].includes(form) ? null : "م" + u + ps;
      const y = cp(T), end = kind === "f" ? "ء" : L.c; let md = null; const A = kind === "f" ? T[n - 2] : null;
      const l2 = (z, k, v) => { z[k].v = v; return z; };
      if (form === 2) md = kind === "f" || L.c === "ء" ? "ت" + a + T[0].c + o + T[1].c + i + (kind === "f" ? "ي" : "ء") + a + "ة" + un : "ت" + a + T[0].c + o + T[1].c + i + "ي" + L.c + un;
      if (form === 3) md = "م" + u + (kind === "f" ? T[0].c + a + "ا" + T[2].c + a + "ا" : str(cp(T).map((t, k) => (k === n - 1 ? { ...t, v: "a" } : t)))) + "ة" + un;
      if (form === 5 || form === 6 || form === 12) md = kind === "f" ? str(y.slice(0, -1).map((t, k) => (k === n - 2 ? { ...t, v: "" } : t))) + in_ : kind === "d" ? str(y.slice(0, -1)) + L.c + S + un : str(l2(y, n - 2, "u").slice(0, -1)) + L.c + un;
      if (form === 11) md = str(y) + "ة" + un;
      if (form === 4 || form === 10) {
        const c = (form === 4 ? "ء" + i : "ا" + i + "س" + o + "ت" + i), k0 = form === 4 ? 1 : 3;
        if (kind === "h") md = (form === 4 ? "ء" + i : "ا" + i + "س" + o + "ت" + i) + T[k0].c + a + "ا" + L.c + a + "ة" + un;
        else if (kind === "d") md = c + T[k0].c + o + L.c + a + "ا" + L.c + un;
        else md = c + T[k0].c + o + T[n - 2].c + a + "ا" + end + un;
      }
      if (form === 7 || form === 8) {
        const h = form === 7 ? "ا" + i + "ن" + o + T[2].c + i : str(cp(T.slice(0, T[1].s ? 2 : 3)).map((t, k, z) => (k === z.length - 1 ? { ...t, v: "i" } : t)));
        md = kind === "h" ? h + "ي" + a + "ا" + L.c + un : kind === "d" ? h + L.c + a + "ا" + L.c + un : h + T[n - 2].c + a + "ا" + end + un;
      }
      if (form === 9) md = str(T.slice(0, 2)) + T[2].c + i + L.c + a + "ا" + L.c + un;
      if (form === 14) md = str(T.slice(0, 2)) + T[2].c + i + T[3].c + o + L.c + a + "ا" + L.c + un;
      out.masdar = md && fixEnd(md);
    }
    const y1 = (T[{ 1: 0, 4: 1, 10: 3 }[form]] || {}).c === "ي", fin = (x) => x && (y1 ? seat(fixY(x)).replace(/ي\u0652ئ\u064E/g, "ي\u0652أ\u064E") : seat(fixY(x))); // أَيْأَسَ, not أَيْئَسَ
    ["past", "pres", "amr"].forEach((k) => (out[k] = out[k].map(fin))); ["fail", "maful", "masdar"].forEach((k) => out[k] && (out[k] = fin(out[k])));
    return out;
  }
  const fixEnd = (x) => x;

  /* ---- reading a dictionary entry: which verb forms it has ---- */
  const ROM = { I: 1, II: 2, III: 3, IV: 4, V: 5, VI: 6, VII: 7, VIII: 8, IX: 9, X: 10 };
  const LAT = ["", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"];
  const clean = (h) => h.replace(/[¹²³⁴~]/g, "").split(/[،,]/).map((x) => x.trim()).filter(Boolean);
  function split(b) { // the text of every form (I, II …) on its own
    const o = []; let dep = 0, ar = false, cur = "", f = 0;
    for (let k = 0; k < b.length; k++) {
      const ch = b[k]; if (ch === "⟦") ar = true; else if (ch === "⟧") ar = false;
      if (!ar && (!dep || /[;.] $/.test(b.slice(k - 2, k))) && (!k || /\s/.test(b[k - 1]))) {
        const m = b.slice(k, k + 7).match(/^(VIII|VII|VI|IV|V|IX|X|I{1,3})(?= ⟦| \(| \d\)|\s+[а-яӣӯқғҳҷё])/);
        if (m && (!k || m[1] !== "I")) { if (cur.trim()) o.push([f, cur.trim()]); f = ROM[m[1]]; cur = ""; dep = 0; k += m[1].length - 1; continue; }
      }
      if (!ar) dep = ch === "(" ? dep + 1 : ch === ")" ? Math.max(0, dep - 1) : dep;
      cur += ch;
    }
    if (cur.trim()) o.push([f, cur.trim()]);
    return o;
  }
  const strip = (w) => w.replace(/[\u064B-\u0652\u0670]/g, "").replace(/[أإؤئء]/g, "ء").replace(/آ/g, "ءا");
  /** root letters of a form I verb */
  function root1(past, mv, masdar, given) {
    const T = parse(tidy(past)); if (!T) return "";
    if (given) { const g = strip(given); if (g.length === 3 && g[0] === T[0].c && !/ا/.test(g)) return g; }
    const c = T.map((t) => t.c), n = c.length, m = (masdar || []).map(strip);
    if (n === 2 && T[1].s) return c[0] + c[1] + c[1];
    if (n !== 3) return "";
    if (c[1] === "ا") c[1] = mv === "u" ? "و" : mv === "i" ? "ي" : m.some((x) => x[1] === "ي") ? "ي" : "و";
    if (c[2] === "ا") c[2] = c[1] === "ي" ? "ي" : "و"; if (c[2] === "ى") c[2] = "ي";
    return c.join("");
  }
  const CY = { "a": "a", "y": "u", "а": "a", "у": "u", "и": "i" };
  /** [{form, past, mv, vowels, masdar[], root, text}] of an entry, or [] when it is not a verb */
  function forms(h, b0, given) {
    const b = b0.replace(/[‹›]/g, "").replace(/^(?=\([аиу]([,/ ]+[аиу])*\) ⟦)/, "I "), hw = clean(h), out = [], segs = split(b);
    if (!segs.some((x) => x[0])) { // quadriliteral verbs stand without a number: دَحْرَجَ, تَدَحْرَجَ
      const T = /\u064E$/.test(hw[0] || "") && parse(hw[0]); if (!T) return out;
      const v = T.map((t) => t.v + (t.s ? "s" : "")).join();
      if (T[0].c !== "ء" && !T.some((t, k) => /[اى]/.test(t.c) && k < 3)) { if (v === "a,o,a,a" && T.length === 4) out.push({ form: 11, past: hw[0], text: b }); if (v === "a,a,o,a,a" && T[0].c === "ت") out.push({ form: 12, past: hw[0], text: b }); }
      if (out.length && !/( к\.|ш\.|б\.|(д|т)( |$|[;,.)]))/.test(b)) return [];
      return out;
    }
    for (const [f, t] of segs) {
      if (!f) continue;
      if (f === 1) {
        const take = (past, txt, vs, ms) => {
          let vows = [...vs].filter((x) => CY[x]).map((x) => CY[x]); const T = parse(past || ""); if (!T) return;
          if (/[а-я]\s*[/(,]\s*[а-я]/.test(vs) && T.length === 2 && T[1].s) vows = vows.slice(1); // شَجَّ (а,у): first the vowel of the past, then of the present
          const w = strip(past); if (w === "رءى") vows = ["a"]; if (!vows.length && (w === "جزى" || w === "تاه")) vows = ["i"]; if (w === "وقع") vows = ["a"];
          if (!vows.length && T.length === 3 && T[1].v === "u") vows = ["u"];
          const masdar = ms.flatMap((x) => clean(x)).filter((x) => /[\u064B-\u064D]$|[اى]$|ة$/.test(x) && !/ /.test(x));
          out.push({ form: 1, past, mv: vows[0] || "", vows: [...new Set(vows)], masdar, root: root1(past, vows[0], masdar, given), text: txt });
        };
        const x = t.replace(/^\(⟦[^⟧]*⟧\)\s*/, ""), m = x.match(/^(\([аиуa][^)⟦]*\)(?:\s*ё\s*\([^)]*\))?)?\s*((?:⟦[^⟧]*⟧[,،]?\s*(?:ё\s*)?)*)/);
        const ms = m ? [...m[2].matchAll(/⟦([^⟧]*)⟧/g)].map((q) => q[1]) : [];
        const past = hw.find((w) => /[\u064Eىا]$/.test(w));
        if (past) take(past, x, (m && m[1]) || "", ms); else if (ms[0] && /[\u064Eىا]$/.test(ms[0])) { const q = x.match(/^⟦([^⟧]*)⟧\s*(\([^)]*\))?\s*(?:⟦([^⟧]*)⟧)?/); take(clean(q[1])[0], x, q[2] || "", q[3] ? [q[3]] : []); }
        for (const q of x.matchAll(/⟦([^⟧~ ]*\u064E|[^⟧~ ]*ى)⟧\s*[²³]?\s*(\([аиу](?:\s*[,/]\s*[аиу])*\))\s*(?:⟦([^⟧]*)⟧)?/g)) if (q[1] !== past) take(q[1], "", q[2], q[3] ? [q[3]] : []);
      } else {
        const m = t.match(/^⟦([^⟧]*)⟧/), past = m ? clean(m[1])[0] : clean(h)[0];
        if (past) out.push({ form: f, past, text: t });
      }
    }
    return out;
  }
  /** the printed past tense without slips of the type: a space inside, a lost fatha, لاَ for لَا */
  function tidy(w) {
    if (typeof w !== "string") return "";
    w = w.replace(/\s+/g, "").replace(/\u064Eا\u064E(?=.)/g, "\u064Eأ\u064E").replace(/\u0651\u064E?ي\u064E$/, "\u0651\u064Eى").replace(/^اَ/, "أَ").replace(/^إِ(?=.\u0652|.\u0651)/, "اِ").replace(/([\u0621-\u063A\u0641-\u064A])ا\u064E/g, "$1\u064Eا").replace(/\u064Eي$/, "\u064Eى").replace(/^ا(?=[نستمحخهشطكلقجدرزصضعغفبو]\u0652|[تطدذظزث]\u0651)/, "ا\u0650").replace(/^أ(?![\u064B-\u0652])/, "أ\u064E");
    w = w.replace(/([\u0628-\u063A\u0641-\u064Aأإؤئء])(\u0651?)(?=[اى])/g, "$1$2\u064E").replace(/([\u0621-\u0626\u0628-\u063A\u0641-\u0648])(\u0651?)$/, "$1$2\u064E").replace(/\u0651\u0650?ى\u0651$/, "\u0651\u064Eى").replace(/([\u0628-\u064A])\u064E?ى\u0651$/, "$1\u0651\u064Eى");
    return w;
  }
  /** conjugates what forms() found; a wrong number in the book (VI for IV) is corrected by the shape of the word */
  function run(f) {
    const p = tidy(f.past); if (!p) return null;
    if (f.form === 1) { const c = f.mv && conj(1, p, f.mv, f.root); if (c) return c; if (parse(p) && parse(p).length <= 3) return null; }
    else { const c = conj(f.form, p); if (c) return c; }
    const hit = [2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 14].map((k) => conj(k, p)).filter(Boolean);
    return hit.length === 1 ? hit[0] : null;
  }
  const trans = (t) => /ро[;,.) ]|ро$/.test(t || "");
  const api = { conj, parse, seat, strip, clean, split, forms, run, tidy, trans, LAT, PERSONS: ["هُوَ", "هُمَا", "هُمْ", "هِيَ", "هُمَا", "هُنَّ", "أَنْتَ", "أَنْتُمَا", "أَنْتُمْ", "أَنْتِ", "أَنْتُمَا", "أَنْتُنَّ", "أَنَا", "نَحْنُ"] };
  if (typeof module !== "undefined") module.exports = api; else root.Sarf = api;
})(typeof window !== "undefined" ? window : globalThis);
