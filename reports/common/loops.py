from pathlib import Path
import subprocess,re
root=Path('.')
def git(*args): return subprocess.check_output(['git','-C',str(root),*args],text=True)
syntax=re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|[{}]')
def end(t,start):
    depth=1
    for tok in syntax.finditer(t,start):
        if tok[0]=='{':depth+=1
        if tok[0]=='}':depth-=1
        if depth==0:return tok.start()
    raise ValueError(t[start:start+120])
tokenize=re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'|\w+|[^\s]',re.UNICODE)
def tokens(t):return [m[0] for m in tokenize.finditer(t) if not m[0].startswith(('//','/*'))]
def compact(t):return ''.join(tokens(t))
original=re.compile(r'for\s*\(\s*User\s+(\w+)\s*:\s*(CWorld\.getInstance\(\)|world)\s*\.(getVisiblePlayerFast|getVisiblePlayer|getRecognizePlayer)\(((?:\(CWorldObject\) )?\w+)(?:,\s*(\d+))?\)\s*\)\s*')
changed=re.compile(r'try\s*\(var neighbors\s*=\s*(.*?)\)\s*\{\s*for \(int index = 0; index < neighbors.size\(\); index\+\+\) \{\s*final User (\w+) = neighbors.get\(index\);')
n=0
for f in git('diff','c01474d16cd6af990ffcbde46c15dd25d0a58684','--name-only','--','src').splitlines():
    if not f.endswith('.java'):continue
    new=(root/f).read_text()
    if not list(changed.finditer(new)):continue
    old=git('show','c01474d16cd6af990ffcbde46c15dd25d0a58684:'+f)
    before=[]
    for m in original.finditer(old):
        name,world,kind,obj,radius=m.groups()
        call=world+'.'+('GetRecognizeUsers('+obj+')' if kind=='getRecognizePlayer' else 'GetNeighborUsers('+obj+','+(radius or '-1')+')')
        i=m.end()
        if old[i]=='{':body=old[i+1:end(old,i+1)]
        else:body=old[i:old.index(';',i)+1]
        before.append((compact(call),name,tokens(body)))
    for m in changed.finditer(new):
        call,name=m.groups()
        closing=end(new,m.end())
        assert new[closing+1:].lstrip().startswith('}'),f
        row=(compact(call),name,tokens(new[m.end():closing]))
        line=new.count('\n',0,m.start())+1
        if row not in before:
            print('MISMATCH',f,line,row[0],row[1],row[2][:18],[(it[0],it[1],it[2][:18]) for it in before])
        else:
            before.remove(row)
            print('MATCH',Path(f).name,line,row[0],name)
            n+=1
print('PASS synchronous loop bodies and radii',n)
assert n==32
