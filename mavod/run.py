import os, subprocess
open("/tmp/out.json","wb").write(subprocess.run(["curl","-sf","-A","Mozilla/5.0",os.environ["SERVER"]+"/api/i18n/fa"],check=True,capture_output=True).stdout); print("хонда шуд")
