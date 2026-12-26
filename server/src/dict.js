// «Луғатҷӯ»: the words of all lessons (LEX) as one dictionary. Same word from several lessons = one entry with all its meanings.
import { LEX } from "./nahw.js";
import { WORDS } from "./words.js";
import { FULL } from "./full.js";
const HAR = /[\u064B-\u0652\u0670\u0640]/g;
const LA = (w) => w.replace(/\u0627\u064E/g, (m, at, all) => (all[at - 1] === "ل" ? "\u064E\u0627" : m)); // «لاَ» and «لَا» are the same
const noAl = (w) => w.replace(/^اَ?ل\u0652?\u0650?(?=[ء-ي][\u064B-\u0652]*[ء-ي])/, "");
const keyOf = (w, verb) => { w = LA(w.trim()); if (!verb) w = noAl(w).replace(/^([ء-ي])\u0651/, "$1").replace(/^([ء-ي])([\u064E\u064F\u0650])\u0651/, "$1$2"); return w.replace(/[\u064B-\u0650\u0652]+$/, "").replace(/([\u064B-\u0650\u0652])\u0651/g, "\u0651$1").replace(/\u0651[\u064B-\u0650]?$/, "\u0651"); };
const DROP = new Set(["اِنْسَانٌ", "الِاسْمُ، (الْأَسْمَاءُ)", "الْأُرْزُ"]); // other spellings of a word that is here already
const formsOf = (ar) => ar.split("،").map((x) => x.trim()).filter(Boolean);
const isVerb = (f) => f.length > 2 && !f[1].startsWith("(");
const key = (f) => isVerb(f) ? f.slice(0, 2).map((x) => keyOf(x, true)).join("|") : keyOf(f[0]);
let CACHE = null;
/** [[arabic, [meaning, …]], …] in alphabetical order */
export function dict() {
  if (CACHE) return CACHE;
  const by = new Map();
  for (const [ar, tj] of [...LEX, ...WORDS]) {
    if (DROP.has(ar)) continue;
    const forms = formsOf(ar), k = key(forms);
    const e = by.get(k);
    if (!e) { by.set(k, [ar, [tj]]); continue; }
    if (forms.length > e[0].split("،").length) e[0] = ar;
    if (!e[1].includes(tj)) e[1].push(tj);
  }
  // completed entries: forms, meaning, note and phrases come from FULL
  for (const [ar, tj, note = "", ph = []] of FULL) by.set(key(formsOf(ar)), ph.length ? [ar, [tj], note, ph] : note ? [ar, [tj], note] : [ar, [tj]]);
  // a past tense alone («أَكَلَ — хӯрд») is dropped when the full verb is there
  const past = new Set([...by.values()].map((e) => formsOf(e[0])).filter(isVerb).map((f) => f[0]));
  for (const [k, e] of by) if (formsOf(e[0]).length === 1 && past.has(e[0])) by.delete(k);
  // a meaning that says nothing more than another one of the same word is left out
  const parts = (m) => m.split(/[,;]/).map((x) => x.trim().toLowerCase()).filter(Boolean);
  for (const e of by.values()) if (e[1].length > 1) {
    const P = e[1].map(parts);
    e[1] = e[1].filter((_, i) => !P.some((q, j) => j !== i && P[i].every((x) => q.includes(x)) && (q.length > P[i].length || j < i)));
  }
  const plain = (s) => s.replace(HAR, "").replace(/^ال(?=[ء-ي])/, "").replace(/[أإآٱ]/g, "ا");
  CACHE = [...by.values()].map((e) => [plain(e[0]), e]).sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0)).map((x) => x[1]);
  return CACHE;
}
