"""Verify identical call sites and binding sequences affected in the second pass."""
from pathlib import Path
import subprocess as sp
import re
formatted='01efca6637a9974ede06a8b730c790f0a30c7b8a'
root=Path('src/l1j/server/server')
def old(p):
    return sp.check_output(['git','show',formatted+':'+str(p)],text=True)
user=root/'storage/cached/CUser.java'
bind=r'                for \(int remaining = (\d+); remaining > 0; --remaining\) \{\n                    ps\.setInt\(\+\+index, values\[ni\+\+\]\);\n                \}\n'
assert re.findall(bind,user.read_text())==['30','6','9']
expanded=re.sub(bind,lambda x:'                ps.setInt(++index, values[ni++]);\n'*int(x[1]),user.read_text())
assert expanded==old(user)
print('PASS CUser integer binds 30 + 6 + 9 expand to byte-identical source including other setters and SQL')
pat=root/'model/network/core/cs/packet'
quest=pat/'NpcQuestHtmlCommands.java'
service=pat/'NpcServiceHtmlCommands.java'
handler=pat/'NpcResidenceCommands.java'
q=old(quest)
front=service.read_text()
assert old(service)==front and old(handler)==handler.read_text()
start=q.index('        } else if (s.equalsIgnoreCase("contract1")) {')
end=q.index('        } else {\n            NpcRegionalHtmlCommands.handle(',start)
block=q[start:end]
assert quest.read_text()==(q[:start]+q[end:]).replace('import l1j.server.server.model.CCastleLocation;\n','').replace('import l1j.server.server.model.quest.CQuestSystem;\n','')
assert front.count(block)==1
forward='NpcQuestHtmlCommands.handle(client, pc, obj, objid, s, s2, htmlid, templateId);'
assert front.index(block)<front.index(forward)
assert not re.search(r'\bs\s*=(?!=)',q)
uses=[f for f in root.rglob('*.java') if 'NpcQuestHtmlCommands.' in f.read_text() or 'NpcQuestHtmlCommands::' in f.read_text()]
assert uses==[service] and front.count('NpcQuestHtmlCommands.')==1
assert 'if (!enroll && !leave && !"ask".equalsIgnoreCase(command)) return false;' in handler.read_text()
print('PASS NPC same branch exists before sole dispatch with unchanged command and no alternate caller')
