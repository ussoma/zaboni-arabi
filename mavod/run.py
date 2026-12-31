import json, os, subprocess
S, P = os.environ["SERVER"], os.environ["ADMIN_PASSWORD"]
def api(method, path, data=None):
    c = ["curl", "-sf", "-A", "Mozilla/5.0", "-X", method, "-H", f"x-admin-key: {P}", S + path]
    if data is not None: c += ["-H", "content-type: application/json", "--data-binary", "@-"]
    return json.loads(subprocess.run(c, check=True, capture_output=True, input=None if data is None else json.dumps(data).encode()).stdout)
D = json.load(open("mavod/change.json"))
get = lambda: {l["id"]: l for c in api("GET", "/api/admin/content")["chapters"] if c["title"] == "Дурусу Наҳвия 2" for l in c["lessons"]}
b = get()
for x in D["lessons"]:
    l = b[x["id"]]; assert l["title"] == x["old_title"] and not l["material"] and not l["questions"] and l["audio"], x["old_title"]
api("PUT", "/api/admin/i18n/fa", {"exact": D["fa"]}); print("дарӣ:", len(D["fa"]))
for x in D["lessons"]:
    api("PUT", f"/api/admin/lessons/{x['id']}", {k: x[k] for k in ("title", "description", "material", "questions")} | {"status": "published"})
a = get()
print("дуруст:", all(a[x["id"]]["material"] == x["material"] and a[x["id"]]["title"] == x["title"] and len(a[x["id"]]["questions"]) == len(x["questions"]) and a[x["id"]]["status"] == "published" and a[x["id"]]["audio"] == b[x["id"]]["audio"] for x in D["lessons"]))
json.dump(list(a.values()), open("/tmp/out.json", "w"), ensure_ascii=False)
