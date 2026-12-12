"""Code inventory. Each count is a file hit, not a leak verdict."""
from pathlib import Path
import re, json
patterns = {
 "long_lived_collections": r'\bstatic\s+(?:final\s+|volatile\s+)*(?:[\w$.]+(?:Map|Set|List|Queue|Cache|Deque)|Map|Set|List|Queue|Cache|Deque)\s*<[^;={]*>\s+\w+\s*[;=]',
 "thread_local":r'\b(?:Inheritable)?ThreadLocal\s*(?:<|\.withInitial)',
 "timers_or_pending_tasks":r'\b(?:CServerTimer|ScheduledFuture|TimerTask|ScheduledExecutorService|Future|CompletableFuture|TaskHandle)\b|\.schedule\w*\(',
 "world_registration":r'\b(?:storeObject|storeAndEnterWorld|addVisibleObject|CreateItem|createItem)\s*\(',
 "listeners_or_observers":r'\b(?:\w*Listener|\w*Observer|\w*Observable|addListener)\b',
 "queues":r'\b\w*(?:Deque|Queue)\s*(?:<|\()',
 "native_or_direct":r'\ballocateDirect\(|\bArena\.of\w+\(|\.map\(MapMode\.',
 "jdbc_or_stream":r'\b(?:Connection|PreparedStatement|ResultSet|\w*InputStream|\w*OutputStream|\w*Reader|\w*Writer)\b'
}
inventory={k:[] for k in patterns}; sources=sorted(Path('src').rglob('*.java')); lines=0
compiled={k:re.compile(v) for k,v in patterns.items()}
for path in sources:
 s=path.read_text(encoding='utf8'); lines+=len(s.splitlines())
 for name,regex in compiled.items():
  if regex.search(s):inventory[name].append(str(path))
print('files',len(sources),'lines',lines,'matched',len({p for files in inventory.values() for p in files}))
for name,files in inventory.items():print(name,len(files))
if __import__('sys').argv[1:]:
 Path(__import__('sys').argv[1]).write_text(json.dumps(inventory,indent=1,ensure_ascii=False),encoding='utf8')
