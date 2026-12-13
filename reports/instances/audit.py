"""Account for all source files and references in the name-only commit."""
from collections import Counter
from pathlib import Path
import re
import subprocess as sp
import sys
import tempfile

from names import types, words

base='3e324a1dacf9047353a7871f56523a68a4196737'
migration='a5077cd55a60bb5352730158811b68537dc8edd8'
old = Path(sys.argv[1]).resolve()/'src'
current = Path('src')
if sp.check_output(['git','rev-parse',migration+'^'],text=True).strip()!=base:
    raise AssertionError('Wrong parent')
if not (old/'script/definitions/npc.tsv').exists():
    raise SystemExit('Pass the Results directory printed by compare.py')
def index(tree):
    return {p.relative_to(tree):p for p in tree.rglob('*') if p.is_file()}

aliases={'CTower','CSignboard','CCompanion','CNpcCashShop','MessengerInstance'}
unchanged={'CCompanion','MessengerInstance'}
replacements={**words,'MJCompanionInstance':'CPet'}
pattern=re.compile(r'\b(?:'+'|'.join(replacements)+r')\b')
declaration=re.compile(r'\b(?:class|interface|record|enum)\s+(\w*Instance\w*)\b')
counts=Counter()
compat=Counter()
extra=set()
java=changed=0
with tempfile.TemporaryDirectory(prefix='rkern-names-') as d:
    archive=Path(d)/'migration.tar'
    with archive.open('wb') as output:
        sp.run(['git','archive',migration,'src'],stdout=output,check=True)
    sp.run(['tar','xf',archive,'-C',d],check=True)
    after=index(Path(d)/'src')
    final=index(current)
    if after.keys()!=final.keys(): raise AssertionError('Changed filenames after renaming')
    folded={}
    for path,original in index(old).items():
        target=path
        expected=original.read_bytes()
        if path.suffix=='.java':
            java+=1
            oldText=expected.decode('utf-8')
            target=path.with_name(types.get(path.stem,path.stem)+'.java')
            if target.stem.casefold() in folded: raise AssertionError(target)
            folded[target.stem.casefold()]=target
            def substitute(token):
                name=token[0]
                if path.name=='CObjectDB.java' and oldText[token.start()-1:token.start()]=='"':
                    if name not in aliases: raise AssertionError(name)
                    return name if name in unchanged else replacements[name]+'", "'+name
                counts[name]+=1
                return replacements[name]
            newText=pattern.sub(substitute,oldText)
            if target.name=='CInstantZoneObservable.java':
                newText=re.sub(r'[ \t]+(?=\n)','',newText)
            expected=newText.encode()
            changed+=int(oldText!=newText)
            text=final[target].read_text()
            if declaration.search(text): raise AssertionError(target)
            for token in pattern.finditer(text):
                if target.name!='CObjectDB.java' or text[token.start()-1:token.end()+1]!='"'+token[0]+'"':
                    raise AssertionError((target,token[0]))
                compat[token[0]]+=1
        elif path.as_posix()=='script/definitions/npc.tsv':
            lines=expected.splitlines(keepends=True)
            labels=Counter()
            for i in range(3,len(lines)):
                fields=lines[i].split(b'\t')
                label=fields[4].decode()
                if label in ('CSignboard','CTower'):
                    labels[label]+=1
                    fields[4]=types[label].encode()
                    lines[i]=b'\t'.join(fields)
            if labels!={'CSignboard':17,'CTower':8}: raise AssertionError(labels)
            expected=b''.join(lines)
        if after.pop(target).read_bytes()!=expected: raise AssertionError(('unexpected change in migration',target))
        if final[target].read_bytes()!=expected: extra.add(target.name)
    if after: raise AssertionError(after)
if compat!=Counter(aliases): raise AssertionError(compat)
if extra!={'CEffectTrigger.java','CBattleTower.java','CControlTower.java'}: raise AssertionError(extra)
if counts.keys()!=replacements.keys(): raise AssertionError(counts)
print('PASS migration verified for',java,'Java files, changed',changed,'and npc.tsv impl only (17 signs, 8 towers)')
print('PASS unique case-insensitive Java filenames, all 16 types renamed, zero declarations containing Instance')
print('PASS old tokens restricted to CObjectDB string aliases:',sorted(compat))
print('PASS subsequent changes only in',sorted(extra))
for name in replacements:
    print(name,'->',replacements[name],counts[name])
print('Renamed type tokens (includes declarations, imports and references)',sum(counts[t] for t in types))
