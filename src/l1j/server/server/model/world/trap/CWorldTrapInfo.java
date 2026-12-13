// 함정의 효과와 발동 조건에 필요한 설정값을 읽어 보관한다.
package l1j.server.server.model.world.trap;

import java.sql.ResultSet;
import java.sql.SQLException;

import l1j.server.server.model.item.CDefinitionScript;

record CWorldTrapInfo(int id, String type, int gfxId, boolean detectable, int base, int dice,
        int diceCount, String poisonType, int poisonDelay, int poisonTime, int poisonDamage,
        int monsterNpcId, int monsterCount, int teleportX, int teleportY, int teleportMapId,
        int skillId, int skillTimeSeconds) {

    static CWorldTrapInfo read(ResultSet row, int id) throws SQLException {
        return readDefinition(CDefinitionScript.Row.jdbc(row), id);
    }

    static CWorldTrapInfo read(CDefinitionScript.Rows row, int id) throws SQLException {
        return readDefinition(row, id);
    }

    private static CWorldTrapInfo readDefinition(CDefinitionScript.Row row, int id) throws SQLException {
        return new CWorldTrapInfo(id, row.getString("type"), row.getInt("gfxId"),
                row.getBoolean("isDetectionable"), row.getInt("base"), row.getInt("dice"),
                row.getInt("diceCount"), row.getString("poisonType"), row.getInt("poisonDelay"),
                row.getInt("poisonTime"), row.getInt("poisonDamage"), row.getInt("monsterNpcId"),
                row.getInt("monsterCount"), row.getInt("teleportX"), row.getInt("teleportY"),
                row.getInt("teleportMapId"), row.getInt("skillId"), row.getInt("skillTimeSeconds"));
    }
}
