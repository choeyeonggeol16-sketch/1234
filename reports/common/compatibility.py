"""Explicit, checked public field modifier change since 88b8c45."""
OWNER='l1j.server.swing.chocco'
FIELDS={
    **dict.fromkeys('first label2 stime'.split(),'javax.swing.JLabel'),
    **dict.fromkeys(('txtGlobalChat txtClanChat txtPartyChat txtWhisper txtShop txtTrade '
                     'txtWarehouse txtEnchant txtPickup txtHistory').split(),'javax.swing.JTextArea'),
    'userlist':'java.awt.List','iplist':'java.awt.List'
}
DECLARATIONS={'  public static '+typ+' '+field+';':'  public static volatile '+typ+' '+field+';'
              for field,typ in FIELDS.items()}
assert len(DECLARATIONS)==15

CONFIG_OWNER='l1j.server.Config'
RATES='RATE_XP RATE_LAWFUL RATE_KARMA RATE_DROP_ADENA RATE_DROP_ITEMS RATE_WEIGHT_LIMIT'.split()
ADDED={'  public static '+typ+' '+field+';':'  public static volatile '+typ+' '+field+';'
       for field,typ in dict(GLOBAL_CHAT_LEVEL='short',**dict.fromkeys(RATES,'double')).items()}
assert len(ADDED)==7

def adapt_api(path):
    # The old comparer treats javap output literally. Require explicit new
    # volatile declarations for these exact 15 UI and 7 Config fields and leave all else intact.
    old='                    result.add(('
    text=path.read_text()
    assert text.count(old)==1
    new=('                    if version=="before" and owner=='+repr(OWNER)+':\n'
         '                        line='+repr(DECLARATIONS)+'.get(line,line)\n'+old)
    config=('                    if version=="before" and owner=='+repr(CONFIG_OWNER)+':\n'
            '                        line='+repr(ADDED)+'.get(line,line)\n')
    path.write_text(text.replace(old,config+new))

def adapt_scratch(path):
    # Only the current-version copy inspects the new private stack.
    old='for (var list:(Object[])read(vis,"lists")) require(list==null||((List<?>)list).isEmpty(),"stale recipient");'
    new='''for (var level:(Object[])read(vis,"levels")) if(level!=null) {
                    var recipients = (List<?>)read(level, "players");
                    require(recipients != null && recipients.isEmpty(), "stale recipient");
                }'''
    inject='        adapt(tests)'
    code=path.read_text()
    assert code.count(inject)==1
    code=code.replace(inject,inject+'\n'+
        '        scratch=tests/"memory/AdditionalScratch.java"\n'+
        '        text=scratch.read_text()\n'+
        '        assert text.count('+repr(old)+')==1\n'+
        '        scratch.write_text(text.replace('+repr(old)+','+repr(new)+'))')
    path.write_text(code)
