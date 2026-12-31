# Савтҳои нав: калид танҳо дар ҳамин иҷро сохта мешавад, файлҳо рамзгузорӣ шуда меоянд.
import json, os, subprocess, time, urllib.parse
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
sh = lambda *a, **k: subprocess.run(a, check=True, capture_output=True, **k).stdout
def api(method, path, data=None, file=None, hdr=()):
    c = ["curl", "-sf", "-A", "Mozilla/5.0", "-X", method, "-H", f"x-admin-key: {P}", S + path]
    for h in hdr: c += ["-H", h]
    if data is not None: c += ["-H", "content-type: application/json", "--data-binary", "@-"]
    if file: c += ["-T", file]
    return json.loads(sh(*c, input=None if data is None else json.dumps(data).encode()))
L = json.load(open("mavod/audio.json"))
sh("openssl", "req", "-x509", "-newkey", "rsa:3072", "-nodes", "-keyout", "/tmp/hs.key", "-out", "mavod/hs.pem", "-days", "2", "-subj", "/CN=mavod")
sh("git", "config", "user.name", "github-actions[bot]"); sh("git", "config", "user.email", "41898282+github-actions[bot]@users.noreply.github.com")
sh("git", "add", "mavod/hs.pem"); sh("git", "commit", "-qm", "mavod: калиди муваққатӣ [skip ci]"); sh("git", "push", "-q", "origin", "HEAD:mavod")
for _ in range(150):
    time.sleep(10); sh("git", "pull", "-q", "--ff-only", "origin", "mavod")
    if all(os.path.exists(f"mavod/a{x['n']}.enc") for x in L): break
else: raise SystemExit("файлҳо наомаданд")
content = lambda: next(c for c in api("GET", "/api/admin/content")["chapters"] if c["title"] == "Дурусу Наҳвия 2")
ch = content()
for x in L:
    f = f"/tmp/{x['n']}.m4a"
    sh("openssl", "smime", "-decrypt", "-binary", "-inform", "DER", "-in", f"mavod/a{x['n']}.enc", "-inkey", "/tmp/hs.key", "-out", f)
    assert sh("sha256sum", f).decode().split()[0] == x["sha"]
    t = f"Дарси {x['n']}"
    old = next((l for l in ch["lessons"] if l["title"] == t or f"n{x['n']}" == l.get("description")), None)
    assert old and old["id"] == 519 + x["n"] and not old.get("material")
    i = old["id"] if old else api("POST", "/api/admin/lessons", {"chapter_id": ch["id"], "title": t, "kind": "audio"})["id"]
    api("PUT", f"/api/admin/lessons/{i}/audio", file=f, hdr=["content-type: audio/mp4", "x-name: " + urllib.parse.quote(t + ".m4a"), f"x-duration: {x['dur']}"])
    print(t, "сабт шуд", i)
json.dump([{k: v for k, v in l.items() if k != "questions"} for l in content()["lessons"]], open("/tmp/out.json", "w"), ensure_ascii=False)
