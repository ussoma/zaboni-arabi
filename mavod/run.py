import os, subprocess
S = os.environ["SERVER"]
g = lambda p: subprocess.run(["curl", "-si", "-A", "Mozilla/5.0", S + p], capture_output=True).stdout.decode()
h = g("/app/"); print("matHtml:", h.count("matHtml(L.material, L.book)"), "дарозӣ", len(h)); print(h[:900].split("<!")[0]); print(g("/api/version")[-60:]); print(g("/app/index.html")[:300])
print(g("/api/apk-version")[-100:])
open("/tmp/out.json", "w").write("{}")
