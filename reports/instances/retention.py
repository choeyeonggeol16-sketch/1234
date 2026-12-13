"""A live tower must not pin its last attacker or former match listener."""
import subprocess as sp
import os
import sys
from pathlib import Path
import tempfile
here=Path(__file__).resolve().parent
jdk=Path(os.environ["JAVA_HOME"])/"bin" if os.getenv("JAVA_HOME") else Path()
root=Path(sys.argv[1]).resolve()
name="TowerReachabilityCheck"
for version in ("before","after"):
    base=root/version
    with tempfile.TemporaryDirectory(prefix="tower-gc-") as d:
        src=(root if version=="before" else Path.cwd())/"src"
        cp=os.pathsep.join(map(str,[d,base/"checks",base/"fixture",base/"production",here/"lib/*",src]))
        sp.run([jdk/"javac","--enable-preview","--release","21","-proc:none","-encoding","UTF-8",
                "-sourcepath","","-cp",cp,"-d",d,here/"extras"/(name+".java")],cwd=d,timeout=90,check=True)
        print(version,flush=True)
        sp.run([jdk/"java","--enable-preview","-XX:+UseSerialGC","-Xmx512m","-ea","-cp",cp,name],
               cwd=d,timeout=100,check=True)
