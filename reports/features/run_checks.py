"""Test cases loaded by verify.py after compiling both checkouts and their fixtures."""
import hashlib, os, re, shutil, subprocess as sp
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

def exercise(out,here,source,jobs,java,rename_text):
    lib=here/'lib'
    tasks=[]
    def add(group,name,*args,v='after',label=None):
        tasks.append((v,group,name,list(args),label or name))
    for v in source:
        for name in ['CatalogEquivalence','GiftTest','RowsCheck','WindowCheck','RewardRows','PacketCheck']:
            add('common',name,v,v=v)
        add('effects','EffectCheck',v=v)
        add('ranking','RankingTest',v=v)
        add('route','RouteCheck',v,v=v)
        add('card','CardCheck','trace.bin',v=v)
    add('common','CatalogEquivalence','legacy',label='LegacyCatalog')
    add('party','PartyBoardTest')
    for k in ['RaceQuit','RaceRetention','RankRetention','RankReload','GrantTest','GroundTest','GiveUiTest']:
        add('memory',k,'after')
    add('memory','RaceConcurrent')
    for k in ['normal','near','far']:add('memory','TimerTest',k,'true',label='TimerTest-'+k)
    for k in ['PrideTest','TicketTest','InnKeyTest','ProtectionTest','ManagerListTest','WarehouseTest']:
        add('memory',k,'true')
    for k in ['RaceTest','NpcLifecycle','WorldEventTest','ZoneTest','CacheOwnershipTest','PoolCheck',
              'ScratchCheck','AdditionalScratch','GroundEdges']:
        add('memory',k)
    add('memory','DisplayTest','0')
    for k in ['MarketEquivalence','LargeMarket','PledgeTest','PledgeSize','ShopEquivalence',
              'RaceEquivalence','RaceTest','AttendanceCatalogCheck']:
        add('off',k,'after',label='off-'+k)
    for k in ['RecipeCheck','AuctionEquivalence','MonsterBookCheck','BoxCheck','JoinCheck','EnchantCheck','AuctionSnapshotTest']:
        add({'BoxCheck':'box','JoinCheck':'join','EnchantCheck':'enchant'}.get(k,'gameplay'),k,'after')
    def execute(task):
        v,group,name,args,label=task
        wd=out/v
        root=wd/'run'
        cwd=root/label
        cwd.mkdir(exist_ok=True,parents=True)
        cfg=cwd/'config'
        cfg.mkdir(exist_ok=True)
        (cfg/'bug_race.properties').touch()
        (cfg/'pride_system.properties').write_text('UseSystem=true\nPrideItemId=4100205\nNeedAdenaCount=1000000\n')
        directory=(wd/'tests'/('gameplay/'+group if group in ('box','join','enchant') else group))
        text=(directory/(name+'.java')).read_text()
        match=re.search(r'^package ([^;]+);',text,re.M)
        main=(match[1]+'.' if match else '')+name
        src=source[v]
        cp=f'{wd/group}:{wd}/memory:{wd}/production:{lib}/*:{src}'
        if name=='RaceEquivalence': cp=f'{wd}/track:{cp}'
        opts=['-javaagent:'+str(wd/'size.jar')] if name=='PledgeSize' else []
        if name=='RowsCheck':
            opts+=['-Dbase.defs='+str(source['before']/'script/definitions')]
            shutil.copy(here/'types.tsv',cwd)
            targets=(directory/'targets.tsv').read_text()
            (cwd/'targets.tsv').write_text(rename_text(targets) if v=='after' else targets)
        elif name=='CatalogEquivalence':
            defs=source['before' if label=='LegacyCatalog' else v]/'script/definitions'
            for key in ('npc','trap'):
                opts+=['-Drkern.definition.'+key+'='+str(defs/(key+'.tsv'))]
        elif name=='CardCheck':shutil.copy(directory/'commands.txt.ref',cwd)
        elif name=='RouteCheck':shutil.copy(out/'router/ids.txt',cwd)
        with (root/(label+'.log')).open('wb') as log,(root/(label+'.err')).open('wb') as err:
            cmd=[java,'--enable-preview','-Xmx768m','-ea','-Dfixed=true','-Dtest.src='+str(src),
                 '-Djava.util.prefs.userRoot='+str(cwd/'prefs'),*opts,'-cp',cp,main,*args]
            result=sp.run(cmd,cwd=cwd,timeout=150,stdout=log,stderr=err)
        print('PASS' if result.returncode==0 else 'FAIL',v,label,flush=True)
        return result.returncode==0
    with ThreadPoolExecutor(max_workers=jobs) as pool:
        ok=list(pool.map(execute,tasks))
    if not all(ok):raise AssertionError([t[4] for t,b in zip(tasks,ok) if not b])
    def verify(path1,path2,rows=False):
        a,b=path1.read_bytes(),path2.read_bytes()
        if rows:
            a,b=[b'\n'.join(x for x in value.splitlines() if x.startswith(b'equivalence')) for value in (a,b)]
        if not a or a!=b:raise AssertionError((path1,path2))
        print('MATCH',path2.name,hashlib.sha256(a).hexdigest())
    old,new=(out/v/'run' for v in ('before','after'))
    for key in ('EffectCheck','RankingTest','RowsCheck','GiftTest','CatalogEquivalence','WindowCheck','RewardRows','PacketCheck'):
        verify(old/(key+'.log'),new/(key+'.log'),key=='GiftTest')
    verify(old/'CatalogEquivalence.log',new/'LegacyCatalog.log')
    verify(old/'RewardRows/rewards.bin',new/'RewardRows/rewards.bin')
    verify(old/'CardCheck/trace.bin',new/'CardCheck/trace.bin')
    verify(old/'RouteCheck/before.txt',new/'RouteCheck/after.txt')
    for label,expected in [line.split() for line in (here/'previous.sha256').read_text().splitlines()]:
        if hashlib.sha256((new/(label+'.log')).read_bytes()).hexdigest()!=expected:
            raise AssertionError('Output changed compared with c5e0713: '+label)
    print('PASS 14 prior behavior logs matched c5e0713')
    print('PASS total JVM runs',len(tasks),flush=True)
