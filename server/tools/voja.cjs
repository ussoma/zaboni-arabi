/* Маълумоти иловагии «Вожаҷӯ»: реша, вазн, навъ ва мавзӯи ҳар калима → public/app/voja.json. Run after any change of lughat*.json: node server/tools/voja.cjs */
const fs = require("fs"), path = require("path"), D = path.join(__dirname, "../public/app/");
const m = { exports: {} }; new Function("module", fs.readFileSync(D + "sarf.js", "utf8"))(m); const S = m.exports;
let A = []; for (let v = 1; v <= 7; v++) { const d = JSON.parse(fs.readFileSync(D + (v === 1 ? "lughat.json" : `lughat${v}.json`))), b = A.length; d.forEach((e) => { e.r += b; A.push(e); }); }
const a = "\u064E", u = "\u064F", i = "\u0650", o = "\u0652", SH = "\u0651";
// nouns: the template with ف ع ل; the end vowel is dropped before comparing
const N = `فَعْلٌ فِعْلٌ فُعْلٌ فَعَلٌ فَعِلٌ فَعُلٌ فُعُلٌ فِعَلٌ فُعَلٌ فَعْلَةٌ فِعْلَةٌ فُعْلَةٌ فَعَلَةٌ فَعِلَةٌ فُعَلَةٌ فَعَالٌ فِعَالٌ فُعَالٌ فَعَالَةٌ فِعَالَةٌ فُعَالَةٌ فَعِيلٌ فُعَيْلٌ فَعِيلَةٌ فَعُولٌ فُعُولٌ فُعُولَةٌ فَعُولَةٌ
فَاعِلٌ فَاعِلَةٌ فَاعُولٌ فَاعُولَةٌ فَاعَلٌ فَعَّالٌ فَعَّالَةٌ فُعَّالٌ فُعَّالَةٌ فَعَّلٌ فُعَّلٌ فِعِّيلٌ فَعُّولٌ مَفْعُولٌ مَفْعُولَةٌ مَفْعَلٌ مَفْعِلٌ مَفْعَلَةٌ مَفْعِلَةٌ مَفْعُلَةٌ مِفْعَلٌ مِفْعَلَةٌ مِفْعَالٌ مِفْعِيلٌ
أَفْعَلُ أَفْعَلٌ فَعْلَاءُ فُعْلَى فَعْلَى فَعْلَانُ فَعْلَانٌ فُعْلَانٌ فِعْلَانٌ فَعَلَانٌ فَعْلِيٌّ فِعْلِيٌّ فُعْلِيٌّ فَعَلِيٌّ فِعَالِيٌّ فَعِيلِيٌّ فَاعِلِيٌّ فَعْلِيَّةٌ فَاعِلِيَّةٌ
تَفْعِيلٌ تَفْعِيلَةٌ تَفْعِلَةٌ تَفْعَالٌ مُفَاعَلَةٌ إِفْعَالٌ تَفَعُّلٌ تَفَاعُلٌ اِنْفِعَالٌ اِفْتِعَالٌ اِفْعِلَالٌ اِسْتِفْعَالٌ
مُفَعِّلٌ مُفَعَّلٌ مُفَعِّلَةٌ مُفَعَّلَةٌ مُفَاعِلٌ مُفَاعَلٌ مُفْعِلٌ مُفْعَلٌ مُفْعِلَةٌ مُفْعَلَةٌ مُتَفَعِّلٌ مُتَفَعَّلٌ مُتَفَاعِلٌ مُنْفَعِلٌ مُفْتَعِلٌ مُفْتَعَلٌ مُفْعَلٌّ مُسْتَفْعِلٌ مُسْتَفْعَلٌ
فَعَائِلُ فَوَاعِلُ مَفَاعِلُ مَفَاعِيلُ أَفْعَالٌ أَفْعِلَةٌ أَفَاعِلُ فَعْلَلٌ فَعْلَلَةٌ فُعْلُلٌ فِعْلِلٌ فُعْلُولٌ فِعْلَالٌ مُفَعْلِلٌ مُفَعْلَلٌ`.split(/\s+/);
const VW = { 1: "", 2: "فَعَّلَ", 3: "فَاعَلَ", 4: "أَفْعَلَ", 5: "تَفَعَّلَ", 6: "تَفَاعَلَ", 7: "اِنْفَعَلَ", 8: "اِفْتَعَلَ", 9: "اِفْعَلَّ", 10: "اِسْتَفْعَلَ", 11: "فَعْلَلَ", 12: "تَفَعْلَلَ", 14: "اِفْعَلَلَّ" };
const V1 = { a: "فَعَلَ", i: "فَعِلَ", u: "فَعُلَ" };
const W = [...N, "فَعَلَ", "فَعِلَ", "فَعُلَ", ...Object.values(VW).filter(Boolean)];
const nrm = (w) => w.replace(/[¹²³⁴~ ]/g, "").replace(/ا\u064E/g, a + "ا").replace(/([\u0621-\u064A])\u064E\u064E/g, "$1" + a).replace(/([\u064B-\u0650])\u0651/g, SH + "$1").replace(/آ/g, "أَا").replace(/ى(?=[\u064B-\u0652])/g, "ي");
const toks = (w) => { w = nrm(w).replace(/[\u064B-\u0650]$/, ""); const T = S.parse(w); if (T) T.forEach((t, k) => { if (/[اوي]/.test(t.c) && t.v === "o" && k && /[وي]/.test(t.c) && !((t.c === "و" && T[k - 1].v === "u") || (t.c === "ي" && T[k - 1].v === "i"))) return; if (/[وي]/.test(t.c) && t.v === "o") t.v = ""; if (/[وي]/.test(t.c) && !t.v && k && k < T.length - 1 && T[k - 1].v === "a") t.v = "o"; }); return T; };
const TP = N.map((n) => ({ n, T: toks(n) })), byLen = new Map(); TP.forEach((t) => byLen.set(t.T.length, (byLen.get(t.T.length) || []).concat([t])));
const RAD = { ف: 0, ع: 1, ل: 2 };
function match(T, P) {
  const r = []; let l = 0;
  for (let k = 0; k < T.length; k++) {
    const x = T[k], y = P.T[k]; if (x.s !== y.s) return null;
    if (y.c in RAD) { let q = RAD[y.c]; if (q === 2) q += l++; if (/[اىة]/.test(x.c)) return null; if (r[q] && r[q] !== x.c) return null; r[q] = x.c; } else if (x.c !== y.c) return null;
    if (k < T.length - 1 && x.v !== y.v) return null;
    if (k === T.length - 1 && x.v !== y.v && !(y.c in RAD || y.c === "ة")) return null;
  }
  const root = r.join(""); if (/لل/.test(P.n.replace(/[\u064B-\u0652]/g, "")) || P.n === "مُفْعَلٌّ" || P.n === "اِفْعِلَالٌ") return P.n === "اِفْعِلَالٌ" ? (r[2] === r[3] ? r.slice(0, 3).join("") : null) : root;
  return root;
}
const F = A.map((e) => S.forms(e.h, e.b, e.k));
const vr = new Set(), fam = new Map();
A.forEach((e, k) => { const f = F[k].find((x) => x.root) || null; let r = f && f.root;
  if (!r && F[k].length) { const g = F[k][0], c = S.run(g); if (g.form === 11 || g.form === 12) r = S.parse(S.tidy(g.past)).map((t) => t.c).slice(g.form === 12 ? 1 : 0).join(""); else if (c) { const h = S.strip(S.clean(e.h)[0] || ""); if (h.length === 3 && !/ا/.test(h)) r = h; } }
  F[k].root = r || ""; if (r) { vr.add(r); fam.set(e.r, (fam.get(e.r) || new Set()).add(r)); } });
const cand = A.map((e, k) => {
  if (F[k].length) return null; const w = (S.clean(e.h)[0] || ""); if (!w || / /.test(w) || !/[\u064B-\u0650ىء]$/.test(w)) return []; const T = toks(w); if (!T) return [];
  if (T.length <= 3 && T[1] && T[1].s && !T[0].s && T[0].v && !/[اىة]/.test(T[0].c + T[1].c) && (T.length === 2 || (T[2].c === "ة" && T[1].v === "a"))) return [["ف" + { a, u, i, o }[T[0].v] + "عْلَ".slice(0, 3) + (T.length === 3 ? a + "ة" : "") + "\u064C", T[0].c + T[1].c + T[1].c]]; // رَبٌّ, قُوَّةٌ
  return (byLen.get(T.length) || []).map((P) => { const r = match(T, P); return r && [P.n, r]; }).filter(Boolean);
});
const cnt = new Map(); cand.forEach((c) => c && c.length === 1 && cnt.set(c[0][1], (cnt.get(c[0][1]) || 0) + 1));
const PLAIN = /^[\u0641][\u064B-\u0652]/; // templates that begin with the first root letter
const R = [], WI = [], PO = [];
A.forEach((e, k) => {
  if (F[k].length) { R[k] = F[k].root; const f = F[k][0], t = S.parse(S.tidy(f.past)), c = S.run(f); WI[k] = W.indexOf(f.form === 1 ? (t && t.length === 3 && !/[اى]/.test(t[1].c) ? V1[t[1].v] : t && t[1] && t[1].s ? "فَعَلَ" : t ? "فَعَلَ" : "") : VW[(c || f).form]); PO[k] = 1; return; }
  const c = cand[k], g = fam.get(e.r) || new Set(); let hit = c.find((x) => g.has(x[1])) || c.find((x) => vr.has(x[1])) || null;
  if (!hit) hit = c.find((x) => PLAIN.test(x[0]) && (x[1].length === 4 || cnt.get(x[1]) > 1)) || null;
  let root = hit ? hit[1] : ""; const h0 = S.strip(S.clean(e.h)[0] || "");
  if (!root) for (const x of g) { let p = 0; for (const ch of h0) if (ch === x[p]) p++; if (p === x.length) { root = x; break; } }
  R[k] = root; WI[k] = hit ? W.indexOf(hit[0]) : -1;
  PO[k] = /[\u064B-\u064D]\s*[¹²³⁴]?$|ةُ?$|اءُ$|[^\u064E]ى$/.test((S.clean(e.h)[0] || "")) || /^‹(з\. |ҷом\. )?ҷ\./.test(e.b) ? 2 : /ҳарф(и|у) (?!нахуст|алиф)/.test(e.b.slice(0, 60)) && h0.length < 6 ? 3 : 0;
});
const TOP = { "Қуръон": "Қуръон", "Дин": "дин", "Фиқҳ": "фиқҳ", "Зарбулмасалҳо": "зарб|мақ", "Дастури забон": "даст", "Адабиёт": "адш", "Тиб": "тиб", "Андоми инсон": "андш", "Гиёҳҳо": "гиёш", "Ҳайвонот": "ҷонвш", "Ситораҳо": "ситш", "Таърих": "таър", "Ҳуқуқ": "ҳуқ", "Иқтисод": "иқт", "Низомӣ": "низом", "Фалсафа": "фалс", "Риёзиёт": "риёз", "Физика": "физ", "Химия": "хим", "Техника": "тех", "Варзиш": "варз", "Шоҳмот": "шоҳм", "Мусиқӣ": "мус" };
const t = {}; for (const [n, x] of Object.entries(TOP)) { const re = n === "Қуръон" ? /‹[( ]*Қуръон/ : new RegExp(`‹(?:[^›]*[ ,(])?(?:${x})(?=[.,› ])`); t[n] = A.map((e, k) => (re.test(e.b) ? k : -1)).filter((k) => k >= 0); }
// words of the day: frequent words, the meaning is the dictionary's
const DAY = "أَرْضٌ سَمَاءٌ كِتَابٌ عِلْمٌ بَيْتٌ بَابٌ مَاءٌ قَلَمٌ دَرْسٌ مَدْرَسَةٌ طَالِبٌ مُعَلِّمٌ قَلْبٌ رُوحٌ نَفْسٌ عَيْنٌ رَأْسٌ لِسَانٌ أُذُنٌ أَنْفٌ كَلِمَةٌ جُمْلَةٌ سُؤَالٌ جَوَابٌ صَبْرٌ شُكْرٌ حَقٌّ عَدْلٌ رَحْمَةٌ سَلَامٌ شَمْسٌ قَمَرٌ نَجْمٌ لَيْلٌ نَهَارٌ صَبَاحٌ مَسَاءٌ شَهْرٌ سَنَةٌ سَاعَةٌ وَقْتٌ زَمَنٌ مَكَانٌ طَرِيقٌ مَدِينَةٌ قَرْيَةٌ بَحْرٌ جَبَلٌ شَجَرَةٌ وَرْدٌ زَهْرَةٌ ثَمَرٌ خُبْزٌ لَبَنٌ لَحْمٌ عَسَلٌ مِلْحٌ مَلِكٌ عَبْدٌ رَجُلٌ اِمْرَأَةٌ طِفْلٌ وَلَدٌ بِنْتٌ أَبٌ أُمٌّ أَخٌ أُخْتٌ صَدِيقٌ جَارٌ ضَيْفٌ طَعَامٌ شَرَابٌ ثَوْبٌ قَمِيصٌ مَسْجِدٌ صَلَاةٌ صَوْمٌ زَكَاةٌ حَجٌّ دُعَاءٌ ذِكْرٌ خَيْرٌ شَرٌّ نُورٌ ظُلْمَةٌ حَيَاةٌ مَوْتٌ جَنَّةٌ نَارٌ دُنْيَا آخِرَةٌ كَبِيرٌ صَغِيرٌ طَوِيلٌ قَصِيرٌ جَدِيدٌ قَدِيمٌ جَمِيلٌ قَرِيبٌ بَعِيدٌ سَرِيعٌ ثَقِيلٌ خَفِيفٌ قَوِيٌّ ضَعِيفٌ عَالِمٌ جَاهِلٌ صَادِقٌ كَاذِبٌ كَرِيمٌ حَكِيمٌ فَقِيرٌ غَنِيٌّ مَرِيضٌ صِحَّةٌ طَبِيبٌ دَوَاءٌ سُوقٌ مَالٌ عَمَلٌ خَبَرٌ لُغَةٌ قِصَّةٌ فِكْرٌ عَقْلٌ حُبٌّ خَوْفٌ فَرَحٌ حُزْنٌ ضَحِكٌ سَفَرٌ رِيحٌ مَطَرٌ ثَلْجٌ حَدِيدٌ ذَهَبٌ فِضَّةٌ خَشَبٌ حَجَرٌ كَلْبٌ حِصَانٌ أَسَدٌ طَائِرٌ سَمَكٌ غَنَمٌ جَمَلٌ".split(" ");
const nk = (w) => nrm(w).replace(/[\u064B-\u0650]$/, "").replace(/\u0652/g, ""), ix = new Map(); A.forEach((e, k) => S.clean(e.h).forEach((w) => { const q = nk(w); if (!ix.has(q)) ix.set(q, k); }));
const d = [...new Set(DAY.map((w) => ix.get(nk(w))).filter((k) => k !== undefined))];
const out = { n: A.length, w: W, r: R.join(","), wi: WI, po: PO.join(""), t, d };
fs.writeFileSync(D + "voja.json", JSON.stringify(out));
console.log({ words: A.length, verbs: PO.filter((x) => x === 1).length, nouns: PO.filter((x) => x === 2).length, root: R.filter(Boolean).length, wazn: WI.filter((x) => x >= 0).length, day: d.length, dayMiss: DAY.filter((w) => !ix.has(nk(w))).join(" ") });
console.log(Object.entries(t).map(([k, x]) => k + ":" + x.length).join(" "));
if (process.argv[2]) for (let k = 7; k < A.length; k += Math.floor(A.length / +process.argv[2])) console.log(A[k].h, "|", R[k], "|", W[WI[k]] || "-", "|", PO[k], "|", A[k].b.replace(/[⟦⟧‹›]/g, "").slice(0, 40));
