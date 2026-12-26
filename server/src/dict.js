// «Луғатҷӯ»: the words of all lessons (LEX) as one dictionary. Same word from several lessons = one entry with all its meanings.
import { LEX } from "./nahw.js";
import { WORDS } from "./words.js";
const HAR = /[\u064B-\u0652\u0670\u0640]/g;
const keyOf = (w) => w.trim().replace(/^ال(?=[ء-ي])/, "").replace(/^([ء-ي])\u0651/, "$1").replace(/^([ء-ي])([\u064E\u064F\u0650])\u0651/, "$1$2").replace(/[\u064B-\u0650\u0652]+$/, "").replace(/([\u064B-\u0650\u0652])\u0651/g, "\u0651$1").replace(/\u0651[\u064B-\u0650]?$/, "\u0651");
let CACHE = null;
/** [[arabic, [meaning, …]], …] in alphabetical order */
export function dict() {
  if (CACHE) return CACHE;
  const by = new Map();
  for (const [ar, tj] of [...LEX, ...WORDS]) {
    const forms = ar.split("،").map((x) => x.trim()).filter(Boolean);
    const k = forms.length > 2 ? forms.slice(0, 2).map(keyOf).join("|") : keyOf(forms[0] || ar);
    const e = by.get(k);
    if (!e) { by.set(k, [ar, [tj]]); continue; }
    if (forms.length > e[0].split("،").length) e[0] = ar;
    if (!e[1].includes(tj)) e[1].push(tj);
  }
  const plain = (s) => s.replace(HAR, "").replace(/^ال(?=[ء-ي])/, "").replace(/[أإآٱ]/g, "ا");
  CACHE = [...by.values()].map((e) => [plain(e[0]), e]).sort((a, b) => (a[0] < b[0] ? -1 : a[0] > b[0] ? 1 : 0)).map((x) => x[1]);
  return CACHE;
}
