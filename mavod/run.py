import json, os, subprocess
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
d = json.loads(subprocess.run(["curl", "-sf", "-A", "Mozilla/5.0", "-H", f"x-admin-key: {P}", S + "/api/admin/content"], check=True, capture_output=True).stdout)
json.dump([{"id": c.get("id"), "title": c["title"], "lessons": [{k: l.get(k) for k in ("id", "title", "material", "status", "updated_at")} for l in c["lessons"]]} for c in d["chapters"]], open("/tmp/out.json", "w"), ensure_ascii=False)
print("хонда шуд")
