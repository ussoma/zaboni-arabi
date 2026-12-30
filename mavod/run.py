import json, os, subprocess, hashlib
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
def api(path, body=None):
    a = []
    if body is not None:
        json.dump(body, open("/tmp/b.json", "w"), ensure_ascii=False); a = ["-X", "PUT", "-H", "content-type: application/json", "--data-binary", "@/tmp/b.json"]
    return json.loads(subprocess.run(["curl", "-sf", "-A", "Mozilla/5.0", "-H", f"x-admin-key: {P}", *a, S + path], check=True, capture_output=True).stdout)
get = lambda: {l["id"]: l for c in api("/api/admin/content")["chapters"] if c["title"] == "Байна Ядайк 2А" for l in c["lessons"]}
ch = json.load(open("mavod/change.json")); cur = get()
for x in ch["lessons"]:  # танҳо агар матн аз вақти хондан тағйир наёфта бошад
    l = cur[x["id"]]
    assert l["title"] == x["title"] and hashlib.sha256(l["material"].encode()).hexdigest() == x["sha"], f"дарси {x['id']} дигар шудааст"
r = api("/api/admin/i18n/fa", {"exact": ch["fa"]}); print("дарӣ:", r.get("ok"), r.get("exact_count"))
for x in ch["lessons"]:
    api(f"/api/admin/lessons/{x['id']}", {"material": x["material"]}); print("нигоҳ дошта шуд", x["id"])
after = get()
print("дуруст:", all(after[x["id"]]["material"] == x["material"] for x in ch["lessons"]))
json.dump(list(after.values()), open("/tmp/out.json", "w"), ensure_ascii=False)
