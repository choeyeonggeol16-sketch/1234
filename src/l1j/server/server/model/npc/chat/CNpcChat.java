// NPC가 상황에 따라 말할 대사와 출력 정보를 담는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.npc.chat;

public record CNpcChat(int npcId, int timing, int startDelayMs,
        String line1, String line2, String line3, String line4, String line5,
        int intervalMs, boolean shout, boolean worldChat, boolean repeat, int repeatIntervalMs, int gameTime) {

    public String line(int index) {
        return switch (index) {
            case 0 -> line1;
            case 1 -> line2;
            case 2 -> line3;
            case 3 -> line4;
            case 4 -> line5;
            default -> null;
        };
    }

    public boolean hasTextFrom(int index) {
        for (int i = index; i < 5; i++) {
            String text = line(i);
            if (text != null && !text.isEmpty()) return true;
        }
        return false;
    }
}
