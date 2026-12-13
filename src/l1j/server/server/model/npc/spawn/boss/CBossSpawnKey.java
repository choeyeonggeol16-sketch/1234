// 각 보스의 배치 기록을 구분할 고유 식별값을 만든다.
package l1j.server.server.model.npc.spawn.boss;

record CBossSpawnKey(int npcId, int x, int y, int mapId) {
    static CBossSpawnKey of(CNpcSpawnDefine define) {
        return new CBossSpawnKey(define.getNpcId(), define.getX(), define.getY(), define.getMap());
    }
}
