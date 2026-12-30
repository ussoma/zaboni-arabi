import json, os, subprocess
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
d = json.loads(subprocess.run(["curl", "-sf", "-A", "Mozilla/5.0", "-H", f"x-admin-key: {P}", S + "/api/admin/content"], check=True, capture_output=True).stdout)
json.dump([{"title": c["title"], "lessons": [{k: v for k, v in l.items() if k != "questions"} | {"nq": len(l.get("questions") or [])} for l in c["lessons"]]} for c in d["chapters"]], open("/tmp/out.json", "w"), ensure_ascii=False)
print("хонда шуд")
