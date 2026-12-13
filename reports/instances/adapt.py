"""Update the older suite's compile-time symbols in a private temporary directory."""
from names import rows,types

def adapt(suite):
    def change(path,old,new):
        p=suite/path
        s=p.read_text()
        if s.count(old)!=1:
            raise AssertionError((path,old))
        p.write_text(s.replace(old,new))

    # Compose the c5e0713 -> features and features -> instances name tables.
    names=suite/'types.tsv'
    head,*body=names.read_text().splitlines()
    table = [line.split('\t') for line in body]
    targets={(pkg,after) for pkg,_,after in table}
    table=[(pkg,old,types.get(current,current)) for pkg,old,current in table]
    table.extend((pkg,old,new) for pkg,old,new in rows
                 if (pkg,old) not in targets and old!='TemporaryRemovedItemInstance')
    names.write_text(head+'\n'+''.join('\t'.join(row)+'\n' for row in table))
    # The fixture for the race clock must shadow the renamed worker on its own classpath.
    change('verify.py','pattern=re.compile(',
           "rename.update(CInstanceWork='CInstantZoneWork', CInstanceEvents='CInstantZoneEvents')\npattern=re.compile(")
    change('verify.py',"'RaceEquivalence','CInstanceWork'","'RaceEquivalence','CInstantZoneWork'")
    change('verify.py',"off/'CInstanceWork.java'","off/'CInstantZoneWork.java'")
    change('tests/common/CatalogEquivalence.java','String normalized=name(impl);',
           '''String normalized=switch (impl) {
                    case "CControlTower" -> "CTower";
                    case "CSignBoard" -> "CSignboard";
                    default -> name(impl);
                };''')
    # The older check covers retained top-level types. api.py additionally covers nested types.
    change('api_check.py','                    result.add((',
           '''                        line=line.replace(" HasItemInstance("," Have(")
                        line=line.replace(" new_namechat_isntance("," newNameChat(")
                        line=line.replace(" sendNew_namechat_isntance("," sendNameChat(")
                        line=line.replace("public void add_damage_listeners(","public synchronized void add_damage_listeners(")
                    result.add((''')
