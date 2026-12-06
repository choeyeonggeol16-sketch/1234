package l1j.server.server.packets.Protocol.MainServer.Proto;

import java.util.Arrays;

import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;
import l1j.server.server.utils.CPCParamDB;
import l1j.server.server.utils.StatContext;

public final class SC_CHAR_STAT extends ProtoPacket {

	public static final int Str = 1, Int = 2, Wis = 3, Dex = 4, Con = 5, Cha = 6;

	public static final int Stat_Str = 0x30, Stat_Int = 0x38, Stat_Wis = 0x40;
	public static final int Stat_Dex = 0x48, Stat_Con = 0x50, Stat_Cha = 0x58;

	public static final int STAT_REFRESH = 0xEA;
	public static final int STAT_VIEW = 0xE7;

	private static final int SC_STAT_DETAIL  = 0x01E3;
	private static final int SC_STAT_VIEW    = 0x01E7;
	private static final int SC_STAT_REFRESH = 0x01EA;

	private static final int MODE_CLIENT_ALLOC   = 1;
	private static final int MODE_PC_STAT_CHANGE = 2;
	private static final int MODE_STAT_REFRESH   = 3;
	private static final int MODE_STAT_VIEW      = 4;
	private static final int NO_BASE_MAXIMUM = -1;

	private final int _mode;
	private final int _type;
	private final int _value;

	private final int _v1, _v2, _v3, _v4, _v5, _v6;
	private final int _baseMaximum;


    private static final ThreadLocal<int[]> DETAIL_VALUES = ThreadLocal.withInitial(() -> new int[6]);

    public static SC_CHAR_STAT create(CUserSocket client, StatContext stx) {
        if (client == null || stx == null) return null;

        final int[] detail = allocationDetail(client.getActiveChar(), stx);
        return new SC_CHAR_STAT(MODE_CLIENT_ALLOC, stx.getTargetType(), stx.getStatValue() * 2,
                detail[0], detail[1], detail[2], detail[3], detail[4], detail[5]);
    }

    public static SC_CHAR_STAT create(L1PcInstance pc, int settingType, int statType) {
        final int[] detail = liveDetail(pc, statType);
        return new SC_CHAR_STAT(MODE_PC_STAT_CHANGE, statType, settingType,
                detail[0], detail[1], detail[2], detail[3], detail[4], detail[5], baseMaximum(pc, statType));
    }

    private static int[] allocationDetail(L1PcInstance pc, StatContext context) {
        final int stat = context.getTargetType();
        if (stat < Str || stat > Con) return emptyDetail();
        final int index = stat - 1;
        return statDetail(stat, context.getClassType(), context.getTotalStat(index), context.getPureStat(index),
                context.getTotalStat(Str - 1), context.getTotalStat(Con - 1), previewVital(pc, stat));
    }

    private static int[] liveDetail(L1PcInstance pc, int statType) {
        if (pc == null) return emptyDetail();
        final int str = pc.GetTotalStatStr();
        final int con = pc.GetTotalStatCon();
        final int type = pc.getType();
        return switch (statType) {
            case Stat_Str -> statDetail(Str, type, str, pc.GetStatStr(), str, con, 0);
            case Stat_Int -> statDetail(Int, type, pc.GetTotalStatInt(), pc.GetStatInt(), str, con, 0);
            case Stat_Wis -> statDetail(Wis, type, pc.GetTotalStatWis(), pc.GetStatWis(), str, con, previewVital(pc, Wis));
            case Stat_Dex -> statDetail(Dex, type, pc.GetTotalStatDex(), pc.GetStatDex(), str, con, 0);
            case Stat_Con -> statDetail(Con, type, con, pc.GetStatCon(), str, con, previewVital(pc, Con));
            default -> emptyDetail();
        };
    }

    private static int[] emptyDetail() {
        final int[] values = DETAIL_VALUES.get();
        Arrays.fill(values, 0);
        return values;
    }

    private static int previewVital(L1PcInstance pc, int stat) {
        return stat == Wis || stat == Con ? getHpMpValue(pc, stat == Con) : 0;
    }

    private static int[] statDetail(int stat, int type, int total, int pure, int totalStr, int totalCon,
            int previewVital) {
        final int[] values = emptyDetail();
        switch (stat) {
            case Str -> {
                values[0] = CPCParamDB.meleeDamage(total, pure);
                values[1] = CPCParamDB.meleeHit(total, pure);
                values[2] = CPCParamDB.meleeCritical(total, pure);
                values[3] = CPCParamDB.최대소지무게(totalStr, totalCon);
            }
            case Int -> {
                values[0] = CPCParamDB.마법대미지(total, pure);
                values[1] = CPCParamDB.마법적중(total, pure);
                values[2] = CPCParamDB.마법치명타(total, pure);
                values[3] = CPCParamDB.마법보너스(type, total);
                values[4] = CPCParamDB.엠소모감소(total);
            }
            case Wis -> {
                values[0] = CPCParamDB.naturalMpRegen(0, total, pure);
                values[1] = CPCParamDB.bluePotionRegen(total, pure);
                values[2] = CPCParamDB.마법방어(type, total);
                values[3] = CPCParamDB.MinincreaseMp(type, pure);
                values[4] = CPCParamDB.MaxincreaseMp(type, pure);
                values[5] = previewVital;
            }
            case Dex -> {
                values[0] = CPCParamDB.rangedDamage(total, pure);
                values[1] = CPCParamDB.rangedHit(total, pure);
                values[2] = CPCParamDB.rangedCritical(total, pure);
                values[3] = CPCParamDB.물리방어력(total);
                values[4] = CPCParamDB.원거리회피(total);
            }
            case Con -> {
                values[0] = CPCParamDB.피회복틱(pure);
                values[1] = CPCParamDB.hpPotionRecoveryBonus(total, pure);
                values[2] = CPCParamDB.최대소지무게(totalStr, totalCon);
                values[3] = CPCParamDB.PureHp(type, pure);
                values[5] = previewVital;
            }
        }
        return values;
    }

	public static SC_CHAR_STAT create(L1PcInstance pc, int code) {
		if (pc == null) {
			return new SC_CHAR_STAT(
					MODE_STAT_REFRESH, code, 0,
					0, 0, 0, 0, 0, 0
			);
		}

		return new SC_CHAR_STAT(
				MODE_STAT_REFRESH,
				code,
				0,
				pc.GetStatStr(),
				pc.GetStatInt(),
				pc.GetStatWis(),
				pc.GetStatDex(),
				pc.GetStatCon(),
				pc.GetStatCha()
		);
	}


	public static SC_CHAR_STAT create(int code, int levelThreshold) {
		return new SC_CHAR_STAT(
				MODE_STAT_VIEW,
				code,
				levelThreshold,
				0, 0, 0, 0, 0, 0
		);
	}


	private SC_CHAR_STAT(int mode, int type, int value,
			int v1, int v2, int v3, int v4, int v5, int v6) {
		this(mode, type, value, v1, v2, v3, v4, v5, v6, NO_BASE_MAXIMUM);
	}

	private SC_CHAR_STAT(int mode, int type, int value,
			int v1, int v2, int v3, int v4, int v5, int v6, int baseMaximum) {
		_mode  = mode;
		_type  = type;
		_value = value;

		_v1 = v1;
		_v2 = v2;
		_v3 = v3;
		_v4 = v4;
		_v5 = v5;
		_v6 = v6;
		_baseMaximum = baseMaximum;
	}


	@Override
	public int msgId() {
		switch (_mode) {
		case MODE_STAT_VIEW:
			return SC_STAT_VIEW;

		case MODE_STAT_REFRESH:
			return SC_STAT_REFRESH;

		case MODE_CLIENT_ALLOC:
		case MODE_PC_STAT_CHANGE:
		default:
			return SC_STAT_DETAIL;
		}
	}


	@Override
	protected void body(ProtoWriter w) {
		switch (_mode) {
		case MODE_CLIENT_ALLOC:
		case MODE_PC_STAT_CHANGE:
			writeStatDetail(w, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6, _baseMaximum);
			break;

		case MODE_STAT_REFRESH:
			writeStatRefresh(w);
			break;

		case MODE_STAT_VIEW:
			writeStatView(w);
			break;
		}
	}


	private static void writeStatDetail(ProtoWriter w, int _mode, int _type, int _value,
			int _v1, int _v2, int _v3, int _v4, int _v5, int _v6, int baseMaximum) {
		w.int32(1, _value);

		final int statIndex = _mode == MODE_PC_STAT_CHANGE
				? (_type - 40) / 8
				: _type;

		switch (statIndex) {
		case Str:
			w.msg(2);
			w.int32(1, _v1);
			w.int32(2, _v2);
			w.int32(3, _v3);
			w.int32(4, _v4);
			w.end();
			break;

		case Int:
			w.msg(3);
			w.int32(1, _v1);
			w.int32(2, _v2);
			w.int32(3, _v3);
			w.int32(4, _v4);
			w.int32(5, _v5);
			w.end();
			break;

		case Wis:
			w.msg(4);
			w.int32(1, _v1);
			w.int32(2, _v2);
			w.int32(3, _v3);
			w.int32(4, _v4);
			w.int32(5, _v5);
			w.int32(6, _v6);
			if (baseMaximum != NO_BASE_MAXIMUM) w.int32(7, baseMaximum);
			w.end();
			break;

		case Dex:
			w.msg(5);
			w.int32(1, _v1);
			w.int32(2, _v2);
			w.int32(3, _v3);
			w.int32(4, _v4);
			w.int32(5, _v5);
			w.end();
			break;

		case Con:
			w.msg(6);
			w.int32(1, _v1);
			w.int32(2, _v2);
			w.int32(3, _v3);
			w.int32(4, _v4);
			w.int32(5, _v6);
			if (baseMaximum != NO_BASE_MAXIMUM) w.int32(6, baseMaximum);
			w.end();
			break;

		case Cha:
			w.msg(7);
			w.int32(1, 0);
			w.end();
			break;
		}
	}


	private void writeStatRefresh(ProtoWriter w) {
		if (_type != STAT_REFRESH)
			return;

		w.int32(1, _v1);
		w.int32(2, _v2);
		w.int32(3, _v3);
		w.int32(4, _v4);
		w.int32(5, _v5);
		w.int32(6, _v6);
	}


	private void writeStatView(ProtoWriter w) {
		if (_type != STAT_VIEW)
			return;

		final int level = _value;

		if (level == 45) {
			writeView4(w, 1, level, 3, 3, 1);
			writeView4(w, 2, level, 3, 3, 1);

			w.msg(3);
			w.int32(1, level);
			w.int32(2, 3);
			w.int32(3, 3);
			w.int32(7, 150);
			w.end();

			writeView4(w, 4, level, 3, 3, 1);

			w.msg(5);
			w.int32(1, level);
			w.int32(2, 3);
			w.int32(3, 2);
			w.int32(6, 150);
			w.end();

		} else {
			writeView3(w, 1, level, 1, 1);
			writeView3(w, 2, level, 1, 1);

			w.msg(3);
			w.int32(1, level);
			w.int32(2, 1);
			w.int32(3, 1);
			w.int32(7, level == 35 ? 100 : 50);
			w.end();

			writeView3(w, 4, level, 1, 1);

			w.msg(5);
			w.int32(1, level);
			w.int32(2, 1);

			if (level != 25)
				w.int32(3, 1);

			w.int32(6, level == 25 ? 50 : 100);
			w.end();
		}

		w.msg(6);
		w.int32(1, 0);
		w.end();
	}


	private static void writeView3(
			ProtoWriter w,
			int field,
			int v1, int v2, int v3) {

		w.msg(field);
		w.int32(1, v1);
		w.int32(2, v2);
		w.int32(3, v3);
		w.end();
	}


	private static void writeView4(
			ProtoWriter w,
			int field,
			int v1, int v2, int v3, int v4) {

		w.msg(field);
		w.int32(1, v1);
		w.int32(2, v2);
		w.int32(3, v3);
		w.int32(4, v4);
		w.end();
	}


	private static int getHpMpValue(L1PcInstance pc, boolean hp) {
		if (pc == null || pc.getReturnStat() == 0 || pc.rst == null)
			return 0;

		return hp ? pc.rst.upHp : pc.rst.upMp;
	}

	/** Character-sheet baseline, including permanent CON/WIS threshold gains. */
	private static int baseMaximum(L1PcInstance pc, int statType) {
		if (pc == null || (statType != Stat_Con && statType != Stat_Wis) || pc.getReturnStat() != 0)
			return NO_BASE_MAXIMUM;
		return statType == Stat_Con
				? Math.min(32767, pc.getBaseMaxHp() + CPCParamDB.pureHpMpBonus(pc.GetStatCon()))
				: Math.min(32767, pc.getBaseMaxMp() + CPCParamDB.pureHpMpBonus(pc.GetStatWis()));
	}


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        writeFields(w, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6, NO_BASE_MAXIMUM);
    }

    private static void writeFields(ProtoWriter w, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6, int baseMaximum) {
        switch (_mode) {
            case MODE_CLIENT_ALLOC:

            case MODE_PC_STAT_CHANGE:
                writeStatDetail(w, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6, baseMaximum);
                break;

            case MODE_STAT_REFRESH:
                writeStatRefreshDirect(w, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6);
                break;

            case MODE_STAT_VIEW:
                writeStatViewDirect(w, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6);
                break;

            }
    }
    private static int messageIdFields(int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        switch (_mode) {
            case MODE_STAT_VIEW:
                return SC_STAT_VIEW;

            case MODE_STAT_REFRESH:
                return SC_STAT_REFRESH;

            case MODE_CLIENT_ALLOC:

            case MODE_PC_STAT_CHANGE:

            default:
                return SC_STAT_DETAIL;

            }
    }

    public static boolean sendFields(L1PcInstance recipient, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6);
    }

    public static boolean sendFields(CUserSocket recipient, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        return sendFields(recipient, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6, NO_BASE_MAXIMUM);
    }

    private static boolean sendFields(CUserSocket recipient, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6, int baseMaximum) {
        final ProtoWriter writer = Proto.begin(recipient, messageIdFields(_mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6), Proto.capacityBound(1024L));
        if (writer == null) return false;
        try {
            writeFields(writer, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6, baseMaximum);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6);
        return writer.finishWithTrailer(messageIdFields(_mode, _type, _value, _v1, _v2, _v3, _v4, _v5, _v6));
    }

    private static void writeStatRefreshDirect(ProtoWriter w, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        if (_type != STAT_REFRESH) return;
            w.int32(1, _v1);
            w.int32(2, _v2);
            w.int32(3, _v3);
            w.int32(4, _v4);
            w.int32(5, _v5);
            w.int32(6, _v6);
    }

    private static void writeStatViewDirect(ProtoWriter w, int _mode, int _type, int _value, int _v1, int _v2, int _v3, int _v4, int _v5, int _v6) {
        if (_type != STAT_VIEW) return;
            final int level = _value;
            if (level == 45) {
                writeView4(w, 1, level, 3, 3, 1);
                writeView4(w, 2, level, 3, 3, 1);
                w.msg(3);
                w.int32(1, level);
                w.int32(2, 3);
                w.int32(3, 3);
                w.int32(7, 150);
                w.end();
                writeView4(w, 4, level, 3, 3, 1);
                w.msg(5);
                w.int32(1, level);
                w.int32(2, 3);
                w.int32(3, 2);
                w.int32(6, 150);
                w.end();
            } else {
                writeView3(w, 1, level, 1, 1);
                writeView3(w, 2, level, 1, 1);
                w.msg(3);
                w.int32(1, level);
                w.int32(2, 1);
                w.int32(3, 1);
                w.int32(7, level == 35 ? 100 : 50);
                w.end();
                writeView3(w, 4, level, 1, 1);
                w.msg(5);
                w.int32(1, level);
                w.int32(2, 1);
                if (level != 25) w.int32(3, 1);
                w.int32(6, level == 25 ? 50 : 100);
                w.end();
            }
            w.msg(6);
            w.int32(1, 0);
            w.end();
    }

    private static boolean sendCtor(CUserSocket protoRecipient, int mode, int type, int value, int v1, int v2, int v3, int v4, int v5, int v6) {
        int proto19_mode = 0;
        int proto19_type = 0;
        int proto19_value = 0;
        int proto19_v1 = 0;
        int proto19_v2 = 0;
        int proto19_v3 = 0;
        int proto19_v4 = 0;
        int proto19_v5 = 0;
        int proto19_v6 = 0;

            proto19_mode = mode;
            proto19_type = type;
            proto19_value = value;
            proto19_v1 = v1;
            proto19_v2 = v2;
            proto19_v3 = v3;
            proto19_v4 = v4;
            proto19_v5 = v5;
            proto19_v6 = v6;

        return sendFields(protoRecipient, proto19_mode, proto19_type, proto19_value, proto19_v1, proto19_v2, proto19_v3, proto19_v4, proto19_v5, proto19_v6);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, CUserSocket client, StatContext stx) {
        if (client == null || stx == null) return false;

        final int[] detail = allocationDetail(client.getActiveChar(), stx);
        return sendCtor(protoRecipient, MODE_CLIENT_ALLOC, stx.getTargetType(), stx.getStatValue() * 2,
                detail[0], detail[1], detail[2], detail[3], detail[4], detail[5]);
    }

    public static boolean sendCreate(L1PcInstance protoRecipient, CUserSocket client, StatContext stx) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), client, stx);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, L1PcInstance pc, int settingType, int statType) {
        final int[] detail = liveDetail(pc, statType);
        return sendFields(protoRecipient, MODE_PC_STAT_CHANGE, statType, settingType,
                detail[0], detail[1], detail[2], detail[3], detail[4], detail[5], baseMaximum(pc, statType));
    }

    public static boolean sendCreate(L1PcInstance protoRecipient, L1PcInstance pc, int settingType, int statType) {
        if (protoRecipient != null && protoRecipient == pc && settingType == 8) {
            final int flag = switch (statType) {
                case Stat_Str -> CUserEquipment.PRESET_UI_STR;
                case Stat_Con -> CUserEquipment.PRESET_UI_CON;
                case Stat_Dex -> CUserEquipment.PRESET_UI_DEX;
                case Stat_Int -> CUserEquipment.PRESET_UI_INT;
                case Stat_Wis -> CUserEquipment.PRESET_UI_WIS;
                default -> 0;
            };
            if (flag != 0 && CUserEquipment.deferPresetUi(pc, flag)) return true;
        }
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), pc, settingType, statType);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, L1PcInstance pc, int code) {
        if (pc == null) {
                    return sendCtor(protoRecipient, MODE_STAT_REFRESH, code, 0, 0, 0, 0, 0, 0, 0);
                }

                return sendCtor(
                        protoRecipient, MODE_STAT_REFRESH, code, 0, pc.GetStatStr(), pc.GetStatInt(),
                        pc.GetStatWis(), pc.GetStatDex(), pc.GetStatCon(),
                        pc.GetStatCha());
    }

    public static boolean sendCreate(L1PcInstance protoRecipient, L1PcInstance pc, int code) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), pc, code);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, int code, int levelThreshold) {
        return sendCtor(protoRecipient, MODE_STAT_VIEW, code, levelThreshold, 0, 0, 0, 0, 0, 0);
    }

    public static boolean sendCreate(L1PcInstance protoRecipient, int code, int levelThreshold) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), code, levelThreshold);
    }
    public static boolean sendConstructed(
            CUserSocket protoRecipient, int mode, int type, int value, int v1, int v2, int v3, int v4, int v5, int v6) { return sendCtor(protoRecipient, mode, type, value, v1, v2, v3, v4, v5, v6); }

    public static boolean sendConstructed(
            L1PcInstance protoRecipient, int mode, int type, int value, int v1, int v2, int v3, int v4, int v5, int v6) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), mode, type, value, v1, v2, v3, v4, v5, v6); }

}
