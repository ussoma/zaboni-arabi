// Сервери «Дарсҳои забони арабӣ» — Cloudflare Worker + Durable Object (маълумот) + R2 (аудио)
//
// All content (chapters, lessons, questions) is one JSON document in a Durable Object.
//
// Public:
//   GET  /api/content            -> published chapters, lessons and questions
//   GET  /audio/:key             -> lesson audio (supports Range)
// Admin (header  X-Admin-Key: <ADMIN_PASSWORD>):
//   POST   /api/admin/login
//   GET    /api/admin/content
//   PUT    /api/admin/settings             {app_title}
//   POST   /api/admin/chapters             {title}
//   PUT    /api/admin/chapters/:id         {title}
//   DELETE /api/admin/chapters/:id
//   POST   /api/admin/lessons              {chapter_id,title,description,pass_percent}
//   PUT    /api/admin/lessons/:id          {title,description,pass_percent,published,chapter_id,questions?}
//   DELETE /api/admin/lessons/:id
//   PUT    /api/admin/lessons/:id/audio    raw body, headers Content-Type, X-Duration
//   PUT    /api/admin/lessons/:id/questions  [{text,options:[..],correct}]
//   POST   /api/admin/reorder              {chapters:[id..]} | {lessons:[id..]}

import { DurableObject } from "cloudflare:workers";

const KEY = "content";
const JSON_HEADERS = { "content-type": "application/json; charset=utf-8" };
const CORS = {
  "access-control-allow-origin": "*",
  "access-control-allow-methods": "GET,POST,PUT,DELETE,OPTIONS",
  "access-control-allow-headers": "content-type,x-admin-key,x-duration",
};
const json = (data, status = 200, extra = {}) =>
  new Response(JSON.stringify(data), { status, headers: { ...JSON_HEADERS, ...CORS, ...extra } });
const err = (msg, status = 400) => json({ error: msg }, status);

function safeEqual(a, b) {
  const enc = new TextEncoder();
  const x = enc.encode(String(a)), y = enc.encode(String(b));
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] || 0) ^ (y[i] || 0);
  return diff === 0;
}
const clampPct = (v) => { const n = Math.round(Number(v)); return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : 70; };

// One Durable Object keeps the content: reads always see the latest write (KV can lag up to a minute).
export class Store extends DurableObject {
  async read() { return (await this.ctx.storage.get(KEY)) || null; }
  async write(db) { await this.ctx.storage.put(KEY, db); }
}
const store = (env) => env.STORE.get(env.STORE.idFromName("main"));

async function readDb(env) {
  let db = await store(env).read();
  if (!db && env.DATA) {
    db = await env.DATA.get(KEY, "json"); // one-time move from the old KV storage
    if (db) await store(env).write(db);
  }
  return db || { app_title: "Дарсҳои забони арабӣ", version: 1, next_id: 1, chapters: [] };
}
async function writeDb(env, db) {
  db.version = (db.version || 0) + 1;
  await store(env).write(db);
  return db;
}

function shape(db, includeDrafts) {
  const chapters = db.chapters
    .map((c) => ({
      id: c.id,
      title: c.title,
      lessons: c.lessons
        .filter((l) => includeDrafts || (l.published && l.audio_key))
        .map((l) => ({
          id: l.id,
          title: l.title,
          description: l.description || "",
          audio: l.audio_key ? `/audio/${l.audio_key}` : null,
          audio_size: l.audio_size || 0,
          audio_type: l.audio_type || "audio/mpeg",
          duration: l.duration || 0,
          pass_percent: l.pass_percent ?? 70,
          published: !!l.published,
          updated_at: l.updated_at || 0,
          questions: (l.questions || []).map((q, i) => ({ id: i + 1, ...q })),
        })),
    }))
    .filter((c) => includeDrafts || c.lessons.length > 0);
  return { app_title: db.app_title, version: db.version, chapters };
}

function findLesson(db, id) {
  for (const c of db.chapters) {
    const i = c.lessons.findIndex((l) => l.id === id);
    if (i >= 0) return { chapter: c, index: i, lesson: c.lessons[i] };
  }
  return null;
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
    return { text, options, correct };
  });
}

async function serveAudio(request, env, key) {
  const range = request.headers.get("range");
  const obj = await env.AUDIO.get(key, range ? { range: request.headers } : undefined);
  if (!obj) return new Response("Not found", { status: 404, headers: CORS });
  const headers = new Headers(CORS);
  obj.writeHttpMetadata(headers);
  headers.set("etag", obj.httpEtag);
  headers.set("accept-ranges", "bytes");
  headers.set("cache-control", "public, max-age=31536000, immutable");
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

const EXT = { "audio/mpeg": "mp3", "audio/mp4": "m4a", "audio/x-m4a": "m4a", "audio/aac": "aac", "audio/ogg": "ogg", "audio/wav": "wav", "audio/x-wav": "wav", "audio/webm": "webm" };

async function admin(request, env, path) {
  if (!env.ADMIN_PASSWORD || !safeEqual(request.headers.get("x-admin-key") || "", env.ADMIN_PASSWORD))
    return err("Пароли нодуруст", 401);

  const method = request.method;
  const now = Math.floor(Date.now() / 1000);
  const body = async () => { try { return await request.json(); } catch { return {}; } };
  const done = async (db, extra = {}) => json({ ok: true, ...extra, content: shape(await writeDb(env, db), true) });
  let m;

  if (path === "/api/admin/login" && method === "POST") return json({ ok: true });
  const db = await readDb(env);
  if (path === "/api/admin/content" && method === "GET") return json(shape(db, true));

  if (path === "/api/admin/settings" && method === "PUT") {
    const t = String((await body()).app_title || "").trim();
    if (!t) return err("Ном холӣ аст");
    db.app_title = t;
    return done(db);
  }

  if (path === "/api/admin/chapters" && method === "POST") {
    const title = String((await body()).title || "").trim();
    if (!title) return err("Номи боб холӣ аст");
    const id = db.next_id++;
    db.chapters.push({ id, title, lessons: [] });
    return done(db, { id });
  }
  if ((m = path.match(/^\/api\/admin\/chapters\/(\d+)$/))) {
    const id = Number(m[1]);
    const c = db.chapters.find((x) => x.id === id);
    if (!c) return err("Боб ёфт нашуд", 404);
    if (method === "PUT") {
      const title = String((await body()).title || "").trim();
      if (!title) return err("Номи боб холӣ аст");
      c.title = title;
      return done(db);
    }
    if (method === "DELETE") {
      for (const l of c.lessons) if (l.audio_key) await env.AUDIO.delete(l.audio_key);
      db.chapters = db.chapters.filter((x) => x.id !== id);
      return done(db);
    }
  }

  if (path === "/api/admin/lessons" && method === "POST") {
    const b = await body();
    const title = String(b.title || "").trim();
    const c = db.chapters.find((x) => x.id === Number(b.chapter_id));
    if (!title) return err("Номи дарс холӣ аст");
    if (!c) return err("Боб интихоб нашудааст");
    const id = db.next_id++;
    c.lessons.push({ id, title, description: String(b.description || ""), pass_percent: clampPct(b.pass_percent ?? 70),
      published: false, audio_key: null, audio_size: 0, audio_type: "audio/mpeg", duration: 0, questions: [], updated_at: now });
    return done(db, { id });
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)$/))) {
    const id = Number(m[1]);
    const f = findLesson(db, id);
    if (!f) return err("Дарс ёфт нашуд", 404);
    const l = f.lesson;
    if (method === "PUT") {
      const b = await body();
      if (b.questions !== undefined) {
        try { l.questions = cleanQuestions(b.questions); } catch (e) { return err(e.message); }
      }
      if (b.title !== undefined && String(b.title).trim()) l.title = String(b.title).trim();
      if (b.description !== undefined) l.description = String(b.description);
      if (b.pass_percent !== undefined) l.pass_percent = clampPct(b.pass_percent);
      if (b.published !== undefined) {
        if (b.published && !l.audio_key) return err("Аввал аудиоро бор кунед");
        l.published = !!b.published;
      }
      const target = Number(b.chapter_id);
      if (target && target !== f.chapter.id) {
        const c2 = db.chapters.find((x) => x.id === target);
        if (c2) { f.chapter.lessons.splice(f.index, 1); c2.lessons.push(l); }
      }
      l.updated_at = now;
      return done(db);
    }
    if (method === "DELETE") {
      if (l.audio_key) await env.AUDIO.delete(l.audio_key);
      f.chapter.lessons.splice(f.index, 1);
      return done(db);
    }
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/audio$/)) && method === "PUT") {
    const id = Number(m[1]);
    const f = findLesson(db, id);
    if (!f) return err("Дарс ёфт нашуд", 404);
    const type = (request.headers.get("content-type") || "audio/mpeg").split(";")[0].trim();
    if (!type.startsWith("audio/") && type !== "video/mp4") return err("Танҳо файли аудио");
    const size = Number(request.headers.get("content-length") || 0);
    if (!size) return err("Файл холӣ аст");
    const audioType = type === "video/mp4" ? "audio/mp4" : type;
    const key = `lesson-${id}-${Date.now().toString(36)}.${EXT[audioType] || "mp3"}`;
    await env.AUDIO.put(key, request.body, { httpMetadata: { contentType: audioType } });
    const old = f.lesson.audio_key;
    Object.assign(f.lesson, {
      audio_key: key, audio_size: size, audio_type: audioType,
      duration: Math.max(0, Math.round(Number(request.headers.get("x-duration") || 0))), updated_at: now,
    });
    const res = await done(db, { audio: `/audio/${key}` });
    if (old) await env.AUDIO.delete(old);
    return res;
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/questions$/)) && method === "PUT") {
    const f = findLesson(db, Number(m[1]));
    if (!f) return err("Дарс ёфт нашуд", 404);
    try { f.lesson.questions = cleanQuestions(await body()); } catch (e) { return err(e.message); }
    f.lesson.updated_at = now;
    return done(db, { count: f.lesson.questions.length });
  }
  if (path === "/api/admin/reorder" && method === "POST") {
    const b = await body();
    if (Array.isArray(b.chapters)) {
      const order = b.chapters.map(Number);
      db.chapters.sort((a, z) => order.indexOf(a.id) - order.indexOf(z.id));
      return done(db);
    }
    if (Array.isArray(b.lessons)) {
      const order = b.lessons.map(Number);
      for (const c of db.chapters)
        if (c.lessons.some((l) => order.includes(l.id)))
          c.lessons.sort((a, z) => order.indexOf(a.id) - order.indexOf(z.id));
      return done(db);
    }
    return err("Формати нодуруст");
  }
  return err("Ёфт нашуд", 404);
}

export default {
  async fetch(request, env) {
    const path = new URL(request.url).pathname;
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    try {
      if (path === "/api/content" && request.method === "GET")
        return json(shape(await readDb(env), false), 200, { "cache-control": "public, max-age=30" });
      if (path.startsWith("/audio/") && (request.method === "GET" || request.method === "HEAD")) {
        const key = decodeURIComponent(path.slice(7));
        if (!/^[\w.-]+$/.test(key)) return err("Нодуруст");
        return serveAudio(request, env, key);
      }
      if (path.startsWith("/api/admin/")) return await admin(request, env, path);
      if (path.startsWith("/api/")) return err("Ёфт нашуд", 404);
      return env.ASSETS.fetch(request);
    } catch (e) {
      console.error(e);
      return err("Хатои сервер: " + (e?.message || e), 500);
    }
  },
};
