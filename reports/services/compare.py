"""Exercise both builds in fresh JVMs, then repeat the five service checks."""
from pathlib import Path
import os
import subprocess as sp
import sys
import tempfile

root = Path.cwd()
here = Path(__file__).resolve().parent
out = Path(sys.argv[1]).resolve()
jdk = Path(os.environ["JAVA_HOME"])/"bin" if os.getenv("JAVA_HOME") else Path()
new = ['AnnounceServiceCheck','PostServiceCheck','QuestServiceCheck','FishServiceCheck','BookmarkServiceCheck']
community = ['LogoutLiveCheck','OfferLiveCheck','GroupLiveCheck','PledgeLiveCheck','MarketLiveCheck','FriendLiveCheck']
prior = ['CapacityDbCheck','OwnerDbCheck','AccountDbCheck','ItemDbCheck','SaveDbCheck']
storage = 'fecec311296e4bf1a004b43ae755093dac227dce'
previous = '152c8e5a76bc297fea9a9e0b890493148fe2882b'
with (out/'community.tar').open('wb') as dest:
    sp.run(['git','archive',previous,'reports/community/tests'],stdout=dest,check=True)
sp.run(['tar','xf','community.tar'],cwd=out,check=True)
prevtests=out/'reports/community/tests'
with (out/'storage.tar').open('wb') as dest:
    sp.run(['git','archive',storage,'reports/storage/tests'],stdout=dest,check=True)
sp.run(['tar','xf','storage.tar'],cwd=out,check=True)
sources = sorted((here/'tests').glob('*.java'))+[out/'reports/storage/tests'/(name+'.java') for name in prior]
sources += [prevtests/(name+'.java') for name in community]
prior += community
assert {p.stem for p in sources} == set(new+prior)

def compile_tests(version):
    work=out/version
    target=work/'checks'
    target.mkdir(exist_ok=True)
    cp=os.pathsep.join(map(str,[work/'production',here/'lib'/'*']))
    wire=work/'wire'
    wire.mkdir(exist_ok=True)
    for dest,files in [(target,sources),(wire,[prevtests/'wire/CUserSocket.java'])]:
        sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','--enable-preview','--release','21','-proc:none',
                '-encoding','UTF-8','-sourcepath','','-cp',cp,'-d',dest,*files],cwd=work,check=True,timeout=180)

def exercise(version,name):
    work=out/version
    src=(out if version=='before' else root)/'src'
    cp=os.pathsep.join(map(str,[work/'checks',work/'fixture',work/'production',here/'lib'/'*',src]))
    if name in ('FriendLiveCheck','OfferLiveCheck','BookmarkServiceCheck'):
        cp=str(work/'wire')+os.pathsep+cp
    args=[jdk/'java','--enable-preview','-ea','-Xmx768m','-XX:TieredStopAtLevel=1','-XX:ActiveProcessorCount=4',
          '--add-opens=java.desktop/java.awt.event=ALL-UNNAMED','-Djava.util.prefs.userRoot=prefs',
          '-Drkern.dbwork=true','-Drkern.community=true','-Drkern.services='+str(version=='after').lower(),'-cp',cp,name,src]
    if name == 'AnnounceServiceCheck':
        args.append(here/'servermacro.example.tsv')
    with tempfile.TemporaryDirectory(prefix='services-test-') as temp:
        result=sp.run(args,stdout=sp.PIPE,stderr=sp.PIPE,cwd=temp,timeout=150,text=True)
    if result.returncode != 0 or 'PASS ' not in result.stdout:
        raise AssertionError((version,name,result.stdout,result.stderr))
    if result.stderr: print('stderr',name,version,result.stderr,file=sys.stderr)
    return result.stdout

def functional(log):
    return [line for line in log.splitlines() if line.startswith('PASS ')]

def measurement(line):
    return any(tag in line for tag in ('Bytes=', 'bytesPerSend='))

def stable(log):
    return [line for line in log.splitlines() if not measurement(line)]

for version in ('before','after'):
    compile_tests(version)
for name in new+prior:
    pair=[]
    for version in ('before','after'):
        result=exercise(version,name)
        (out/version/(name+'.txt')).write_text(result)
        pair.append(functional(result))
        print('PASS',version,name,flush=True)
    if pair[0]!=pair[1]: raise AssertionError((name,pair))
    print('MATCH',name,flush=True)
print('PASS all',len(new+prior),'comparisons',flush=True)

repeats=0
for iteration in (1,2):
    for version in ('before','after'):
        for name in new:
            result=exercise(version,name)
            original=(out/version/(name+'.txt')).read_text()
            if stable(result)!=stable(original): raise AssertionError((version,name,result))
            print('PASS repeat',iteration,version,name,flush=True)
            for line in result.splitlines():
                if measurement(line): print(line)
            repeats+=1
print('PASS repeated JVMs',repeats)
