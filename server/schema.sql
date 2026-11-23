-- Базаи дарсҳо ва тестҳо
CREATE TABLE IF NOT EXISTS chapters (
  id        INTEGER PRIMARY KEY AUTOINCREMENT,
  title     TEXT    NOT NULL,
  position  INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS lessons (
  id            INTEGER PRIMARY KEY AUTOINCREMENT,
  chapter_id    INTEGER NOT NULL REFERENCES chapters(id) ON DELETE CASCADE,
  title         TEXT    NOT NULL,
  description   TEXT    NOT NULL DEFAULT '',
  position      INTEGER NOT NULL DEFAULT 0,
  audio_key     TEXT,
  audio_size    INTEGER NOT NULL DEFAULT 0,
  audio_type    TEXT    NOT NULL DEFAULT 'audio/mpeg',
  duration      INTEGER NOT NULL DEFAULT 0,
  pass_percent  INTEGER NOT NULL DEFAULT 70,
  published     INTEGER NOT NULL DEFAULT 0,
  updated_at    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS questions (
  id         INTEGER PRIMARY KEY AUTOINCREMENT,
  lesson_id  INTEGER NOT NULL REFERENCES lessons(id) ON DELETE CASCADE,
  position   INTEGER NOT NULL DEFAULT 0,
  text       TEXT    NOT NULL,
  options    TEXT    NOT NULL,   -- JSON array of strings
  correct    INTEGER NOT NULL    -- index into options
);

CREATE TABLE IF NOT EXISTS meta (
  key    TEXT PRIMARY KEY,
  value  TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_lessons_chapter ON lessons(chapter_id, position);
CREATE INDEX IF NOT EXISTS idx_questions_lesson ON questions(lesson_id, position);
INSERT OR IGNORE INTO meta(key, value) VALUES ('app_title', 'Дарсҳои забони арабӣ');
INSERT OR IGNORE INTO meta(key, value) VALUES ('version', '1');
