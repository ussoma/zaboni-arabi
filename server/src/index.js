// Сервери «Дарсҳои забони арабӣ» — Cloudflare Worker + D1 + R2
//
// Public:
//   GET  /api/content            -> all published chapters, lessons and questions
//   GET  /audio/:key             -> lesson audio (supports Range)
// Admin (header  X-Admin-Key: <ADMIN_PASSWORD>):
//   GET    /api/admin/content    -> everything, including drafts
//   POST   /api/admin/chapters             {title}
//   PUT    /api/admin/chapters/:id         {title}
//   DELETE /api/admin/chapters/:id
//   POST   /api/admin/lessons              {chapter_id,title,description,pass_percent}
//   PUT    /api/admin/lessons/:id          {title,description,pass_percent,published,chapter_id}
//   DELETE /api/admin/lessons/:id
//   PUT    /api/admin/lessons/:id/audio    raw body, headers Content-Type, X-Duration
//   PUT    /api/admin/lessons/:id/questions  [{text,options:[..],correct}]
//   POST   /api/admin/reorder              {chapters:[id..]} | {lessons:[id..]}
//   PUT    /api/admin/settings             {app_title}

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
  if (typeof a !== "string" || typeof b !== "string") return false;
  const enc = new TextEncoder();
  const x = enc.encode(a), y = enc.encode(b);
  let diff = x.length ^ y.length;
  for (let i = 0; i < Math.max(x.length, y.length); i++) diff |= (x[i] || 0) ^ (y[i] || 0);
  return diff === 0;
}

async function bumpVersion(env) {
  await env.DB.prepare("UPDATE meta SET value = CAST(value AS INTEGER) + 1 WHERE key = 'version'").run();
}

async function loadContent(env, { includeDrafts }) {
  const [chapters, lessons, questions, meta] = await env.DB.batch([
    env.DB.prepare("SELECT id, title, position FROM chapters ORDER BY position, id"),
    env.DB.prepare(
      `SELECT id, chapter_id, title, description, position, audio_key, audio_size, audio_type,
              duration, pass_percent, published, updated_at
       FROM lessons ${includeDrafts ? "" : "WHERE published = 1 AND audio_key IS NOT NULL"}
       ORDER BY position, id`
    ),
    env.DB.prepare("SELECT id, lesson_id, position, text, options, correct FROM questions ORDER BY position, id"),
    env.DB.prepare("SELECT key, value FROM meta"),
  ]);

  const m = Object.fromEntries(meta.results.map((r) => [r.key, r.value]));
  const qByLesson = {};
  for (const q of questions.results) {
    (qByLesson[q.lesson_id] ||= []).push({
      id: q.id,
      text: q.text,
      options: JSON.parse(q.options),
      correct: q.correct,
    });
  }
  const lByChapter = {};
  for (const l of lessons.results) {
    (lByChapter[l.chapter_id] ||= []).push({
      id: l.id,
      title: l.title,
      description: l.description,
      audio: l.audio_key ? `/audio/${l.audio_key}` : null,
      audio_size: l.audio_size,
      audio_type: l.audio_type,
      duration: l.duration,
      pass_percent: l.pass_percent,
      published: !!l.published,
      updated_at: l.updated_at,
      questions: qByLesson[l.id] || [],
    });
  }
  const out = chapters.results
    .map((c) => ({ id: c.id, title: c.title, lessons: lByChapter[c.id] || [] }))
    .filter((c) => includeDrafts || c.lessons.length > 0);

  return { app_title: m.app_title, version: Number(m.version || 1), chapters: out };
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
  const key = request.headers.get("x-admin-key");
  if (!env.ADMIN_PASSWORD || !safeEqual(key || "", env.ADMIN_PASSWORD)) return err("Пароли нодуруст", 401);

  const method = request.method;
  const now = Math.floor(Date.now() / 1000);
  const body = async () => { try { return await request.json(); } catch { return {}; } };
  let m;

  if (path === "/api/admin/login" && method === "POST") return json({ ok: true });

  if (path === "/api/admin/content" && method === "GET")
    return json(await loadContent(env, { includeDrafts: true }));

  if (path === "/api/admin/settings" && method === "PUT") {
    const b = await body();
    const t = String(b.app_title || "").trim();
    if (!t) return err("Ном холӣ аст");
    await env.DB.prepare("INSERT INTO meta(key,value) VALUES('app_title',?) ON CONFLICT(key) DO UPDATE SET value=excluded.value").bind(t).run();
    await bumpVersion(env);
    return json({ ok: true });
  }

  // chapters
  if (path === "/api/admin/chapters" && method === "POST") {
    const b = await body();
    const title = String(b.title || "").trim();
    if (!title) return err("Номи боб холӣ аст");
    const pos = (await env.DB.prepare("SELECT COALESCE(MAX(position),0)+1 AS p FROM chapters").first()).p;
    const r = await env.DB.prepare("INSERT INTO chapters(title, position) VALUES(?, ?) RETURNING id").bind(title, pos).first();
    await bumpVersion(env);
    return json({ id: r.id });
  }
  if ((m = path.match(/^\/api\/admin\/chapters\/(\d+)$/))) {
    const id = Number(m[1]);
    if (method === "PUT") {
      const b = await body();
      const title = String(b.title || "").trim();
      if (!title) return err("Номи боб холӣ аст");
      await env.DB.prepare("UPDATE chapters SET title=? WHERE id=?").bind(title, id).run();
      await bumpVersion(env);
      return json({ ok: true });
    }
    if (method === "DELETE") {
      const keys = await env.DB.prepare("SELECT audio_key FROM lessons WHERE chapter_id=? AND audio_key IS NOT NULL").bind(id).all();
      for (const k of keys.results) await env.AUDIO.delete(k.audio_key);
      await env.DB.batch([
        env.DB.prepare("DELETE FROM questions WHERE lesson_id IN (SELECT id FROM lessons WHERE chapter_id=?)").bind(id),
        env.DB.prepare("DELETE FROM lessons WHERE chapter_id=?").bind(id),
        env.DB.prepare("DELETE FROM chapters WHERE id=?").bind(id),
      ]);
      await bumpVersion(env);
      return json({ ok: true });
    }
  }

  // lessons
  if (path === "/api/admin/lessons" && method === "POST") {
    const b = await body();
    const title = String(b.title || "").trim();
    const chapter = Number(b.chapter_id);
    if (!title) return err("Номи дарс холӣ аст");
    if (!chapter) return err("Боб интихоб нашудааст");
    const pos = (await env.DB.prepare("SELECT COALESCE(MAX(position),0)+1 AS p FROM lessons").first()).p;
    const r = await env.DB.prepare(
      "INSERT INTO lessons(chapter_id,title,description,position,pass_percent,published,updated_at) VALUES(?,?,?,?,?,0,?) RETURNING id"
    ).bind(chapter, title, String(b.description || ""), pos, clampPct(b.pass_percent), now).first();
    await bumpVersion(env);
    return json({ id: r.id });
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)$/))) {
    const id = Number(m[1]);
    if (method === "PUT") {
      const b = await body();
      const cur = await env.DB.prepare("SELECT * FROM lessons WHERE id=?").bind(id).first();
      if (!cur) return err("Дарс ёфт нашуд", 404);
      const published = b.published === undefined ? cur.published : b.published ? 1 : 0;
      if (published && !cur.audio_key) return err("Аввал аудиоро бор кунед");
      await env.DB.prepare(
        "UPDATE lessons SET title=?, description=?, pass_percent=?, published=?, chapter_id=?, updated_at=? WHERE id=?"
      ).bind(
        String(b.title ?? cur.title).trim() || cur.title,
        String(b.description ?? cur.description),
        b.pass_percent === undefined ? cur.pass_percent : clampPct(b.pass_percent),
        published,
        Number(b.chapter_id || cur.chapter_id),
        now, id
      ).run();
      await bumpVersion(env);
      return json({ ok: true });
    }
    if (method === "DELETE") {
      const cur = await env.DB.prepare("SELECT audio_key FROM lessons WHERE id=?").bind(id).first();
      if (cur?.audio_key) await env.AUDIO.delete(cur.audio_key);
      await env.DB.batch([
        env.DB.prepare("DELETE FROM questions WHERE lesson_id=?").bind(id),
        env.DB.prepare("DELETE FROM lessons WHERE id=?").bind(id),
      ]);
      await bumpVersion(env);
      return json({ ok: true });
    }
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/audio$/)) && method === "PUT") {
    const id = Number(m[1]);
    const cur = await env.DB.prepare("SELECT audio_key FROM lessons WHERE id=?").bind(id).first();
    if (!cur) return err("Дарс ёфт нашуд", 404);
    const type = (request.headers.get("content-type") || "audio/mpeg").split(";")[0].trim();
    if (!type.startsWith("audio/") && !type.startsWith("video/mp4")) return err("Танҳо файли аудио");
    const size = Number(request.headers.get("content-length") || 0);
    if (!size) return err("Файл холӣ аст");
    const audioType = type === "video/mp4" ? "audio/mp4" : type;
    const key = `lesson-${id}-${Date.now().toString(36)}.${EXT[audioType] || "mp3"}`;
    await env.AUDIO.put(key, request.body, { httpMetadata: { contentType: audioType } });
    const duration = Math.max(0, Math.round(Number(request.headers.get("x-duration") || 0)));
    await env.DB.prepare("UPDATE lessons SET audio_key=?, audio_size=?, audio_type=?, duration=?, updated_at=? WHERE id=?")
      .bind(key, size, audioType, duration, now, id).run();
    if (cur.audio_key) await env.AUDIO.delete(cur.audio_key);
    await bumpVersion(env);
    return json({ ok: true, audio: `/audio/${key}` });
  }
  if ((m = path.match(/^\/api\/admin\/lessons\/(\d+)\/questions$/)) && method === "PUT") {
    const id = Number(m[1]);
    const list = await body();
    if (!Array.isArray(list)) return err("Формати нодуруст");
    const clean = [];
    for (const [i, q] of list.entries()) {
      const text = String(q.text || "").trim();
      const options = (Array.isArray(q.options) ? q.options : []).map((o) => String(o).trim()).filter(Boolean);
      const correct = Number(q.correct);
      if (!text) return err(`Саволи ${i + 1}: матн холӣ аст`);
      if (options.length < 2) return err(`Саволи ${i + 1}: камаш 2 ҷавоб лозим аст`);
      if (!(correct >= 0 && correct < options.length)) return err(`Саволи ${i + 1}: ҷавоби дурустро қайд кунед`);
      clean.push({ text, options, correct });
    }
    await env.DB.batch([
      env.DB.prepare("DELETE FROM questions WHERE lesson_id=?").bind(id),
      ...clean.map((q, i) =>
        env.DB.prepare("INSERT INTO questions(lesson_id,position,text,options,correct) VALUES(?,?,?,?,?)")
          .bind(id, i + 1, q.text, JSON.stringify(q.options), q.correct)
      ),
      env.DB.prepare("UPDATE lessons SET updated_at=? WHERE id=?").bind(now, id),
    ]);
    await bumpVersion(env);
    return json({ ok: true, count: clean.length });
  }

  if (path === "/api/admin/reorder" && method === "POST") {
    const b = await body();
    const table = Array.isArray(b.chapters) ? "chapters" : Array.isArray(b.lessons) ? "lessons" : null;
    if (!table) return err("Формати нодуруст");
    const ids = b[table].map(Number);
    await env.DB.batch(ids.map((id, i) => env.DB.prepare(`UPDATE ${table} SET position=? WHERE id=?`).bind(i + 1, id)));
    await bumpVersion(env);
    return json({ ok: true });
  }

  return err("Ёфт нашуд", 404);
}

function clampPct(v) {
  const n = Math.round(Number(v));
  return Number.isFinite(n) ? Math.min(100, Math.max(0, n)) : 70;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });

    try {
      if (path === "/api/content" && request.method === "GET") {
        const data = await loadContent(env, { includeDrafts: false });
        return json(data, 200, { "cache-control": "public, max-age=30" });
      }
      if (path.startsWith("/audio/") && (request.method === "GET" || request.method === "HEAD")) {
        const key = decodeURIComponent(path.slice(7));
        if (!/^[\w.-]+$/.test(key)) return err("Нодуруст", 400);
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
