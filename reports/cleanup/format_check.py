"""Audit headers, Java literals, names, original notices and emitted bytecode."""
from pathlib import Path
import subprocess as sp,os,hashlib,re,tempfile
here=Path(__file__).resolve().parent
jdk=Path(os.environ['JAVA_HOME'])/'bin' if os.getenv('JAVA_HOME') else Path()
source=Path('src').resolve()
baseline='b49d2428043eb855955278a5c38c9e544e73c000'
functional='975a0f6212783788c1be00e0288e5ef810881329'
def snapshot(name,commit):
    root=tmp/name
    root.mkdir()
    with (root/'source.tar').open('wb') as f:
        sp.run(['git','archive',commit,'src'],stdout=f,check=True)
    sp.run(['tar','xf',root/'source.tar','-C',root],check=True)
    return root/'src'
def build(src,out):
    dst=tmp/out
    dst.mkdir()
    paths=dst/'sources.args'
    names=sorted(src.rglob('*.java'))
    if len(names)!=1697:raise ValueError(len(names))
    paths.write_text(''.join('"'+str(p)+'"\n' for p in names))
    sp.run([jdk/'javac','-J-XX:TieredStopAtLevel=1','-J-Xmx2800m','-g:none','-proc:none','--enable-preview',
        '--release','21','-encoding','UTF-8','-sourcepath','','-cp',str(here/'lib'/'*'),
        '-d',dst,'@'+str(paths)],check=True,timeout=420)
    return {str(p.relative_to(dst)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(dst.rglob('*.class'))}
def check_data(previous,root):
    notice=(root/'NOTICE.txt').read_text()
    java={p.relative_to(previous) for p in previous.rglob('*.java')}
    if java!={p.relative_to(root) for p in root.rglob('*.java')}:raise AssertionError('Java path set')
    data={p.relative_to(previous) for p in previous.rglob('*') if p.is_file() and p.suffix!='.java'}
    if data|{Path('NOTICE.txt')}!={p.relative_to(root) for p in root.rglob('*') if p.is_file() and p.suffix!='.java'}:
        raise AssertionError('Non-Java path set')
    for p in data:
        if (root/p).read_bytes()!=(previous/p).read_bytes():raise AssertionError(p)
    total=0
    for p in java:
        text=(previous/p).read_text()
        if 'General Public License' not in text:continue
        [block]=[part for part in re.findall(r'/\*.*?\*/',text,re.S) if 'General Public License' in part]
        block='\n'.join(l.rstrip() for l in block.splitlines())
        [group]=[g for g in re.split(r'(?m)^\[\d+\] ',notice) if ('src/'+str(p)) in g.splitlines()]
        if block not in group:raise AssertionError(p)
        total+=1
    if total!=83:raise AssertionError(total)
    print('PASS',total,'mapped license notices (ignoring trailing whitespace),',len(data),'existing non-Java files unchanged')
with tempfile.TemporaryDirectory(prefix='java-format-') as folder:
    tmp=Path(folder)
    old=snapshot('original',baseline)
    intermediate=snapshot('dedup',functional)
    formatted=snapshot('formatted','01efca6637a9974ede06a8b730c790f0a30c7b8a')
    check_data(old,source)
    exports=['--add-exports','jdk.compiler/com.sun.tools.javac.parser=ALL-UNNAMED',
        '--add-exports','jdk.compiler/com.sun.tools.javac.util=ALL-UNNAMED']
    sp.run([jdk/'javac','-encoding','UTF-8',*exports,'-d',tmp,here/'SourceCheck.java',here/'Methods.java'],check=True)
    sp.run([jdk/'java','-XX:TieredStopAtLevel=1',*exports,'-cp',tmp,'SourceCheck',intermediate,formatted],check=True)
    print('Final source audit')
    sp.run([jdk/'java','-XX:TieredStopAtLevel=1',*exports,'-cp',tmp,'SourceCheck',old,source,'audit'],check=True)
    log=sp.check_output([jdk/'java','-XX:TieredStopAtLevel=1','-cp',tmp,'Methods',old,source],text=True)
    print(log.replace(str(old),'baseline').replace(str(source),'final'),end='')
    a=build(intermediate,'plain')
    b=build(formatted,'clean')
    diff=sorted(n for n in a.keys()|b.keys() if a.get(n)!=b.get(n))
    if not a or diff:raise AssertionError((len(diff),diff[:12]))
    digest=hashlib.sha256(''.join(f'{v}  {k}\n' for k,v in a.items()).encode()).hexdigest()
    print('PASS javac -g:none before and after comments and imports',len(a),'identical class files, SHA-256 manifest',digest)
