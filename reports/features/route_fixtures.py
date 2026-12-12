# Build isolated fixture classes for the public call signatures at the item routing boundary.
from pathlib import Path
import subprocess,re,sys
root=Path(sys.argv[1])
base='l1j.server.server.'
prefix='model.item.function.'
p=base+prefix
classes=['SupplementalItemActions', 'SupplementalCraftRouter','WorldItemActions','SupplementalRewardRouter','TravelAndRecoveryItems','AdvancedAbilityItems']
methods=subprocess.check_output([sys.argv[2],'-p','-c','-classpath',sys.argv[3],*(p+c for c in classes)],text=True)
ids=re.findall(r'^\s*(\d+):\s+\d+\s*$',methods.split('lookupswitch',1)[1].split('}')[0],re.M)
assert len(ids)==275
(root/'ids.txt').write_text('\n'.join(ids)+'\n')
def source(name,body):
 name=base+name
 package,c=name.rsplit('.',1)
 out=root/'stubs'/Path(name.replace('.','/')+'.java')
 out.parent.mkdir(parents=True,exist_ok=True)
 out.write_text(f"""package {package};
import l1j.server.server.model.Instance.*;
import l1j.server.server.templates.L1Item;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.item.function.RouteCheck;
public class {c} {{
    {body}
}}
""")
source('templates.L1Item','public int id; public int getItemId(){return id;}')
source('model.Instance.L1ItemInstance','public int id; public L1Item item; public L1Item getItem(){return item;} public int getId(){return id;}')
source('model.Instance.L1PcInstance','''public int level=80, elixirs=0;
    public CUserInventory inv=new CUserInventory();
    public CUserInventory getInventory(){return inv;}
    public int getLevel(){return level;}
    public int getElixirStats(){return elixirs;}''')
source('model.inventory.CUserInventory','''public L1ItemInstance src,dst;
    public L1ItemInstance GetByServerID(int id) {
        RouteCheck.lookups.add(id);
        if(src!=null && src.getId()==id)return src;
        if(dst!=null && dst.getId()==id)return dst;
        return null;
    }''')
source('model.network.core.connection.CUserSocket','public L1PcInstance pc; public L1PcInstance getActiveChar(){ return pc; }')
source('model.rank.business.RankBusiness','''public static RankBusiness getInstance(){return new RankBusiness();}
    public void onExpendiantItem(L1PcInstance pc,L1ItemInstance item) {RouteCheck.hit("RankBusiness.onExpendiantItem",pc,item);}''')
source('model.network.core.sc.packet.SC_ServerMessage','public static boolean send(L1PcInstance pc,int code){RouteCheck.hit("message",pc,code); return true;}')
source('model.network.core.sc.packet.SC_SystemMessage','public static boolean send(L1PcInstance pc,String text){RouteCheck.hit("notice",pc,text); return true;}')
methods=methods.replace(base.replace('.','/')+prefix.replace('.','/'),'')
for c,m,s in sorted(set(re.findall(r'// Method (\w+)\.(\w+):\((.*?)\)V',methods))):
 if c in classes:continue
 types=[v.split('/')[-1] if v else 'int' for v in re.findall(r'L([^;]+);|I',s)]
 params=','.join(t+' a'+str(i) for i,t in enumerate(types))
 args=','.join('a'+str(i) for i in range(len(types)))
 source(prefix+c,f'public static void {m}({params}) {{RouteCheck.hit("{c}.{m}",{args});}}')
