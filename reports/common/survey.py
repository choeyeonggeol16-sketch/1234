"""Static file census and receiver-query call sites. Counts are lexical, not runtime traffic."""
from collections import Counter
from pathlib import Path
import re,sys

roots=[Path(sys.argv[1]).resolve()/'src',Path.cwd()/'src']
def category(p):
    name=p.as_posix()
    for key,family in [
        ('/model/network/', 'network'),('/packets/', 'protocol'),('/model/npc/', 'npc'),
        ('/model/ai/','npc'),('/model/Instance/','instances'),('/model/world/', 'world'),
        ('/model/map/','world'),('/model/character/', 'character'),('/model/item/','item'),
        ('/model/inventory/', 'inventory'),('/storage/', 'storage'),('/datatables/', 'tables'),
        ('/model/', 'model-other'),('/swing/', 'ui')]:
        if key in name:return family
    return 'other'

strip=re.compile(r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'')
calls=re.compile(r'\.\s*(getVisiblePlayer|getVisiblePlayerFast|getRecognizePlayer|GetNeighborUsers|GetRecognizeUsers|borrowVisiblePlayerFast|borrowMoveBroadcastPlayers)\s*\(')
def scan(root):
    files={p.relative_to(root):p.read_bytes() for p in root.rglob('*.java')}
    matches=[]
    for name,code in sorted(files.items()):
        text=strip.sub(lambda m:'\n'*m[0].count('\n')+' ',code.decode('utf-8'))
        for m in calls.finditer(text):
            matches.append((m[1],name,text.count('\n',0,m.start(1))+1))
    return files,matches
(old,b),(new,a)=map(scan,roots)
assert old.keys()==new.keys() and len(old)==1696
changed={p for p in old if old[p]!=new[p]}
assert len(changed)==35
print('PASS',len(old),'Java files in each tree,',len(changed),'changed')
print('group files changed')
for group,n in sorted(Counter(map(category,old)).items()):
    print(group,n,sum(category(p)==group for p in changed))
print('qualified_call before after')
for key in sorted({k for k,p,l in b+a}):
    print(key,sum(k==key for k,p,l in b),sum(k==key for k,p,l in a))
for tag,sites in [('before',b),('after',a)]:
    rows=[p for key,p,_ in sites if key.startswith('get')]
    print('owned list calls',tag,len(rows),'in',len(set(rows)),'files')
print('remaining qualified owned-list calls')
for key,p,line in a:
    if key.startswith('get'):print(p,line,key)
