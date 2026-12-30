import json, os, subprocess
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
def api(path, *a):
    return json.loads(subprocess.run(["curl", "-sf", "-A", "Mozilla/5.0", "-H", f"x-admin-key: {P}", *a, S + path], check=True, capture_output=True).stdout)
d = api("/api/admin/content")
c = next(c for c in d["chapters"] if c["title"] == "Байна Ядайк 2А")
json.dump([{k: v for k, v in l.items()} for l in c["lessons"][:5]], open("/tmp/out.json", "w"), ensure_ascii=False)
print("хонда шуд:", len(c["lessons"]))
