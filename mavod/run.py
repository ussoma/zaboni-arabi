import json, os, subprocess
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
d = json.loads(subprocess.run(["curl", "-sf", "-A", "Mozilla/5.0", "-H", f"x-admin-key: {P}", S + "/api/admin/content"], check=True, capture_output=True).stdout)
o = {k: v for k, v in d.items() if k != "chapters"}
o["ch"] = [{"title": c["title"], "lessons": c["lessons"]} for c in d["chapters"] if "Ядайк 1" in c["title"]]
json.dump(o, open("/tmp/out.json", "w"), ensure_ascii=False); print("хонда шуд")
