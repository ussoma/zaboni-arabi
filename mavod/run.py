import json, os, subprocess, hashlib
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
def api(method, path, data=None):
    c = ["curl", "-sf", "-A", "Mozilla/5.0", "-X", method, "-H", f"x-admin-key: {P}", S + path]
    if data is not None: c += ["-H", "content-type: application/json", "--data-binary", "@-"]
    return json.loads(subprocess.run(c, check=True, capture_output=True, input=None if data is None else json.dumps(data).encode()).stdout)
D = json.load(open("mavod/change.json")); W = {x["id"] for x in D["lessons"]}
get = lambda: {l["id"]: l for c in api("GET", "/api/admin/content")["chapters"] for l in c["lessons"] if l["id"] in W}
b = get()
for x in D["lessons"]: assert hashlib.sha256(b[x["id"]]["material"].encode()).hexdigest() == x["old"], x["id"]
api("PUT", "/api/admin/i18n/fa", {"exact": D["fa"]}); print("дарӣ:", len(D["fa"]))
for x in D["lessons"]:
    l = b[x["id"]]
    api("PUT", f"/api/admin/lessons/{x['id']}", {"title": l["title"], "description": l["description"], "material": x["material"], "status": l["status"]} | ({"questions": x["questions"]} if "questions" in x else {}))
a = get()
print("дуруст:", all(a[i]["material"] == x["material"] and all(a[i][k] == b[i][k] for k in ("title", "description", "status", "published", "audio", "duration", "pass_percent")) and len(a[i]["questions"]) == len(b[i]["questions"]) == 31 for x in D["lessons"] for i in [x["id"]]))
json.dump(list(a.values()), open("/tmp/out.json", "w"), ensure_ascii=False)
