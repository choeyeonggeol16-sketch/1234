// 능력치 계산에 쓰이는 상태를 보관한다.
package l1j.server.server.utils;

import java.util.Arrays;

import l1j.server.server.model.Instance.User;

public class StatContext {
    private final int classType;
    private final int statValue;
    private int targetType;
    private final int[] stats = new int[6];
    private final int[] pureStats = new int[6];

    public StatContext(int classType, int statValue) {
        this.classType = classType;
        this.statValue = statValue;
        Arrays.fill(this.stats, -1);
    }

    public int getClassType() { return classType; }
    public int getStatValue() { return statValue; }
    public int getTargetType() { return targetType; }

    public void setStat(int index, int value) {
        if (index >= 0 && index < stats.length) {
            this.stats[index] = value;
        }
    }

    public boolean resolve(User pc) {
        if (pc == null) return false;

        final boolean redistributing = pc.getReturnStat() != 0;
        final var stage = redistributing ? pc.rst : null;
        this.targetType = 0;
        resolveStat(0, stage == null ? pc.GetStatStr() : stage.basestr + stage.str, pc.GetAddedStatStr());
        resolveStat(1, stage == null ? pc.GetStatInt() : stage.baseint + stage.Int, pc.GetAddedStatInt());
        resolveStat(2, stage == null ? pc.GetStatWis() : stage.basewis + stage.wis, pc.GetAddedStatWis());
        resolveStat(3, stage == null ? pc.GetStatDex() : stage.basedex + stage.dex, pc.GetAddedStatDex());
        resolveStat(4, stage == null ? pc.GetStatCon() : stage.basecon + stage.con, pc.GetAddedStatCon());
        resolveStat(5, stage == null ? pc.GetStatCha() : stage.basecha + stage.cha, pc.GetAddedStatCha());
        return redistributing || targetType > 0;
    }

    private void resolveStat(int index, int pure, int added) {
        final int currentTotal = effective(pure + added);
        final int preview = stats[index] == -1 ? currentTotal : effective(stats[index]);
        stats[index] = preview;
        pureStats[index] = effective(preview == currentTotal ? pure : preview - added);
        if (targetType == 0 && preview != currentTotal) targetType = index + 1;
    }

    private static int effective(int stat) { return Math.clamp(stat, 0, 127); }

    public int getTotalStat(int index) { return stats[index]; }
    public int getPureStat(int index) { return pureStats[index]; }

    public int[] getStats() {
        return stats.clone();
    }
}
