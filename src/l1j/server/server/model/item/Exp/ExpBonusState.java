package l1j.server.server.model.item.Exp;

import l1j.server.server.model.character.skill.L1SkillId;

public final class ExpBonusState {

    // Bits 0–2 in SkillEffectContainer belong to CCreatureTrigger.
    static final int DRAGON_SET = 1 << 3;
    static final int HUNTER_BLESS = 1 << 4;
    static final int HUNTER_BLESS3 = 1 << 5;
    static final int TOGO_BUFF = 1 << 6;
    static final int COMA_B = 1 << 7;
    static final int EXP_POTION = 1 << 8;
    static final int TAM_FRUIT_5 = 1 << 9;
    static final int EXP_BUFF = 1 << 10;
    static final int LEVEL_UP_BONUS = 1 << 11;
    static final int COMBO_BUFF = 1 << 12;
    static final int EXP_BONUS_10 = 1 << 13;
    static final int EXP_BONUS_20 = 1 << 14;
    static final int COOKING_1_7_N = 1 << 15;
    static final int COOKING_1_7_S = 1 << 16;
    static final int COOKING_1_15_N = 1 << 17;
    static final int COOKING_1_15_S = 1 << 18;
    static final int SPECIAL_GROWTH_BLESSING = 1 << 19;
    static final int COOKING_1_23_N = 1 << 20;
    static final int COOKING_1_23_S = 1 << 21;
    static final int TRAINING_CHICKEN_SOUP = 1 << 22;
    static final int COOK_GROW = 1 << 23;
    static final int COOK_GROW_1 = 1 << 24;
    static final int COOK_POWER = 1 << 25;
    static final int MISO_SOUP = 1 << 26;
    static final int METIS_SOUP = 1 << 27;
    static final int EMERALD_YES = 1 << 28;
    static final int DRAGON_PUPLE = 1 << 29;
    static final int DRAGON_TOPAZ = 1 << 30;

    /** Map a lifetime change to an experience flag without allocating bonus state. */
    public static int activeSkillBit(int skillId) {
        return switch (skillId) {
            case L1SkillId.DRAGON_SET -> DRAGON_SET;
            case L1SkillId.HUNTER_BLESS -> HUNTER_BLESS;
            case L1SkillId.HUNTER_BLESS3 -> HUNTER_BLESS3;
            case L1SkillId.TOGO_BUFF -> TOGO_BUFF;
            case L1SkillId.COMA_B -> COMA_B;
            case L1SkillId.EXP_POTION -> EXP_POTION;
            case L1SkillId.Tam_Fruit5 -> TAM_FRUIT_5;
            case L1SkillId.EXP_BUFF -> EXP_BUFF;
            case L1SkillId.레벨업보너스 -> LEVEL_UP_BONUS;
            case L1SkillId.COMBO_BUFF -> COMBO_BUFF;
            case L1SkillId.경험치10 -> EXP_BONUS_10;
            case L1SkillId.경험치보너스20 -> EXP_BONUS_20;
            case L1SkillId.COOKING_1_7_N -> COOKING_1_7_N;
            case L1SkillId.COOKING_1_7_S -> COOKING_1_7_S;
            case L1SkillId.COOKING_1_15_N -> COOKING_1_15_N;
            case L1SkillId.COOKING_1_15_S -> COOKING_1_15_S;
            case L1SkillId.BUFF_특별한성장축복 -> SPECIAL_GROWTH_BLESSING;
            case L1SkillId.COOKING_1_23_N -> COOKING_1_23_N;
            case L1SkillId.COOKING_1_23_S -> COOKING_1_23_S;
            case L1SkillId.수련자의닭고기스프 -> TRAINING_CHICKEN_SOUP;
            case L1SkillId.COOK_GROW -> COOK_GROW;
            case L1SkillId.COOK_GROW_1 -> COOK_GROW_1;
            case L1SkillId.천하장사버프 -> COOK_POWER;
            case L1SkillId.miso1 -> MISO_SOUP;
            case L1SkillId.메티스정성스프 -> METIS_SOUP;
            case L1SkillId.EMERALD_YES -> EMERALD_YES;
            case L1SkillId.DRAGON_PUPLE -> DRAGON_PUPLE;
            case L1SkillId.DRAGON_TOPAZ -> DRAGON_TOPAZ;
            default -> 0;
        };
    }

    // 인형(+%) 합산 : 1.0 + dollAdd
    private double dollAdd = 0.0;

    // 아르카(+%) 합산 : 1.0 + arkaAdd
    private double arkaAdd = 0.0;

    // 문장류(곱셈) : 기본 1.0
    private double ins1 = 1.0; // 900020 (성장)
    private double ins2 = 1.0; // 900093 (완력)
    private double ins3 = 1.0; // 900094 (민첩)
    private double ins4 = 1.0; // 900095 (지식)
    private double ins5 = 1.0; // 900099 (회복)
    
    // ---- Doll ----
    public double getDollMul() { return 1.0 + dollAdd; }
    public void addDollDelta(double delta) { dollAdd += delta; }

    // ---- Arka / Equip ----
    public double getArkaMul() { return 1.0 + arkaAdd; }
    public void addArkaDelta(double delta) { arkaAdd += delta; }

    // ---- Insignia ----
    public double getInsigniaMul() { return ins1 * ins2 * ins3 * ins4 * ins5; }

    public void setIns1(double v) { ins1 = v; }
    public void setIns2(double v) { ins2 = v; }
    public void setIns3(double v) { ins3 = v; }
    public void setIns4(double v) { ins4 = v; }
    public void setIns5(double v) { ins5 = v; }
    
}
