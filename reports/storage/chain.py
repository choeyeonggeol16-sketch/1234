"""Run after compare.py to reuse the isolated queue fixture."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile

here=Path(__file__).resolve().parent
out=Path(sys.argv[1]).resolve()
jdk=Path(os.environ["JAVA_HOME"])/"bin" if os.getenv("JAVA_HOME") else Path()
for version in ("before","after"):
    wd=out/version
    with tempfile.TemporaryDirectory(prefix="shared-queue-") as tmp:
        cp=os.pathsep.join(map(str,[tmp,wd/"checks",wd/"fixture",wd/"production",here/"lib"/"*"]))
        sp.run([jdk/"javac","-J-XX:TieredStopAtLevel=1","--enable-preview","--release","21","-proc:none",
                "-sourcepath","","-cp",cp,"-d",tmp,here/"tests/extra/ChainDbCheck.java"],cwd=tmp,check=True,timeout=90)
        print("== "+version+" ==",flush=True)
        sp.run([jdk/"java","-XX:TieredStopAtLevel=1","--enable-preview","-Xmx768m","-ea",
                "-Drkern.dbwork="+str(version=="after").lower(),"-cp",cp,"ChainDbCheck"],cwd=tmp,check=True,timeout=120)
print("PASS both chain simulations")
