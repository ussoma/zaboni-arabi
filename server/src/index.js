// Сервери «Забони Арабӣ» — Cloudflare Worker + Durable Object (маълумот, корбарон) + R2 (аудио)
//
// Everything except static files is handled inside one Durable Object ("Store"):
//   • content  – books (chapters), lessons, materials, questions: one JSON document (key "content")
//   • SQLite   – users, sessions, progress, test attempts, active days
// Lesson access, listening, materials and tests are all checked here on the server,
// so a learner cannot unlock lessons by changing anything on the phone or in the browser.
//
// Learner API (header  Authorization: Bearer <token>):
//   POST /api/auth/register {name,username,password,avatar}   POST /api/auth/login {username,password}
//   POST /api/auth/logout    GET /api/me    PUT /api/me {name?,avatar?,old_password?,new_password?}
//   GET  /api/books          GET /api/lessons/:id
//   POST /api/lessons/:id/listen {from,to,pos}   POST /api/lessons/:id/material   POST /api/lessons/:id/quiz {answers:[i..]}
//   GET  /api/leaderboard    GET /audio/:key  (Bearer header or ?t=token)
// Admin API (header  X-Admin-Key: <ADMIN_PASSWORD>): see admin() below.

import { DurableObject } from "cloudflare:workers";
import * as Verbs from "./verbs.js";
import * as Drills from "./drills.js";
import { dict } from "./dict.js";
import { REVIEW } from "./review.js";

const KEY = "content";
// One stored value may not exceed 2 MB, so the content is kept as JSON in parts: "content:head" + "content:part:N".
// The single value under KEY is the old copy from before the split; it is only read when there is no head yet.
const HEAD = "content:head", PART = "content:part:", PART_BYTES = 1000000;
const BUCKET = 10;          // seconds of audio per listening bucket
const LISTEN_NEEDED = 0.9;  // share of buckets that must really be heard
const AVATARS = Array.from({ length: 16 }, (_, i) => `a${i + 1}`);
// the order in which the books are studied
const BOOK_ORDER = ["Амсила", "Бидон", "Муқаддимот", "Мутавассита", "Оҷуррумия", "Қасасу", "Мадинаҳ", "Дурусу Наҳвия", "Байна Ядайк", "Мабдаул", "Қавоидул", "Қатру", "Дурусул Бало"];
const BOOKS = ["Амсила", "Бидон", "Муқаддимотӣ", "Мутавассита"];
const APP_TITLE = "Забони Арабӣ";

const JSON_HEADERS = { "content-type": "application/json; charset=utf-8" };
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,PUT,DELETE,OPTIONS",
  "access-control-allow-headers": "content-type,x-admin-key,x-duration,authorization,range,x-lang",
  "access-control-expose-headers": "content-length,content-range,accept-ranges",
};
const json = (data, status = 200, extra = {}) =>
  new Response(JSON.stringify(data), { status, headers: { ...JSON_HEADERS, ...CORS, "cache-control": "no-store", ...extra } });
const err = (msg, status = 400) => json({ error: msg }, status);
const nowS = () => Math.floor(Date.now() / 1000);
const dayOf = (t) => new Date((t + 5 * 3600) * 1000).toISOString().slice(0, 10); // Asia/Dushanbe
const clampPct = (v) => { const n = Math.round(Number(v)); return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : 70; };
const STATUSES = ["published", "hidden", "locked"];

function safeEqual(a, b) {
  const enc = new TextEncoder();
  const x = enc.encode(String(a)), y = enc.encode(String(b));
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] || 0) ^ (y[i] || 0);
  return diff === 0;
}
const hex = (buf) => [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
const randHex = (n) => hex(crypto.getRandomValues(new Uint8Array(n)));
async function sha256(s) { return hex(await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s))); }
async function hashPassword(password, salt) {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits({ name: "PBKDF2", hash: "SHA-256", salt: new TextEncoder().encode(salt), iterations: 20000 }, key, 256);
  return hex(bits);
}

function cleanQuestions(list) {
  if (!Array.isArray(list)) throw new Error("Формати нодуруст");
  return list.map((q, i) => {
    const text = String(q.text || "").trim();
    const options = (Array.isArray(q.options) ? q.options : []).map((o) => String(o).trim()).filter(Boolean);
    const correct = Number(q.correct);
    if (!text) throw new Error(`Саволи ${i + 1}: матн холӣ аст`);
    if (options.length < 2) throw new Error(`Саволи ${i + 1}: камаш 2 ҷавоб лозим аст`);
    if (!(correct >= 0 && correct < options.length)) throw new Error(`Саволи ${i + 1}: ҷавоби дурустро қайд кунед`);
    if (options.length > 10) throw new Error(`Саволи ${i + 1}: аз 10 ҷавоб зиёд набошад`);
    const explanation = String(q.explanation || "").trim().slice(0, 2000);
    return explanation ? { text, options, correct, explanation } : { text, options, correct };
  });
}
const KINDS = ["audio", "video", "pdf", "text"];
const KIND_NAMES = { audio: "аудио", video: "видео", pdf: "PDF", text: "матн" };
const kindOf = (l) => (KINDS.includes(l.kind) ? l.kind : "audio");
/** questions the learner sees (none when the test is hidden) */
const qsOf = (l) => (l.quiz_hidden ? [] : l.questions || []);
/** the lesson's main content is in place (needed for publishing) */
function hasMain(l) {
  const k = kindOf(l);
  if (k === "audio") return !!l.audio_key;
  if (k === "text") return !!(l.material || "").trim();
  if (!l.media_key) return false;
  return k === "video" ? String(l.media_type || "").startsWith("video/") : l.media_type === "application/pdf";
}
const fileUrl = (key) => (key ? `/file/${key}` : null);
/** «Мадина 1» + «Дарси 1 · …» → «Мадина 1 - Дарси 01 · ….m4a»: no vowel signs, at most ~200 bytes (the same rule as in the Android app) */
const audioName = (book, title, key) => {
  let s = `${book} - ${title.replace(/^Дарси (\d)(?!\d)/, "Дарси 0$1")}`.replace(/[\u0610-\u061A\u064B-\u065F\u0670\u0640]/g, "").replace(/[\\/:*?"<>|\u0000-\u001f]/g, " ").replace(/\s+/g, " ").trim();
  while (new TextEncoder().encode(s).length > 200) s = s.slice(0, -1);
  return s.replace(/[\s.,;·]+$/, "") + "." + key.split(".").pop();
};
const FILE_KINDS = ["video", "audio", "doc", "extra"];
const ALLOWED = /^(audio\/|video\/|image\/|application\/pdf|text\/plain|application\/(msword|vnd\.openxmlformats|vnd\.ms-|vnd\.oasis|zip|epub|octet-stream))/;
const EXT2 = { "video/mp4": "mp4", "video/webm": "webm", "video/quicktime": "mov", "video/x-matroska": "mkv", "application/pdf": "pdf", "image/jpeg": "jpg", "image/png": "png", "image/webp": "webp",
  "text/plain": "txt", "application/msword": "doc", "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "docx", "application/vnd.openxmlformats-officedocument.presentationml.presentation": "pptx",
  "application/zip": "zip", "application/epub+zip": "epub" };

const EXT = { "audio/mpeg": "mp3", "audio/mp4": "m4a", "audio/x-m4a": "m4a", "audio/aac": "aac", "audio/ogg": "ogg", "audio/wav": "wav", "audio/x-wav": "wav", "audio/webm": "webm", "audio/flac": "flac", "audio/x-flac": "flac", "audio/opus": "opus", "audio/amr": "amr", "audio/3gpp": "3gp" };

export class Store extends DurableObject {
  constructor(ctx, env) {
    super(ctx, env);
    this.sql = ctx.storage.sql;
    this.sql.exec(`
      CREATE TABLE IF NOT EXISTS users (
        id INTEGER PRIMARY KEY AUTOINCREMENT, username TEXT NOT NULL UNIQUE COLLATE NOCASE,
        name TEXT NOT NULL, avatar TEXT NOT NULL DEFAULT 'a1', pass_hash TEXT NOT NULL, pass_salt TEXT NOT NULL,
        created_at INTEGER NOT NULL, last_active INTEGER NOT NULL DEFAULT 0,
        failed INTEGER NOT NULL DEFAULT 0, locked_until INTEGER NOT NULL DEFAULT 0);
      CREATE TABLE IF NOT EXISTS sessions (
        token_hash TEXT PRIMARY KEY, user_id INTEGER NOT NULL, created_at INTEGER NOT NULL, last_used INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS progress (
        user_id INTEGER NOT NULL, lesson_id INTEGER NOT NULL, buckets TEXT NOT NULL DEFAULT '',
        listened_pct REAL NOT NULL DEFAULT 0, pos REAL NOT NULL DEFAULT 0, last_hb INTEGER NOT NULL DEFAULT 0,
        material_read INTEGER NOT NULL DEFAULT 0, passed INTEGER NOT NULL DEFAULT 0, best_score INTEGER NOT NULL DEFAULT 0,
        attempts INTEGER NOT NULL DEFAULT 0, completed_at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (user_id, lesson_id));
      CREATE TABLE IF NOT EXISTS attempts (
        id INTEGER PRIMARY KEY AUTOINCREMENT, user_id INTEGER NOT NULL, lesson_id INTEGER NOT NULL,
        correct INTEGER NOT NULL, total INTEGER NOT NULL, percent INTEGER NOT NULL, passed INTEGER NOT NULL, created_at INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS activity (user_id INTEGER NOT NULL, day TEXT NOT NULL, PRIMARY KEY (user_id, day));
      CREATE TABLE IF NOT EXISTS admin_fail (ip TEXT PRIMARY KEY, count INTEGER NOT NULL, until INTEGER NOT NULL);
      CREATE TABLE IF NOT EXISTS mistakes (
        user_id INTEGER NOT NULL, lesson_id INTEGER NOT NULL, question TEXT NOT NULL, picked TEXT NOT NULL DEFAULT '', correct TEXT NOT NULL,
        times INTEGER NOT NULL DEFAULT 1, fixed INTEGER NOT NULL DEFAULT 0, at INTEGER NOT NULL, PRIMARY KEY (user_id, lesson_id, question));
      CREATE INDEX IF NOT EXISTS idx_attempts_user ON attempts(user_id, created_at);
    `);
    for (const col of ["first_hb INTEGER NOT NULL DEFAULT 0", "credited REAL NOT NULL DEFAULT 0"]) {
      try { this.sql.exec(`ALTER TABLE progress ADD COLUMN ${col}`); } catch { /* already there */ }
    }
    try { this.sql.exec("ALTER TABLE users ADD COLUMN device_hash TEXT"); } catch { /* already there */ }
    this.sql.exec("CREATE INDEX IF NOT EXISTS idx_users_device ON users(device_hash)");
  }

  /** A full copy of learners' data (accounts, progress, test results, activity) and of the content, kept in R2 under backups/.
   *  Made every day and before every risky change (deleting or merging accounts). Nothing is ever restored automatically. */
  async backup(reason) {
    const all = (q) => this.sql.exec(q).toArray();
    const snap = { made_at: nowS(), reason, users: all("SELECT * FROM users"), progress: all("SELECT * FROM progress"),
      attempts: all("SELECT * FROM attempts"), activity: all("SELECT * FROM activity"), mistakes: all("SELECT * FROM mistakes"), content: await this.readDb() };
    const day = new Date().toISOString().slice(0, 10);
    const key = `backups/${day}/${new Date().toISOString().replace(/[:.]/g, "-")}-${String(reason).replace(/[^\w-]/g, "_").slice(0, 40)}.json`;
    await this.env.AUDIO.put(key, JSON.stringify(snap), { httpMetadata: { contentType: "application/json" } });
    return { key, users: snap.users.length, progress: snap.progress.length, attempts: snap.attempts.length };
  }

  // ---------- content ----------
  async readDb() {
    let db = await this.readParts() || await this.ctx.storage.get(KEY);
    if (!db && this.env.DATA) db = await this.env.DATA.get(KEY, "json"); // very old KV storage
    db = db || { app_title: APP_TITLE, version: 1, next_id: 1, chapters: [] };
    if ((db.schema || 1) < 2) { this.migrate(db); await this.writeParts(db); }
    if (db.schema < 3) { // once: the learning order given by the teacher; later the admin can still move books up and down
      const fold = (t) => t.trim().toLowerCase().replace(/[ҷҹ]/g, "ч").replace(/ҳ/g, "х").replace(/қ/g, "к").replace(/ӣ/g, "и").replace(/ӯ/g, "у").replace(/ғ/g, "г");
      const rank = (c) => { const i = BOOK_ORDER.findIndex((t) => fold(c.title).startsWith(fold(t))); return i < 0 ? BOOK_ORDER.length : i; };
      db.chapters.sort((a, b) => rank(a) - rank(b));
      db.schema = 3; await this.writeParts(db);
    }
    if (!db.pdfs) db.pdfs = [];
    return db;
  }
  async writeDb(db) {
    db.version = (db.version || 0) + 1;
    await this.writeParts(db);
    return db;
  }
  async readParts() {
    const head = await this.ctx.storage.get(HEAD);
    if (!head) return null;
    const keys = Array.from({ length: head.parts }, (_, i) => PART + i);
    const got = await this.ctx.storage.get(keys);
    const all = new Uint8Array(head.bytes);
    let at = 0;
    for (const k of keys) {
      const p = got.get(k);
      if (!p || at + p.length > head.bytes) throw new Error("content parts damaged");
      all.set(p, at); at += p.length;
    }
    if (at !== head.bytes) throw new Error("content parts damaged");
    return JSON.parse(new TextDecoder().decode(all));
  }
  async writeParts(db) {
    const all = new TextEncoder().encode(JSON.stringify(db));
    const put = {};
    let n = 0;
    for (let i = 0; i < all.length; i += PART_BYTES) put[PART + n++] = all.slice(i, i + PART_BYTES);
    put[HEAD] = { parts: n, bytes: all.length };
    await this.ctx.storage.put(put); // one atomic write: head and parts change together
  }
  /** v1 -> v2: lesson status + material, the four books, app title. Keeps every existing lesson as it is. */
  migrate(db) {
    for (const c of db.chapters) for (const l of c.lessons) {
      if (!l.status) l.status = l.published ? "published" : "hidden";
      if (l.material === undefined) l.material = "";
      delete l.published;
    }
    const old = db.chapters.find((c) => c.title === "Сарфи мутавассита");
    if (old && !db.chapters.some((c) => c.title === "Мутавассита")) old.title = "Мутавассита";
    for (const t of BOOKS) if (!db.chapters.some((c) => c.title === t)) db.chapters.push({ id: db.next_id++, title: t, lessons: [] });
    const rank = (c) => { const i = BOOKS.indexOf(c.title); return i < 0 ? 100 : i; };
    db.chapters.sort((a, b) => rank(a) - rank(b));
    db.app_title = APP_TITLE;
    if (db.registration_open === undefined) db.registration_open = true;
    db.schema = 2;
  }
  findLesson(db, id) {
    for (const c of db.chapters) {
      const i = c.lessons.findIndex((l) => l.id === id);
      if (i >= 0) return { chapter: c, index: i, lesson: c.lessons[i] };
    }
    return null;
  }
  adminShape(db) {
    return {
      app_title: db.app_title, version: db.version, registration_open: db.registration_open !== false,
      pdfs: (db.pdfs || []).map((x) => ({ ...x, url: x.key ? `/pdf/${x.key}` : null })),
      chapters: db.chapters.map((c) => ({
        id: c.id, title: c.title,
        lessons: c.lessons.map((l) => ({
          id: l.id, title: l.title, description: l.description || "", material: l.material || "",
          status: l.status, published: l.status === "published",
          audio: l.audio_key ? `/audio/${l.audio_key}` : null, audio_size: l.audio_size || 0, audio_type: l.audio_type,
          duration: l.duration || 0, pass_percent: l.pass_percent ?? 70, updated_at: l.updated_at || 0,
          questions: (l.questions || []).map((q, i) => ({ id: i + 1, ...q })),
          kind: kindOf(l), task: l.task || "", max_attempts: l.max_attempts || 0, quiz_hidden: !!l.quiz_hidden,
          media: fileUrl(l.media_key), media_type: l.media_type || "", media_size: l.media_size || 0, media_name: l.media_name || "",
          cover: fileUrl(l.cover_key), has_main: hasMain(l),
          files: (l.files || []).map((x) => ({ ...x, url: fileUrl(x.key) })),
        })),
      })),
    };
  }

  // ---------- users ----------
  async auth(request) {
    const h = request.headers.get("authorization") || "";
    const url = new URL(request.url);
    const token = h.startsWith("Bearer ") ? h.slice(7).trim() : url.searchParams.get("t") || "";
    if (!token || token.length > 200) return null;
    const th = await sha256(token);
    const row = this.sql.exec("SELECT u.* FROM sessions s JOIN users u ON u.id = s.user_id WHERE s.token_hash = ?", th).toArray()[0];
    if (!row) return null;
    const t = nowS();
    if (t - (row.last_active || 0) > 300) {
      this.sql.exec("UPDATE users SET last_active = ? WHERE id = ?", t, row.id);
      this.sql.exec("UPDATE sessions SET last_used = ? WHERE token_hash = ?", t, th);
    }
    return row;
  }
  async newSession(userId) {
    const token = randHex(32);
    const t = nowS();
    this.sql.exec("INSERT INTO sessions (token_hash, user_id, created_at, last_used) VALUES (?, ?, ?, ?)", await sha256(token), userId, t, t);
    return token;
  }
  /** SQLite NOCASE ignores Cyrillic, so names are compared here. */
  nameTaken(name, exceptId = 0) {
    const n = name.toLocaleLowerCase("tg");
    return this.sql.exec("SELECT id, name FROM users").toArray().some((r) => r.id !== exceptId && r.name.toLocaleLowerCase("tg") === n);
  }
  publicUser(u) { return { id: u.id, username: u.username, name: u.name, avatar: u.avatar, created_at: u.created_at, last_active: u.last_active }; }
  markActive(userId) {
    const t = nowS();
    this.sql.exec("INSERT OR IGNORE INTO activity (user_id, day) VALUES (?, ?)", userId, dayOf(t));
    this.sql.exec("UPDATE users SET last_active = ? WHERE id = ?", t, userId);
  }
  getProgress(userId, lessonId) {
    return this.sql.exec("SELECT * FROM progress WHERE user_id = ? AND lesson_id = ?", userId, lessonId).toArray()[0] || null;
  }
  ensureProgress(userId, lessonId) {
    this.sql.exec("INSERT OR IGNORE INTO progress (user_id, lesson_id) VALUES (?, ?)", userId, lessonId);
    return this.getProgress(userId, lessonId);
  }

  /** Server-side order of lessons inside each book and which ones this learner may open. */
  lessonStates(db, userId) {
    const rows = userId ? this.sql.exec("SELECT * FROM progress WHERE user_id = ?", userId).toArray() : [];
    const prog = new Map(rows.map((r) => [r.lesson_id, r]));
    const states = new Map();
    for (const c of db.chapters) {
      let prevDone = true;
      for (const l of c.lessons) {
        if (l.status === "hidden" || (l.status === "published" && !hasMain(l))) continue;
        const p = prog.get(l.id);
        const passed = !!p?.passed;
        let state;
        if (l.status === "locked") state = "closed";
        else state = prevDone ? "open" : "locked";
        states.set(l.id, { state, passed, p });
        // the next lesson opens only when this lesson's test is passed; a lesson without a test never blocks
        prevDone = state === "open" && (passed || !qsOf(l).length);
      }
    }
    return states;
  }
  /** Listening and reading are optional: nothing blocks the test. Only the test decides whether the lesson is passed.
   *  listened/material stay true so that older app versions show the test straight away; the real numbers are in `heard`/`read`. */
  stepsDone(l, p) {
    const heard = kindOf(l) !== "audio" || !l.duration || (!!p && p.listened_pct >= LISTEN_NEEDED);
    const read = !(l.material || "").trim() || !!p?.material_read;
    return { listened: true, material: true, quiz: !qsOf(l).length || !!p?.passed, heard, read };
  }
  maybeComplete(l, userId) {
    const p = this.getProgress(userId, l.id);
    if (!p || p.passed) return;
    if (!qsOf(l).length) {
      this.sql.exec("UPDATE progress SET passed = 1, best_score = 100, completed_at = ? WHERE user_id = ? AND lesson_id = ?", nowS(), userId, l.id);
    }
  }

  stats(db, userId) {
    const total = [...this.lessonStates(db, null).values()].filter((s) => s.state !== "closed").length;
    const board = this.board(db);
    const i = board.findIndex((r) => r.id === userId);
    const me = board[i] || { points: 0, completed: 0, active_days: 0 };
    return {
      points: me.points, rank: i >= 0 ? i + 1 : null,
      completed: me.completed, total_lessons: total,
      percent: total ? Math.round((me.completed / total) * 100) : 0,
      active_days: me.active_days, avg_score: me.avg_score || 0,
    };
  }
  /** Points: per completed lesson 100 + best test score (0–100); 10 per day with real study. */
  board(db) {
    const valid = new Set();
    for (const c of db.chapters) for (const l of c.lessons) if (l.status !== "hidden") valid.add(l.id);
    const ids = [...valid].join(",") || "0";
    return this.sql.exec(`
      SELECT u.id, u.name, u.avatar, u.username, u.created_at, u.last_active,
        COALESCE(p.completed, 0) AS completed, COALESCE(p.score_sum, 0) AS score_sum, COALESCE(p.avg_score, 0) AS avg_score,
        COALESCE(a.days, 0) AS active_days,
        COALESCE(p.completed, 0) * 100 + COALESCE(p.score_sum, 0) + COALESCE(a.days, 0) * 10 AS points
      FROM users u
      LEFT JOIN (SELECT user_id, COUNT(*) AS completed, SUM(best_score) AS score_sum, ROUND(AVG(best_score)) AS avg_score
                 FROM progress WHERE passed = 1 AND lesson_id IN (${ids}) GROUP BY user_id) p ON p.user_id = u.id
      LEFT JOIN (SELECT user_id, COUNT(*) AS days FROM activity GROUP BY user_id) a ON a.user_id = u.id
      ORDER BY points DESC, completed DESC, u.created_at ASC`).toArray();
  }
  history(db, userId, limit = 30) {
    const titles = new Map();
    for (const c of db.chapters) for (const l of c.lessons) titles.set(l.id, { title: l.title, book: c.title });
    return this.sql.exec("SELECT * FROM attempts WHERE user_id = ? ORDER BY created_at DESC LIMIT ?", userId, limit).toArray()
      .map((a) => ({ ...a, passed: !!a.passed, lesson: titles.get(a.lesson_id)?.title || "—", book: titles.get(a.lesson_id)?.book || "" }));
  }

  // ---------- audio ----------
  async serveAudio(request, key) {
    const range = request.headers.get("range");
    const obj = await this.env.AUDIO.get(key, range ? { range: request.headers } : undefined);
    if (!obj) return new Response("Not found", { status: 404, headers: CORS });
    const headers = new Headers(CORS);
    obj.writeHttpMetadata(headers);
    headers.set("etag", obj.httpEtag);
    headers.set("accept-ranges", "bytes");
    headers.set("cache-control", "private, max-age=86400");
    if (key.endsWith(".pdf")) headers.set("content-type", "application/pdf");
    if (range && obj.range) {
      const offset = obj.range.offset ?? 0;
      const length = obj.range.length ?? obj.size - offset;
      headers.set("content-range", `bytes ${offset}-${offset + length - 1}/${obj.size}`);
      headers.set("content-length", String(length));
      return new Response(obj.body, { status: 206, headers });
    }
    headers.set("content-length", String(obj.size));
    return new Response(obj.body, { status: 200, headers });
  }

  // ---------- request router ----------
  async fetch(request) {
    const url = new URL(request.url);
    const path = url.pathname;
    // daily backup from the cron trigger (this path is not reachable from outside: the worker forwards only /api/, /audio/, /pdf/, /file/)
    if (path === "/__backup" && request.headers.get("x-internal") === "cron") {
      try { return json(await this.backup("daily")); } catch (e) { return err("backup failed: " + e.message, 500); }
    }
    const method = request.method;
    try {
      if (path.startsWith("/api/admin/")) return await this.admin(request, path);
      if (path.startsWith("/audio/")) {
        const key = decodeURIComponent(path.slice(7));
        if (!/^[\w.-]+$/.test(key)) return err("Нодуруст");
        const db = await this.readDb();
        const isAdmin = await this.isAdmin(request, false);
        if (!isAdmin) {
          const u = await this.auth(request);
          if (!u) return err("Аввал ворид шавед", 401);
          let lesson = null;
          for (const c of db.chapters) for (const l of c.lessons) if (l.audio_key === key) lesson = l;
          if (!lesson) return err("Ёфт нашуд", 404);
          if (this.lessonStates(db, u.id).get(lesson.id)?.state !== "open") return err("Ин дарс ҳанӯз қулф аст", 403);
        }
        const res = await this.serveAudio(request, key);
        // ?dl=1: «Зеркашӣ ба худи телефон» — the browser saves the file under the lesson's name instead of playing it
        if (url.searchParams.get("dl") === "1" && res.status < 300) {
          let name = `dars.${key.split(".").pop()}`;
          for (const c of db.chapters) for (const l of c.lessons) if (l.audio_key === key) name = audioName(c.title, l.title, key);
          res.headers.set("content-disposition", `attachment; filename="dars.${key.split(".").pop()}"; filename*=UTF-8''${encodeURIComponent(name).replace(/['()*]/g, (x) => "%" + x.charCodeAt(0).toString(16).toUpperCase())}`);
        }
        return res;
      }
      if (path.startsWith("/file/")) {
        const key = decodeURIComponent(path.slice(6));
        if (!/^[\w.-]+$/.test(key)) return err("Нодуруст");
        const db = await this.readDb();
        if (!(await this.isAdmin(request, false))) {
          const u = await this.auth(request);
          if (!u) return err("Аввал ворид шавед", 401);
          let lesson = null, cover = false;
          for (const c of db.chapters) for (const l of c.lessons) {
            if (l.cover_key === key) { lesson = l; cover = true; }
            if (l.media_key === key || (l.files || []).some((x) => x.key === key)) lesson = l;
          }
          if (!lesson) return err("Ёфт нашуд", 404);
          const st = this.lessonStates(db, u.id).get(lesson.id)?.state;
          if (!st || (!cover && st !== "open")) return err("Ин дарс ҳанӯз қулф аст", 403);
        }
        return await this.serveAudio(request, key);
      }
      if (path.startsWith("/pdf/")) {
        const key = decodeURIComponent(path.slice(5));
        if (!/^[\w.-]+$/.test(key)) return err("Нодуруст");
        if (!(await this.isAdmin(request, false)) && !(await this.auth(request))) return err("Аввал ворид шавед", 401);
        const db = await this.readDb();
        if (!(db.pdfs || []).some((x) => x.key === key)) return err("Ёфт нашуд", 404);
        return await this.serveAudio(request, key);
      }
      if (path === "/api/content") return err("Барномаро нав кунед", 410);
      return await this.learner(request, path, method);
    } catch (e) {
      console.error(e);
      return err("Хатои сервер: " + (e?.message || e), 500);
    }
  }

  /** «Саволу ҷавоб»: practice sets per book = extra review questions + the tests of lessons this learner has already passed. */
  async drills(request, path) {
    const db = await this.readDb();
    const u = await this.auth(request);
    const states = this.lessonStates(db, u ? u.id : null);
    const shuffle = (a) => { a = [...a]; for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(Math.random() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; } return a; };
    const pool = (c) => {
      const out = [];
      const visible = c.lessons.filter((l) => states.has(l.id));
      visible.forEach((l, i) => {
        const extra = (REVIEW[c.title] || {})[i + 1] || [];
        for (const [text, opts, exp] of extra) out.push({ text, options: opts, correct: 0, explanation: exp || "", lesson: l.title });
        if (states.get(l.id)?.passed) for (const q of qsOf(l)) out.push({ text: q.text, options: q.options, correct: q.correct, explanation: q.explanation || "", lesson: l.title });
      });
      return out;
    };
    const sets = db.chapters.map((c) => ({ c, n: pool(c).length })).filter((x) => x.n > 0);
    const NOTE = "Саволҳо аз дарсҳои ҳамин китоб. Тестҳои дарсҳое, ки супоридаед, низ дар ин ҷо меоянд.";
    if (path === "/api/drills") {
      const review = sets.map(({ c, n }) => ({ id: `review-${c.id}`, title: `Саволу ҷавоб: ${c.title}`, book: "Саволу ҷавоб аз китобҳо", rule: NOTE, generated: true, count: n, info: `${n} савол · ҳар бор 30-тои нав` }));
      Verbs.setLang(wantsFa(request) ? "fa" : "tj");
      try { return json({ drills: [...review, ...Drills.drillList()] }); } finally { Verbs.setLang("tj"); }
    }
    const id = decodeURIComponent(path.slice(12));
    const rm = id.match(/^review-(\d+)$/);
    if (rm) {
      const c = db.chapters.find((x) => x.id === Number(rm[1]));
      if (!c) return err("Китоб ёфт нашуд", 404);
      const qs = shuffle(pool(c)).slice(0, 30).map((q) => {
        const order = shuffle(q.options.map((_, k) => k));
        return { text: q.text, options: order.map((k) => q.options[k]), correct: order.indexOf(q.correct), explanation: (q.explanation ? q.explanation + " " : "") + `(${q.lesson})` };
      });
      return json({ id, title: `Саволу ҷавоб: ${c.title}`, book: "Саволу ҷавоб аз китобҳо", rule: NOTE, questions: qs });
    }
    Verbs.setLang(wantsFa(request) ? "fa" : "tj");
    let d; try { d = Drills.drill(id, 30); } finally { Verbs.setLang("tj"); }
    return d ? json(d) : err("Машқ ёфт нашуд", 404);
  }

  async learner(request, path, method) {
    const body = async () => { try { return await request.json(); } catch { return {}; } };
    const t = nowS();
    let m;
    if (path === "/api/drills" || path.startsWith("/api/drills/")) return this.drills(request, path);

    if (path === "/api/auth/register" && method === "POST") {
      const db = await this.readDb();
      if (db.registration_open === false) return err("Сабти ном ҳозир баста аст");
      const b = await body();
      const name = String(b.name || "").trim().slice(0, 40);
      const username = String(b.username || "").trim().toLowerCase();
      const password = String(b.password || "");
      const avatar = AVATARS.includes(b.avatar) ? b.avatar : "a1";
      if (name.length < 2) return err("Номи худро нависед");
      if (!/^[\p{L}\p{N}_.]{3,30}$/u.test(username)) return err("Логин бояд 3–30 ҳарф ё рақам бошад, бе фосила");
      if (password.length < 6) return err("Парол бояд камаш 6 аломат бошад");
      if (this.sql.exec("SELECT id FROM users WHERE username = ?", username).toArray().length) return err("Ин логин аллакай банд аст");
      const salt = randHex(16);
      const hash = await hashPassword(password, salt);
      const id = this.sql.exec("INSERT INTO users (username, name, avatar, pass_hash, pass_salt, created_at, last_active) VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
        username, name, avatar, hash, salt, t, t).one().id;
      const token = await this.newSession(id);
      return json({ token, user: this.publicUser(this.sql.exec("SELECT * FROM users WHERE id = ?", id).one()) });
    }
    // One phone = one account: the app sends its device id; the same phone always gets the same account back,
    // even after the app is deleted and installed again.
    if (path === "/api/auth/device" && method === "POST") {
      const dev = String((await body()).device_id || "").trim();
      if (dev.length < 8 || dev.length > 100) return err("Нодуруст");
      const u = this.sql.exec("SELECT * FROM users WHERE device_hash = ? ORDER BY last_active DESC LIMIT 1", await sha256("dev:" + dev)).toArray()[0];
      if (!u) return err("Ҳисоб нест", 404);
      this.sql.exec("UPDATE users SET last_active = ? WHERE id = ?", t, u.id);
      return json({ token: await this.newSession(u.id), user: this.publicUser(u) });
    }
    // Name-only start: no login or password. A short recovery code (shown once, kept on the phone) restores the account.
    if (path === "/api/auth/start" && method === "POST") {
      const db = await this.readDb();
      if (db.registration_open === false) return err("Сабти ном ҳозир баста аст");
      const b = await body();
      const dev = String(b.device_id || "").trim();
      const devHash = dev.length >= 8 && dev.length <= 100 ? await sha256("dev:" + dev) : null;
      if (devHash) {
        const mine = this.sql.exec("SELECT * FROM users WHERE device_hash = ? ORDER BY last_active DESC LIMIT 1", devHash).toArray()[0];
        if (mine) return json({ token: await this.newSession(mine.id), user: this.publicUser(mine), existing: true });
      }
      const name = String(b.name || "").trim().replace(/\s+/g, " ").slice(0, 30);
      const avatar = AVATARS.includes(b.avatar) ? b.avatar : "a1";
      if (name.length < 2) return err("Номи худро нависед (камаш 2 ҳарф)");
      if (this.nameTaken(name)) return err("Ин ном аллакай банд аст. Агар ин ҳисоби шумо бошад, ҳисоби нав насозед: «Ман аллакай ҳисоб дорам»-ро пахш карда, рамзи барқарорсозиро ворид кунед ё ба администратор нависед. Вагарна номи дигар интихоб кунед");
      const secret = Array.from(crypto.getRandomValues(new Uint8Array(6)), (x) => "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[x % 32]).join("");
      const salt = randHex(16);
      const id = this.sql.exec("INSERT INTO users (username, name, avatar, pass_hash, pass_salt, created_at, last_active) VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id",
        "u" + randHex(6), name, avatar, await hashPassword(secret, salt), salt, t, t).one().id;
      this.sql.exec("UPDATE users SET username = ?, device_hash = ? WHERE id = ?", "u" + id, devHash, id);
      const token = await this.newSession(id);
      return json({ token, recovery: `${id}-${secret}`, user: this.publicUser(this.sql.exec("SELECT * FROM users WHERE id = ?", id).one()) });
    }
    if (path === "/api/auth/restore" && method === "POST") {
      const lastBody = await body();
      const code = String(lastBody.code || "").trim().toUpperCase().replace(/\s+/g, "");
      const mm = code.match(/^(\d+)-([A-Z0-9]{6})$/);
      if (!mm) return err("Рамз нодуруст аст. Масалан: 12-K7P9QX");
      const u = this.sql.exec("SELECT * FROM users WHERE id = ?", Number(mm[1])).toArray()[0];
      if (!u) return err("Рамз нодуруст аст", 401);
      if (u.locked_until > t) return err(`Аз ҳад зиёд кӯшиш шуд. Пас аз ${Math.ceil((u.locked_until - t) / 60)} дақиқа боз кӯшиш кунед`, 429);
      if (!safeEqual(await hashPassword(mm[2], u.pass_salt), u.pass_hash)) {
        const failed = u.failed + 1;
        this.sql.exec("UPDATE users SET failed = ?, locked_until = ? WHERE id = ?", failed >= 5 ? 0 : failed, failed >= 5 ? t + 900 : 0, u.id);
        return err("Рамз нодуруст аст", 401);
      }
      const rdev = String((await Promise.resolve(lastBody)).device_id || "").trim();
      this.sql.exec("UPDATE users SET failed = 0, locked_until = 0, last_active = ? WHERE id = ?", t, u.id);
      if (rdev.length >= 8 && rdev.length <= 100) this.sql.exec("UPDATE users SET device_hash = ? WHERE id = ?", await sha256("dev:" + rdev), u.id);
      return json({ token: await this.newSession(u.id), recovery: code, user: this.publicUser(u) });
    }
    if (path === "/api/auth/login" && method === "POST") {
      const b = await body();
      const username = String(b.username || "").trim().toLowerCase();
      const u = this.sql.exec("SELECT * FROM users WHERE username = ?", username).toArray()[0];
      if (!u) return err("Логин ё парол нодуруст аст", 401);
      if (u.locked_until > t) return err(`Аз ҳад зиёд кӯшиш шуд. Пас аз ${Math.ceil((u.locked_until - t) / 60)} дақиқа боз кӯшиш кунед`, 429);
      if (!safeEqual(await hashPassword(String(b.password || ""), u.pass_salt), u.pass_hash)) {
        const failed = u.failed + 1;
        this.sql.exec("UPDATE users SET failed = ?, locked_until = ? WHERE id = ?", failed >= 5 ? 0 : failed, failed >= 5 ? t + 900 : 0, u.id);
        return err("Логин ё парол нодуруст аст", 401);
      }
      this.sql.exec("UPDATE users SET failed = 0, locked_until = 0, last_active = ? WHERE id = ?", t, u.id);
      return json({ token: await this.newSession(u.id), user: this.publicUser(u) });
    }

    const u = await this.auth(request);
    if (!u) return err("Аввал ворид шавед", 401);
    const db = await this.readDb();

    if (path === "/api/auth/logout" && method === "POST") {
      const h = request.headers.get("authorization") || "";
      if (h.startsWith("Bearer ")) this.sql.exec("DELETE FROM sessions WHERE token_hash = ?", await sha256(h.slice(7).trim()));
      return json({ ok: true });
    }
    if (path === "/api/me" && method === "GET") {
      const days = this.sql.exec("SELECT day FROM activity WHERE user_id = ? ORDER BY day DESC LIMIT 60", u.id).toArray().map((r) => r.day);
      return json({ user: this.publicUser(u), stats: this.stats(db, u.id), history: this.history(db, u.id), recent_days: days });
    }
    if (path === "/api/me" && method === "PUT") {
      const b = await body();
      if (b.name !== undefined) {
        const name = String(b.name).trim().replace(/\s+/g, " ").slice(0, 30);
        if (name.length < 2) return err("Номи худро нависед");
        if (this.nameTaken(name, u.id)) return err("Ин ном аллакай банд аст");
        this.sql.exec("UPDATE users SET name = ? WHERE id = ?", name, u.id);
      }
      if (b.avatar !== undefined && AVATARS.includes(b.avatar)) this.sql.exec("UPDATE users SET avatar = ? WHERE id = ?", b.avatar, u.id);
      if (b.new_password !== undefined) {
        if (!safeEqual(await hashPassword(String(b.old_password || ""), u.pass_salt), u.pass_hash)) return err("Пароли кӯҳна нодуруст аст");
        if (String(b.new_password).length < 6) return err("Парол бояд камаш 6 аломат бошад");
        const salt = randHex(16);
        this.sql.exec("UPDATE users SET pass_hash = ?, pass_salt = ? WHERE id = ?", await hashPassword(String(b.new_password), salt), salt, u.id);
      }
      return json({ ok: true, user: this.publicUser(this.sql.exec("SELECT * FROM users WHERE id = ?", u.id).one()) });
    }
    if (path === "/api/leaderboard" && method === "GET") {
      const board = this.board(db);
      const rows = board.map((r, i) => ({ rank: i + 1, id: r.id, name: r.name, avatar: r.avatar, points: r.points, completed: r.completed, active_days: r.active_days, me: r.id === u.id }));
      // Learners see only the top 15 (and their own place); the full list and the number of users are for the admin only.
      const me = rows.find((r) => r.me) || null;
      return json({ top: rows.slice(0, 15), me });
    }
    // «Хатогиҳо»: the learner's own wrong test answers, kept per book and lesson; one answered right later is marked as corrected
    if (path === "/api/mistakes" && method === "GET") {
      const by = new Map();
      for (const r of this.sql.exec("SELECT * FROM mistakes WHERE user_id = ? ORDER BY fixed, at DESC", u.id).toArray()) {
        if (!by.has(r.lesson_id)) by.set(r.lesson_id, []);
        by.get(r.lesson_id).push({ text: r.question, picked: r.picked, correct: r.correct, times: r.times, fixed: !!r.fixed });
      }
      const books = db.chapters.map((c) => ({ id: c.id, title: c.title,
        lessons: c.lessons.filter((l) => l.status !== "hidden" && by.has(l.id)).map((l) => ({ id: l.id, title: l.title, items: by.get(l.id) })) })).filter((b) => b.lessons.length);
      return json({ books });
    }
    if (path === "/api/pdfs" && method === "GET") {
      const titles = new Map(db.chapters.map((c) => [c.id, c.title]));
      const at = (x) => { const i = db.chapters.findIndex((c) => c.id === x.chapter_id); return i < 0 ? 1e6 : i; }; // the same order as the books
      return json({ pdfs: (db.pdfs || []).filter((x) => x.key).sort((a, b) => at(a) - at(b)).map((x) => ({
        id: x.id, title: x.title, chapter_id: x.chapter_id || null, book: titles.get(x.chapter_id) || "", size: x.size || 0,
        url: `/pdf/${x.key}`, updated_at: x.updated_at || 0 })) });
    }
    if (path === "/api/books" && method === "GET") {
      const states = this.lessonStates(db, u.id);
      const books = db.chapters.map((c) => ({
        id: c.id, title: c.title,
        pdf: (() => { const x = (db.pdfs || []).find((p) => p.chapter_id === c.id && p.key); return x ? { id: x.id, title: x.title, url: `/pdf/${x.key}`, size: x.size || 0 } : null; })(),
        lessons: c.lessons.filter((l) => states.has(l.id)).map((l) => {
          const s = states.get(l.id);
          const p = s.p;
          return {
            id: l.id, title: l.title, description: l.description || "", duration: l.duration || 0,
            audio: l.audio_key ? `/audio/${l.audio_key}` : null, audio_size: l.audio_size || 0, audio_type: l.audio_type || "audio/mpeg",
            has_material: !!(l.material || "").trim(), questions: qsOf(l).length, pass_percent: l.pass_percent ?? 70,
            kind: kindOf(l), cover: fileUrl(l.cover_key), max_attempts: l.max_attempts || 0,
            state: s.state, passed: s.passed, listened: kindOf(l) !== "audio" ? 100 : Math.round((p?.listened_pct || 0) * 100), pos: p?.pos || 0,
            material_read: !!p?.material_read, best: p?.best_score || 0, attempts: p?.attempts || 0, updated_at: l.updated_at || 0,
          };
        }),
      }));
      return json({ app_title: db.app_title, version: db.version, books, listen_needed: Math.round(LISTEN_NEEDED * 100) });
    }

    if ((m = path.match(/^\/api\/lessons\/(\d+)(?:\/(listen|material|quiz))?$/))) {
      const id = Number(m[1]);
      const f = this.findLesson(db, id);
      const s = this.lessonStates(db, u.id).get(id);
      if (!f || !s) return err("Дарс ёфт нашуд", 404);
      if (s.state === "closed") return err("Ин дарс ҳозир баста аст");
      if (s.state !== "open") return err("Аввал тести дарси пешинаро супоред 🔒", 403);
      const l = f.lesson;
      const action = m[2];

      if (!action && method === "GET") {
        if (!qsOf(l).length) { this.ensureProgress(u.id, id); this.maybeComplete(l, u.id); } // no test: opening the lesson completes it
        const p = this.getProgress(u.id, id);
        const steps = this.stepsDone(l, p);
        return json({
          id: l.id, title: l.title, book: f.chapter.title, description: l.description || "", duration: l.duration || 0,
          material: l.material || "", has_material: !!(l.material || "").trim(),
          questions: qsOf(l).map((q) => ({ text: q.text, options: q.options })),
          question_count: qsOf(l).length, pass_percent: l.pass_percent ?? 70,
          kind: kindOf(l), kind_name: KIND_NAMES[kindOf(l)], cover: fileUrl(l.cover_key),
          media: fileUrl(l.media_key), media_type: l.media_type || "", media_size: l.media_size || 0,
          files: (l.files || []).map((x) => ({ id: x.id, kind: x.kind, title: x.title, type: x.type, size: x.size, url: fileUrl(x.key) })),
          task: l.task || "", has_task: !!(l.task || "").trim(),
          max_attempts: l.max_attempts || 0,
          attempts_left: l.max_attempts ? Math.max(0, l.max_attempts - (p?.attempts || 0)) : null,
          progress: { listened: kindOf(l) !== "audio" ? 100 : Math.round((p?.listened_pct || 0) * 100), pos: p?.pos || 0, material_read: !!p?.material_read,
            passed: !!p?.passed, best: p?.best_score || 0, attempts: p?.attempts || 0 },
          steps, listen_needed: Math.round(LISTEN_NEEDED * 100),
        });
      }

      if (action === "listen" && method === "POST") {
        const b = await body();
        const dur = l.duration || 0;
        if (!dur) return json({ ok: true, listened: 0 });
        const p = this.ensureProgress(u.id, id);
        const from = Math.max(0, Number(b.from) || 0), to = Math.min(dur, Number(b.to) || 0);
        const pos = Math.max(0, Math.min(dur, Number(b.pos) || to));
        // Real-time budget: all credited audio for this lesson may not exceed ~2.2× the wall-clock time since the
        // first heartbeat (+75 s). Works for heartbeats sent late from an offline phone, but cannot be rushed.
        const firstHb = p.first_hb || t;
        const budget = (t - firstHb) * 2.2 + 75 - (p.credited || 0);
        const allowed = Math.min(75, budget);
        const n = Math.ceil(dur / BUCKET);
        let buckets = (p.buckets || "").padEnd(n, "0").slice(0, n).split("");
        let credited = 0;
        if (to > from && to - from <= allowed) {
          for (let k = Math.floor(from / BUCKET); k <= Math.floor(Math.max(from, to - 0.5) / BUCKET) && k < n; k++) buckets[k] = "1";
          credited = to - from;
        }
        const heard = buckets.filter((x) => x === "1").length;
        const pct = heard / n;
        this.sql.exec("UPDATE progress SET buckets = ?, listened_pct = ?, pos = ?, last_hb = ?, first_hb = ?, credited = credited + ? WHERE user_id = ? AND lesson_id = ?",
          buckets.join(""), pct, pos, t, firstHb, credited, u.id, id);
        if (credited >= 5) this.markActive(u.id);
        this.maybeComplete(l, u.id);
        const after = this.getProgress(u.id, id);
        return json({ ok: true, listened: Math.round(pct * 100), done: pct >= LISTEN_NEEDED, passed: !!after.passed });
      }

      if (action === "material" && method === "POST") {
        const p = this.ensureProgress(u.id, id);
        this.sql.exec("UPDATE progress SET material_read = 1 WHERE user_id = ? AND lesson_id = ?", u.id, id);
        this.markActive(u.id);
        this.maybeComplete(l, u.id);
        const after = this.getProgress(u.id, id);
        return json({ ok: true, passed: !!after.passed,
          questions: qsOf(l).map((q) => ({ text: q.text, options: q.options })) });
      }

      if (action === "quiz" && method === "POST") {
        const p = this.ensureProgress(u.id, id);
        const qs = qsOf(l);
        if (!qs.length) return err("Ин дарс тест надорад");
        if (l.max_attempts && !p.passed && (p.attempts || 0) >= l.max_attempts)
          return err(`Ҳамаи ${l.max_attempts} кӯшиш тамом шуд. Барои кӯшиши нав ба омӯзгор муроҷиат кунед.`, 403);
        const b = await body();
        const answers = Array.isArray(b.answers) ? b.answers.map((x) => (x === null || x === undefined ? -1 : Number(x))) : [];
        const results = qs.map((q, i) => answers[i] === q.correct);
        const correct = results.filter(Boolean).length;
        const percent = Math.round((correct / qs.length) * 100);
        const pass = l.pass_percent ?? 70;
        const ok = percent >= pass;
        this.sql.exec("INSERT INTO attempts (user_id, lesson_id, correct, total, percent, passed, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)",
          u.id, id, correct, qs.length, percent, ok ? 1 : 0, t);
        const wasPassed = !!p.passed;
        this.sql.exec(`UPDATE progress SET attempts = attempts + 1, best_score = MAX(best_score, ?),
            passed = CASE WHEN ? THEN 1 ELSE passed END, completed_at = CASE WHEN ? AND passed = 0 THEN ? ELSE completed_at END
            WHERE user_id = ? AND lesson_id = ?`, percent, ok ? 1 : 0, ok ? 1 : 0, t, u.id, id);
        qs.forEach((q, i) => {
          if (results[i]) this.sql.exec("UPDATE mistakes SET fixed = 1 WHERE user_id = ? AND lesson_id = ? AND question = ?", u.id, id, q.text);
          else this.sql.exec(`INSERT INTO mistakes (user_id, lesson_id, question, picked, correct, at) VALUES (?, ?, ?, ?, ?, ?)
            ON CONFLICT(user_id, lesson_id, question) DO UPDATE SET picked = excluded.picked, correct = excluded.correct, times = times + 1, fixed = 0, at = excluded.at`,
            u.id, id, q.text, q.options[answers[i]] ?? "", q.options[q.correct] ?? "", t);
        });
        this.markActive(u.id);
        let next = null;
        if (ok) {
          const states = this.lessonStates(db, u.id);
          const i = f.chapter.lessons.indexOf(l);
          const n = f.chapter.lessons.slice(i + 1).find((x) => states.has(x.id));
          if (n && states.get(n.id).state === "open") next = { id: n.id, title: n.title };
        }
        // review: every wrong answer with the user's choice and the right option (owner request, 2026-11-30)
        const review = qs.map((q, i) => results[i] ? null : {
          n: i + 1, text: q.text, picked: answers[i] >= 0 && answers[i] < q.options.length ? q.options[answers[i]] : "",
          correct: q.options[q.correct] ?? "", explanation: q.explanation || "",
        }).filter(Boolean);
        // explanations: for the questions answered right (wrong ones carry theirs in review)
        const explanations = qs.map((q, i) => (q.explanation && results[i] ? q.explanation : ""));
        const attempts_left = l.max_attempts ? Math.max(0, l.max_attempts - (p.attempts || 0) - 1) : null;
        return json({ correct, total: qs.length, percent, pass_percent: pass, passed: ok, first_pass: ok && !wasPassed, results, explanations, review, attempts_left, next });
      }
    }
    return err("Ёфт нашуд", 404);
  }

  // ---------- admin ----------
  async isAdmin(request, countFailure = true) {
    const key = request.headers.get("x-admin-key");
    if (!key || !this.env.ADMIN_PASSWORD) return false;
    const ip = request.headers.get("cf-connecting-ip") || "local";
    const t = nowS();
    const row = this.sql.exec("SELECT * FROM admin_fail WHERE ip = ?", ip).toArray()[0];
    if (row && row.until > t) return "blocked";
    if (safeEqual(key, this.env.ADMIN_PASSWORD)) {
      if (row) this.sql.exec("DELETE FROM admin_fail WHERE ip = ?", ip);
      return true;
    }
    if (countFailure) {
      const count = (row?.count || 0) + 1;
      this.sql.exec("INSERT INTO admin_fail (ip, count, until) VALUES (?, ?, ?) ON CONFLICT(ip) DO UPDATE SET count = excluded.count, until = excluded.until",
        ip, count >= 8 ? 0 : count, count >= 8 ? t + 900 : 0);
    }
    return false;
  }

  async admin(request, path) {
    const ok = await this.isAdmin(request);
    if (ok === "blocked") return err("Аз ҳад зиёд кӯшиш шуд. Пас аз 15 дақиқа боз кӯшиш кунед", 429);
    if (ok !== true) return err("Пароли нодуруст", 401);

    const method = request.method;
    const now = nowS();
    const body = async () => { try { return await request.json(); } catch { return {}; } };
    const db = await this.readDb();
    const done = async (extra = {}) => json({ ok: true, ...extra, content: this.adminShape(await this.writeDb(db)) });
    let m;

    if (path === "/api/admin/login" && method === "POST") return json({ ok: true });
    if (path === "/api/admin/content" && method === "GET") return json(this.adminShape(db));

    if (path === "/api/admin/settings" && method === "PUT") {
      const b = await body();
      if (b.app_title !== undefined) {
        const t = String(b.app_title || "").trim();
        if (!t) return err("Ном холӣ аст");
        db.app_title = t;
      }
      if (b.registration_open !== undefined) db.registration_open = !!b.registration_open;
      return done();
    }

    // books
    if (path === "/api/admin/chapters" && method === "POST") {
      const title = String((await body()).title || "").trim();
      if (!title) return err("Номи китоб холӣ аст");
      const id = db.next_id++;
      db.chapters.push({ id, title, lessons: [] });
      return done({ id });
    }
    if ((m = path.match(/^\/api\/admin\/chapters\/(\d+)$/))) {
      const id = Number(m[1]);
      const c = db.chapters.find((x) => x.id === id);
      if (!c) return err("Китоб ёфт нашуд", 404);
      if (method === "PUT") {
        const title = String((await body()).title || "").trim();
        if (!title) return err("Номи китоб холӣ аст");
        c.title = title;
        return done();
      }
      if (method === "DELETE") {
        for (const l of c.lessons) if (l.audio_key) await this.env.AUDIO.delete(l.audio_key);
        db.chapters = db.chapters.filter((x) => x.id !== id);
        return done();
      }
    }

    // lessons
    if (path === "/api/admin/lessons" && method === "POST") {
      const b = await body();
      const title = String(b.title || "").trim();
      const c = db.chapters.find((x) => x.id === Number(b.chapter_id));
      if (!title) return err("Номи дарс холӣ аст");
      if (!c) return err("Китоб интихоб нашудааст");
      const id = db.next_id++;
      c.lessons.push({ id, title, description: String(b.description || ""), material: String(b.material || "").slice(0, 50000), status: "hidden",
        kind: KINDS.includes(b.kind) ? b.kind : "audio", task: "", files: [], max_attempts: 0, quiz_hidden: false,
        pass_percent: clampPct(b.pass_percent ?? 70), audio_key: null, audio_size: 0, audio_type: "audio/mpeg", duration: 0, questions: [], updated_at: now });
      return done({ id });
    }
    if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)$/))) {
      const id = Number(m[1]);
      const f = this.findLesson(db, id);
      if (!f) return err("Дарс ёфт нашуд", 404);
      const l = f.lesson;
      if (method === "PUT") {
        const b = await body();
        if (b.questions !== undefined) {
          try { l.questions = cleanQuestions(b.questions); } catch (e) { return err(e.message); }
        }
        if (b.title !== undefined && String(b.title).trim()) l.title = String(b.title).trim();
        if (b.description !== undefined) l.description = String(b.description);
        if (b.material !== undefined) l.material = String(b.material).slice(0, 50000);
        if (b.pass_percent !== undefined) l.pass_percent = clampPct(b.pass_percent);
        if (b.kind !== undefined) {
          if (!KINDS.includes(b.kind)) return err("Навъи нодуруст");
          l.kind = b.kind;
          if (l.status === "published" && !hasMain(l)) l.status = "hidden";
        }
        if (b.task !== undefined) l.task = String(b.task).slice(0, 20000);
        if (b.max_attempts !== undefined) l.max_attempts = Math.max(0, Math.min(100, Math.round(Number(b.max_attempts) || 0)));
        if (b.quiz_hidden !== undefined) l.quiz_hidden = !!b.quiz_hidden;
        let status = b.status;
        if (status === undefined && b.published !== undefined) status = b.published ? "published" : "hidden";
        if (status !== undefined) {
          if (!STATUSES.includes(status)) return err("Ҳолати нодуруст");
          if (status === "published" && !hasMain(l) && b.kind !== undefined) status = "hidden"; // new kind, file not uploaded yet
          if (status === "published" && !hasMain(l)) {
            const k = kindOf(l);
            return err(k === "audio" ? "Аввал аудиоро бор кунед" : k === "text" ? "Аввал матни дарсро нависед" : `Аввал файли ${KIND_NAMES[k]}-ро бор кунед`);
          }
          l.status = status;
        }
        const target = Number(b.chapter_id);
        if (target && target !== f.chapter.id) {
          const c2 = db.chapters.find((x) => x.id === target);
          if (c2) { f.chapter.lessons.splice(f.index, 1); c2.lessons.push(l); }
        }
        l.updated_at = now;
        return done();
      }
      if (method === "DELETE") {
        for (const k of [l.audio_key, l.media_key, l.cover_key, ...(l.files || []).map((x) => x.key)]) if (k) await this.env.AUDIO.delete(k);
        f.chapter.lessons.splice(f.index, 1);
        return done();
      }
    }
    if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/audio$/)) && method === "PUT") {
      const id = Number(m[1]);
      const f = this.findLesson(db, id);
      if (!f) return err("Дарс ёфт нашуд", 404);
      const type = (request.headers.get("content-type") || "audio/mpeg").split(";")[0].trim();
      if (!type.startsWith("audio/") && type !== "video/mp4") return err("Танҳо файли аудио");
      const size = Number(request.headers.get("content-length") || 0);
      if (!size) return err("Файл холӣ аст");
      const audioType = type === "video/mp4" ? "audio/mp4" : type;
      // the file is stored byte for byte as uploaded: no conversion, no re-encoding; the extension follows the real type
      const nameExt = (decodeURIComponent(request.headers.get("x-name") || "").match(/\.([a-z0-9]{2,5})$/i)?.[1] || "").toLowerCase();
      const key = `lesson-${id}-${Date.now().toString(36)}.${EXT[audioType] || nameExt || "bin"}`;
      await this.env.AUDIO.put(key, request.body, { httpMetadata: { contentType: audioType } });
      const old = f.lesson.audio_key;
      const oldDur = f.lesson.duration;
      Object.assign(f.lesson, {
        audio_key: key, audio_size: size, audio_type: audioType,
        duration: Math.max(0, Math.round(Number(request.headers.get("x-duration") || 0))), updated_at: now,
      });
      // a new recording means listening must be done again (but tests already passed stay passed)
      if (oldDur !== f.lesson.duration) this.sql.exec("UPDATE progress SET buckets = '', listened_pct = CASE WHEN passed = 1 THEN listened_pct ELSE 0 END, pos = 0 WHERE lesson_id = ?", id);
      const res = await done({ audio: `/audio/${key}` });
      if (old) await this.env.AUDIO.delete(old);
      return res;
    }
    // main file (video / PDF lesson), cover, extra files
    if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/(media|cover|files)(?:\/(\d+))?$/))) {
      const f = this.findLesson(db, Number(m[1]));
      if (!f) return err("Дарс ёфт нашуд", 404);
      const l = f.lesson, what = m[2];
      if (method === "DELETE") {
        let key = null;
        if (what === "cover") { key = l.cover_key; l.cover_key = null; }
        else if (what === "media") { key = l.media_key; Object.assign(l, { media_key: null, media_type: "", media_size: 0, media_name: "" }); if (l.status === "published" && !hasMain(l)) l.status = "hidden"; }
        else { const i = (l.files || []).findIndex((x) => x.id === Number(m[3])); if (i < 0) return err("Файл ёфт нашуд", 404); key = l.files[i].key; l.files.splice(i, 1); }
        l.updated_at = now;
        const res = await done();
        if (key) await this.env.AUDIO.delete(key);
        return res;
      }
      if (method === "PUT" && !m[3]) {
        const type = (request.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
        const size = Number(request.headers.get("content-length") || 0);
        const name = decodeURIComponent(request.headers.get("x-name") || "").slice(0, 200);
        if (!size) return err("Файл холӣ аст");
        if (size > 99 * 1024 * 1024) return err("Файл аз 95 MB калон аст");
        if (!ALLOWED.test(type)) return err("Ин навъи файл дастгирӣ намешавад: " + (type || "номаълум"));
        if (what === "cover" && !type.startsWith("image/")) return err("Барои муқова танҳо расм");
        if (what === "media") {
          const k = kindOf(l);
          if (k === "video" && !type.startsWith("video/")) return err("Барои дарси видеоӣ файли видео (MP4) лозим аст");
          if (k === "pdf" && type !== "application/pdf") return err("Барои дарси PDF файли PDF лозим аст");
          if (k === "audio" || k === "text") return err("Аввал навъи дарсро «видео» ё «PDF» интихоб кунед");
        }
        const ext = EXT2[type] || EXT[type] || (name.match(/\.([a-z0-9]{1,5})$/i)?.[1] || "bin").toLowerCase();
        const key = `${what}-${l.id}-${Date.now().toString(36)}.${ext}`;
        await this.env.AUDIO.put(key, request.body, { httpMetadata: { contentType: type } });
        let old = null;
        if (what === "cover") { old = l.cover_key; l.cover_key = key; }
        else if (what === "media") { old = l.media_key; Object.assign(l, { media_key: key, media_type: type, media_size: size, media_name: name }); }
        else {
          const kind = request.headers.get("x-kind");
          const title = decodeURIComponent(request.headers.get("x-title") || "").trim().slice(0, 200) || name || "Файл";
          l.files = l.files || [];
          const fid = (l.files.reduce((mx, x) => Math.max(mx, x.id), 0) || 0) + 1;
          l.files.push({ id: fid, kind: FILE_KINDS.includes(kind) ? kind : "extra", title, key, type, size, name });
        }
        l.updated_at = now;
        const res = await done({ key });
        if (old) await this.env.AUDIO.delete(old);
        return res;
      }
      if (method === "PUT" && m[3] && what === "files") {
        const x = (l.files || []).find((z) => z.id === Number(m[3]));
        if (!x) return err("Файл ёфт нашуд", 404);
        const b = await body();
        if (b.title !== undefined && String(b.title).trim()) x.title = String(b.title).trim().slice(0, 200);
        if (b.kind !== undefined && FILE_KINDS.includes(b.kind)) x.kind = b.kind;
        if (b.move !== undefined) { const i = l.files.indexOf(x), j = i + (b.move < 0 ? -1 : 1); if (j >= 0 && j < l.files.length) [l.files[i], l.files[j]] = [l.files[j], l.files[i]]; }
        return done();
      }
    }
    if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/reset-attempts$/)) && method === "POST") {
      const id = Number(m[1]);
      if (!this.findLesson(db, id)) return err("Дарс ёфт нашуд", 404);
      const n = this.sql.exec("SELECT COUNT(*) AS n FROM progress WHERE lesson_id = ? AND passed = 0 AND attempts > 0", id).one().n;
      this.sql.exec("UPDATE progress SET attempts = 0 WHERE lesson_id = ? AND passed = 0", id);
      return json({ ok: true, reset: n });
    }
    if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/questions$/)) && method === "PUT") {
      const f = this.findLesson(db, Number(m[1]));
      if (!f) return err("Дарс ёфт нашуд", 404);
      try { f.lesson.questions = cleanQuestions(await body()); } catch (e) { return err(e.message); }
      f.lesson.updated_at = now;
      return done({ count: f.lesson.questions.length });
    }
    if (path === "/api/admin/reorder" && method === "POST") {
      const b = await body();
      if (Array.isArray(b.chapters)) {
        const order = b.chapters.map(Number);
        db.chapters.sort((a, z) => order.indexOf(a.id) - order.indexOf(z.id));
        return done();
      }
      if (Array.isArray(b.lessons)) {
        const order = b.lessons.map(Number);
        for (const c of db.chapters)
          if (c.lessons.some((l) => order.includes(l.id)))
            c.lessons.sort((a, z) => order.indexOf(a.id) - order.indexOf(z.id));
        return done();
      }
      return err("Формати нодуруст");
    }

    // PDF books
    if (path === "/api/admin/pdfs" && method === "POST") {
      const b = await body();
      const title = String(b.title || "").trim();
      if (!title) return err("Номи китоб холӣ аст");
      const id = db.next_id++;
      db.pdfs.push({ id, title, chapter_id: Number(b.chapter_id) || null, key: null, size: 0, updated_at: now });
      return done({ id });
    }
    if ((m = path.match(/^\/api\/admin\/pdfs\/(\d+)(\/file)?$/))) {
      const x = db.pdfs.find((p) => p.id === Number(m[1]));
      if (!x) return err("Китоб ёфт нашуд", 404);
      if (m[2] && method === "PUT") {
        const size = Number(request.headers.get("content-length") || 0);
        if (!size) return err("Файл холӣ аст");
        const key = `pdf-${x.id}-${Date.now().toString(36)}.pdf`;
        await this.env.AUDIO.put(key, request.body, { httpMetadata: { contentType: "application/pdf" } });
        const old = x.key;
        Object.assign(x, { key, size, updated_at: now });
        const res = await done();
        if (old) await this.env.AUDIO.delete(old);
        return res;
      }
      if (!m[2] && method === "PUT") {
        const b = await body();
        if (b.title !== undefined && String(b.title).trim()) x.title = String(b.title).trim();
        if (b.chapter_id !== undefined) x.chapter_id = Number(b.chapter_id) || null;
        x.updated_at = now;
        return done();
      }
      if (!m[2] && method === "DELETE") {
        if (x.key) await this.env.AUDIO.delete(x.key);
        db.pdfs = db.pdfs.filter((p) => p !== x);
        return done();
      }
    }

    // users, progress, rating
    if (path === "/api/admin/backups" && method === "POST") return json(await this.backup("admin"));
    if (path === "/api/admin/backups" && method === "GET") {
      const list = await this.env.AUDIO.list({ prefix: "backups/", limit: 1000 });
      return json({ backups: list.objects.map((o) => ({ key: o.key, size: o.size, uploaded: o.uploaded })).sort((a, b) => (a.key < b.key ? 1 : -1)).slice(0, 200) });
    }
    if (path === "/api/admin/backups/file" && method === "GET") {
      const key = new URL(request.url).searchParams.get("key") || "";
      if (!/^backups\/[\w./-]+\.json$/.test(key) || key.includes("..")) return err("Нодуруст");
      const obj = await this.env.AUDIO.get(key);
      if (!obj) return err("Ёфт нашуд", 404);
      return new Response(obj.body, { headers: { "content-type": "application/json", "content-disposition": `attachment; filename="${key.split("/").pop()}"`, "cache-control": "no-store" } });
    }
    if ((path === "/api/admin/users" || path === "/api/admin/leaderboard") && method === "GET") {
      const total = [...this.lessonStates(db, null).values()].filter((s) => s.state !== "closed").length;
      const rows = this.board(db).map((r, i) => ({
        rank: i + 1, id: r.id, name: r.name, username: r.username, avatar: r.avatar, points: r.points,
        completed: r.completed, avg_score: r.avg_score, active_days: r.active_days, created_at: r.created_at, last_active: r.last_active,
        percent: total ? Math.round((r.completed / total) * 100) : 0,
      }));
      return json({ users: rows, total_lessons: total });
    }
    // Merge: a learner who reinstalled the app and got a new (empty) account is joined back to the old account.
    // Everything of the new account moves to the old one (the better result is kept for every lesson); the phone stays signed in.
    if ((m = path.match(/^\/api\/admin\/users\/(\d+)\/merge$/)) && method === "POST") {
      const into = Number(m[1]), from = Number((await body()).from);
      const U = (i) => this.sql.exec("SELECT * FROM users WHERE id = ?", i).toArray()[0];
      const a = U(into), b = U(from);
      if (!a || !b || into === from) return err("Ду ҳисоби гуногун интихоб кунед");
      const bk = await this.backup(`merge-${from}-into-${into}`);
      for (const p of this.sql.exec("SELECT * FROM progress WHERE user_id = ?", from).toArray()) {
        const q = this.sql.exec("SELECT * FROM progress WHERE user_id = ? AND lesson_id = ?", into, p.lesson_id).toArray()[0];
        if (!q) { this.sql.exec("UPDATE progress SET user_id = ? WHERE user_id = ? AND lesson_id = ?", into, from, p.lesson_id); continue; }
        const done = [q.completed_at, p.completed_at].filter((x) => x > 0);
        this.sql.exec(`UPDATE progress SET listened_pct = ?, credited = ?, pos = ?, material_read = ?, passed = ?, best_score = ?, attempts = ?, completed_at = ?,
          first_hb = ?, last_hb = ? WHERE user_id = ? AND lesson_id = ?`,
          Math.max(q.listened_pct, p.listened_pct), Math.max(q.credited || 0, p.credited || 0), p.last_hb > q.last_hb ? p.pos : q.pos,
          Math.max(q.material_read, p.material_read), Math.max(q.passed, p.passed), Math.max(q.best_score, p.best_score), q.attempts + p.attempts,
          done.length ? Math.min(...done) : 0, Math.min(q.first_hb || p.first_hb || 0, p.first_hb || q.first_hb || 0), Math.max(q.last_hb, p.last_hb), into, p.lesson_id);
        this.sql.exec("DELETE FROM progress WHERE user_id = ? AND lesson_id = ?", from, p.lesson_id);
      }
      this.sql.exec("UPDATE attempts SET user_id = ? WHERE user_id = ?", into, from);
      this.sql.exec("UPDATE OR IGNORE mistakes SET user_id = ? WHERE user_id = ?", into, from);
      this.sql.exec("DELETE FROM mistakes WHERE user_id = ?", from);
      this.sql.exec("INSERT OR IGNORE INTO activity (user_id, day) SELECT ?, day FROM activity WHERE user_id = ?", into, from);
      this.sql.exec("DELETE FROM activity WHERE user_id = ?", from);
      this.sql.exec("UPDATE sessions SET user_id = ? WHERE user_id = ?", into, from);
      this.sql.exec("UPDATE users SET device_hash = COALESCE(?, device_hash), last_active = ? WHERE id = ?", b.device_hash, Math.max(a.last_active, b.last_active), into);
      this.sql.exec("DELETE FROM users WHERE id = ?", from);
      return json({ ok: true, backup: bk.key, user: this.publicUser(U(into)) });
    }
    if ((m = path.match(/^\/api\/admin\/users\/(\d+)(?:\/(password))?$/))) {
      const id = Number(m[1]);
      const u = this.sql.exec("SELECT * FROM users WHERE id = ?", id).toArray()[0];
      if (!u) return err("Корбар ёфт нашуд", 404);
      if (!m[2] && method === "GET") {
        const states = this.lessonStates(db, id);
        const lessons = [];
        for (const c of db.chapters) for (const l of c.lessons) {
          const s = states.get(l.id);
          if (!s) continue;
          const p = s.p;
          lessons.push({ id: l.id, title: l.title, book: c.title, state: s.state, listened: Math.round((p?.listened_pct || 0) * 100),
            material_read: !!p?.material_read, passed: !!p?.passed, best: p?.best_score || 0, attempts: p?.attempts || 0 });
        }
        return json({ user: this.publicUser(u), stats: this.stats(db, id), lessons, history: this.history(db, id, 100) });
      }
      if (m[2] === "password" && method === "POST") {
        // a new recovery code for a learner who lost the phone (the old phone stays signed in)
        const secret = Array.from(crypto.getRandomValues(new Uint8Array(6)), (x) => "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"[x % 32]).join("");
        const salt = randHex(16);
        this.sql.exec("UPDATE users SET pass_hash = ?, pass_salt = ?, failed = 0, locked_until = 0 WHERE id = ?", await hashPassword(secret, salt), salt, id);
        return json({ ok: true, recovery: `${id}-${secret}` });
      }
      if (!m[2] && method === "DELETE") {
        await this.backup("delete-user-" + id);
        for (const tbl of ["sessions", "progress", "attempts", "activity", "mistakes"]) this.sql.exec(`DELETE FROM ${tbl} WHERE user_id = ?`, id);
        this.sql.exec("DELETE FROM users WHERE id = ?", id);
        return json({ ok: true });
      }
    }
    return err("Ёфт нашуд", 404);
  }
}

// ---- Dari (Afghanistan) translation layer ----------------------------------------------------
// The app's own language is Tajik. When a learner switches to Dari, the app sends "X-Lang: fa" (or ?lang=fa)
// and every Tajik string in an API answer is swapped for its Dari translation from R2 "i18n/fa.json":
//   { "exact": { "<tajik text>": "<dari text>", … }, "patterns": [["<regex>", "<replacement>"], …] }
// A long text with several lines is also translated line by line, so a lesson whose text was edited later
// keeps the translation of every line that did not change. Arabic text, numbers and anything without a
// translation stay as they are. Grading never depends on the text, only on the option index.
let FA = null, FA_AT = 0;
async function faMap(env) {
  if (FA && Date.now() - FA_AT < 60000) return FA;
  try {
    const obj = await env.AUDIO.get("i18n/fa.json");
    const d = obj ? await obj.json() : {};
    FA = { enabled: !!d.enabled, exact: d.exact || {}, patterns: (d.patterns || []).map(([r, t]) => { try { return [new RegExp(r, "u"), t]; } catch { return null; } }).filter(Boolean) };
  } catch { FA = FA || { exact: {}, patterns: [] }; }
  FA_AT = Date.now();
  return FA;
}
const CYR = /[\u0400-\u04FF]/;
function faLine(map, s) {
  if (!CYR.test(s)) return s;
  const t = map.exact[s] ?? map.exact[s.trim()];
  if (t !== undefined) return s.startsWith(" ") || s.endsWith(" ") ? s.replace(s.trim(), t) : t;
  // the first pattern whose result has no Tajik left wins; otherwise the first that matched
  const memo = map.memo || (map.memo = new Map());
  if (memo.has(s)) return memo.get(s);
  if (memo.size > 50000) memo.clear();
  let first;
  for (const [re, rep] of map.patterns) {
    if (!re.test(s)) continue;
    const r = s.replace(re, (...g) => rep.replace(/\$(\d)/g, (_, n) => faLine(map, g[+n] ?? "")));
    if (!CYR.test(r)) { memo.set(s, r); return r; }
    if (first === undefined) first = r;
  }
  const out = first ?? s;
  memo.set(s, out);
  return out;
}
function faText(map, s) {
  if (!CYR.test(s)) return s;
  const whole = map.exact[s];
  if (whole !== undefined) return whole;
  return s.includes("\n") ? s.split("\n").map((x) => faLine(map, x)).join("\n") : faLine(map, s);
}
function faWalk(map, o) {
  if (typeof o === "string") return faText(map, o);
  if (Array.isArray(o)) return o.map((x) => faWalk(map, x));
  if (o && typeof o === "object") { const r = {}; for (const k in o) r[k] = faWalk(map, o[k]); return r; }
  return o;
}
async function faResponse(env, res) {
  if (!(res.headers.get("content-type") || "").includes("application/json")) return res;
  let data;
  try { data = await res.clone().json(); } catch { return res; }
  const map = await faMap(env);
  const h = new Headers(res.headers); h.delete("content-length"); h.set("vary", "x-lang");
  let out; try { out = JSON.stringify(faWalk(map, data)); } catch { return res; } // never break a page because of the translation
  return new Response(out, { status: res.status, headers: h });
}
const wantsFa = (request) => (request.headers.get("x-lang") || new URL(request.url).searchParams.get("lang") || "") === "fa";

const worker = {
  // a daily copy of learners' data to R2 (see Store.backup)
  async scheduled(event, env, ctx) {
    const stub = env.STORE.get(env.STORE.idFromName("main"));
    ctx.waitUntil(stub.fetch(new Request("https://internal/__backup", { method: "POST", headers: { "x-internal": "cron" } })));
  },
  async fetch(request, env) {
    const res = await worker.route(request, env);
    const path = new URL(request.url).pathname;
    if (path.startsWith("/api/") && !path.startsWith("/api/admin") && wantsFa(request)) return faResponse(env, res);
    return res;
  },
  async route(request, env) {
    const path = new URL(request.url).pathname;
    // Dari translation table: public read (the app's own buttons), admin write (merge)
    if (path === "/api/i18n/fa" && request.method === "GET") {
      const map = await faMap(env);
      if (new URL(request.url).searchParams.get("meta")) return new Response(JSON.stringify({ enabled: !!map.enabled }), { headers: { ...JSON_HEADERS, ...CORS, "cache-control": "public, max-age=60" } });
      return new Response(JSON.stringify({ enabled: !!map.enabled, exact: map.exact, patterns: map.patterns.map(([re, t]) => [re.source, t]) }),
        { headers: { ...JSON_HEADERS, ...CORS, "cache-control": "public, max-age=60" } });
    }
    if (path === "/api/admin/i18n/fa" && (request.method === "PUT" || request.method === "GET")) {
      if (!env.ADMIN_PASSWORD || !safeEqual(request.headers.get("x-admin-key") || "", env.ADMIN_PASSWORD)) return err("Рамз нодуруст", 401);
      const obj = await env.AUDIO.get("i18n/fa.json");
      const cur = obj ? await obj.json() : { exact: {}, patterns: [] };
      if (request.method === "GET") return json({ enabled: !!cur.enabled, exact_count: Object.keys(cur.exact || {}).length, patterns: (cur.patterns || []).length, ...(new URL(request.url).searchParams.get("full") ? cur : {}) });
      let b; try { b = await request.json(); } catch { return err("JSON нодуруст"); }
      const next = { enabled: b.enabled ?? !!cur.enabled, exact: b.replace ? {} : { ...(cur.exact || {}) }, patterns: b.patterns ?? cur.patterns ?? [] };
      for (const [k, v] of Object.entries(b.exact || {})) if (typeof k === "string" && typeof v === "string") next.exact[k] = v;
      for (const k of b.remove || []) delete next.exact[k];
      await env.AUDIO.put("i18n/fa.json", JSON.stringify(next), { httpMetadata: { contentType: "application/json; charset=utf-8" } });
      FA = null;
      return json({ ok: true, enabled: next.enabled, exact_count: Object.keys(next.exact).length, patterns: next.patterns.length });
    }
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    // newest Android test APK and its version, uploaded to R2 by the GitHub build
    if (path === "/download" || path === "/download/zaboni-arabi.apk") {
      const obj = await env.AUDIO.get("app/zaboni-arabi.apk");
      if (!obj) return new Response("Барнома ҳанӯз бор нашудааст", { status: 404, headers: { "content-type": "text/plain; charset=utf-8" } });
      return new Response(obj.body, { headers: { "content-type": "application/vnd.android.package-archive",
        "content-disposition": 'attachment; filename="zaboni-arabi.apk"', "content-length": String(obj.size), "cache-control": "no-store" } });
    }
    if (path === "/api/version") return new Response(JSON.stringify({ build: env.BUILD || "dev" }), { headers: { ...JSON_HEADERS, ...CORS, "cache-control": "no-store" } });
    if (path === "/api/app-version") {
      const obj = await env.AUDIO.get("app/version.json");
      return new Response(obj ? obj.body : '{"version_code":0}', { headers: { ...JSON_HEADERS, ...CORS, "cache-control": "no-store" } });
    }
    if (path === "/api/dict" && request.method === "GET") return new Response(JSON.stringify({ words: dict() }), { headers: { ...JSON_HEADERS, ...CORS, "cache-control": "public, max-age=300", vary: "x-lang" } });
    // verb dictionary (public, computed in the worker)
    if (path.startsWith("/api/verbs") || path.startsWith("/api/abwab")) {
      const url = new URL(request.url);
      const J = (o, st = 200) => new Response(JSON.stringify(o), { status: st, headers: { ...JSON_HEADERS, ...CORS, "cache-control": "public, max-age=300", vary: "x-lang" } });
      let m;
      Verbs.setLang(wantsFa(request) ? "fa" : "tj");
      try {
      if (path === "/api/abwab") return J({ abwab: Verbs.ababList() });
      if ((m = path.match(/^\/api\/abwab\/(\d+)$/))) return J({ bab: Verbs.babInfo(+m[1]), verbs: Verbs.byBab(+m[1]) });
      if (path === "/api/verbs") return J({ verbs: Verbs.search(url.searchParams.get("q") || "") });
      if ((m = path.match(/^\/api\/verbs\/(\d+)$/))) { const d = Verbs.detail(+m[1]); return d ? J(d) : J({ error: "Феъл ёфт нашуд" }, 404); }
      } finally { Verbs.setLang("tj"); }
    }
    if (path.startsWith("/api/") || path.startsWith("/audio/") || path.startsWith("/pdf/") || path.startsWith("/file/")) {
      return env.STORE.get(env.STORE.idFromName("main")).fetch(request);
    }
    return env.ASSETS.fetch(request);
  },
};
export default worker;
