// 아이템 표시 정보를 전송 형식에 맞춰 기록한다.
package l1j.server.server.utils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

public class ItemPresentOutStream extends BinaryOutputStream {
    private static final int INITIAL_CAPACITY = 64;
    private static final int MAX_RETAINED_CAPACITY = 512;
    private static final int MAX_RETAINED_DESCRIPTION_INDEX = 128;
    private static final int MELEE_DAMAGE_OPTION = 47;
    private static final Charset MS949 = Charset.forName("MS949");
    private static final Logger LOG = Logger.getLogger(ItemPresentOutStream.class.getName());
    private static final AtomicLong LAST_INVALID_RECORD = new AtomicLong();
    private static final long INVALID_RECORD_LOG_INTERVAL = TimeUnit.MINUTES.toNanos(1);
    private static final ThreadLocal<ItemPresentOutStream> SCRATCH =
            ThreadLocal.withInitial(() -> new ItemPresentOutStream(INITIAL_CAPACITY));

    private static final class ItemBuffer extends ByteArrayOutputStream {
        ItemBuffer(int capacity) { super(capacity); }

        @Override public void write(int value) {
            if (count == buf.length) super.write(value);
            else buf[count++] = (byte) value;
        }

        @Override public void write(byte[] source, int offset, int length) {
            Objects.checkFromIndexSize(offset, length, source.length);
            if (length > buf.length - count) {
                super.write(source, offset, length);
            } else {
                System.arraycopy(source, offset, buf, count, length);
                count += length;
            }
        }

        @Override public int size() { return count; }
        @Override public void reset() { count = 0; }
        @Override public byte[] toByteArray() { return Arrays.copyOf(buf, count); }

        byte[] array() { return buf; }

        void reserve(int length) {
            final int required = Math.addExact(count, length);
            if (required > buf.length) buf = Arrays.copyOf(buf, Math.max(required, buf.length << 1));
        }

        void appendString(int opcode, byte[] payload) {
            reserve(Math.addExact(payload.length, 2));
            buf[count++] = (byte) opcode;
            System.arraycopy(payload, 0, buf, count, payload.length);
            count += payload.length;
            buf[count++] = 0;
        }

        void truncate(int length) { count = length; }
    }

    private final ItemBuffer buffer;
    private boolean borrowed;
    private boolean trackDescriptions;
    private int[] descriptions;
    private int descriptionCount;
    private int descriptionBytes;

    public static ItemPresentOutStream borrow() {
        return borrow(false);
    }

    public static ItemPresentOutStream borrowLegacy() {
        return borrow(true);
    }

    private static ItemPresentOutStream borrow(boolean trackDescriptions) {
        final ItemPresentOutStream out = SCRATCH.get();
        if (out.borrowed) {
            final ItemPresentOutStream nested = new ItemPresentOutStream(INITIAL_CAPACITY);
            nested.trackDescriptions = trackDescriptions;
            return nested;
        }
        out.borrowed = true;
        out.trackDescriptions = trackDescriptions;
        return out;
    }

    public int size() { return buffer.size(); }

    public byte[] buffer() { return buffer.array(); }

    @Override public void close() {
        if (!borrowed) return;
        borrowed = false;
        reset();
        trackDescriptions = false;
        if (descriptions != null && descriptions.length > MAX_RETAINED_DESCRIPTION_INDEX) descriptions = null;
        if (buffer.array().length > MAX_RETAINED_CAPACITY) SCRATCH.remove();
    }

    public void reset() {
        buffer.reset();
        descriptionCount = 0;
        descriptionBytes = 0;
    }

    public void writeText(String text) {
        if (!validString(39, text)) return;
        if (!trackDescriptions) {
            buffer.appendString(39, text.getBytes(MS949));
            return;
        }
        final int index = descriptionCount * 2;
        if (descriptions == null) descriptions = new int[16];
        else if (index == descriptions.length) descriptions = Arrays.copyOf(descriptions, index * 2);
        final int start = size();
        buffer.appendString(39, text.getBytes(MS949));
        final int length = size() - start;
        descriptions[index] = start;
        descriptions[index + 1] = length;
        descriptionCount++;
        descriptionBytes += length;
    }

    public boolean writeRequiredText(String text) {
        if (!validString(39, text)) return false;
        buffer.appendString(39, text.getBytes(MS949));
        return true;
    }

    private static boolean validString(int opcode, String text) {
        if (text == null || text.isEmpty()) return false;
        if (text.indexOf('\0') < 0) return true;
        reportInvalidRecord(opcode, text.length(), 0);
        return false;
    }

    public boolean fitToBudget(int maxBytes) {
        if (maxBytes < 0) throw new IllegalArgumentException("Negative item tooltip budget");
        final int length = size();
        if (length <= maxBytes) return true;
        final int mandatoryBytes = length - descriptionBytes;
        if (mandatoryBytes > maxBytes) return false;

        final byte[] bytes = buffer.array();
        int available = maxBytes - mandatoryBytes;
        int read = 0;
        int write = 0;
        int retained = 0;
        int retainedBytes = 0;
        for (int index = 0; index < descriptionCount * 2; index += 2) {
            final int start = descriptions[index];
            final int segmentLength = descriptions[index + 1];
            final int prefixLength = start - read;
            if (read != write) System.arraycopy(bytes, read, bytes, write, prefixLength);
            write += prefixLength;
            if (segmentLength <= available) {
                if (start != write) System.arraycopy(bytes, start, bytes, write, segmentLength);
                descriptions[retained * 2] = write;
                descriptions[retained * 2 + 1] = segmentLength;
                retained++;
                retainedBytes += segmentLength;
                write += segmentLength;
                available -= segmentLength;
            }
            read = start + segmentLength;
        }
        if (read != write) System.arraycopy(bytes, read, bytes, write, length - read);
        buffer.truncate(write + length - read);
        descriptionCount = retained;
        descriptionBytes = retainedBytes;
        return true;
    }

    private static int nativeWidth(int opcode) {
        return switch (opcode) {
            case 2, 5, 6, 8, 9, 10, 11, 12, 13, 17, 24, 27, 28, 29, 30, 35, 36, 37, 38,
                 40, 47, 48, 56, 59, 60, 63, 70, 87, 88, 93, 94, 96, 97, 99, 100, 101, 102, 103,
                 108, 109, 117, 118, 119, 120, 121, 122, 123, 124, 125, 126, 135 -> 1;
            case 14, 15, 32, 50, 90, 116 -> 2;
            case 89 -> 4;
            default -> 0;
        };
    }

    public static boolean isNativeOptionValue(int opcode, long value) {
        if (opcode == 2) return value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE;
        if (value < 0) {
            return switch (opcode) {
                case 8, 9, 10, 11, 12, 13, 17, 24, 27, 28, 29, 30, 35, 37, 38, 40, 47, 48, 56, 93 ->
                        value >= Byte.MIN_VALUE;
                case 14, 15, 32 -> value >= Short.MIN_VALUE;
                default -> false;
            };
        }
        return switch (nativeWidth(opcode)) {
            case 1 -> value <= 0xff;
            case 2 -> value <= 0xffff;
            case 4 -> value <= Integer.MAX_VALUE;
            default -> false;
        };
    }

    public boolean writeNativeOption(int opcode, long value) {
        if (!isNativeOptionValue(opcode, value)) {
            reportInvalidRecord(opcode, value, 0);
            return false;
        }
        if (value != 0) writeNumericOption(opcode, (int) value, nativeWidth(opcode));
        return true;
    }

    public boolean writeNativeFlag(int opcode) {
        if (opcode != 4 && opcode != 16 && opcode != 18 && opcode != 34 && opcode != 69) {
            reportInvalidRecord(opcode, 0, 0);
            return false;
        }
        writeC(opcode);
        return true;
    }

    public static boolean isNativePairValue(int opcode, int first, int second) {
        if (first < 0 || first > 0xff || second < 0 || second > 0xff) return false;
        return switch (opcode) {
            case 64, 95 -> (first == 0) == (second == 0);
            case 65, 107 -> true;
            default -> false;
        };
    }

    public boolean writeNativePair(int opcode, int first, int second) {
        if (!isNativePairValue(opcode, first, second)) {
            reportInvalidRecord(opcode, first, second);
            return false;
        }
        if (first == 0 && second == 0) return true;
        buffer.reserve(3);
        writeC(opcode);
        writeC(first);
        writeC(second);
        return true;
    }

    private static void reportInvalidRecord(int opcode, long first, int second) {
        final long last = LAST_INVALID_RECORD.get();
        final long now = System.nanoTime();
        if ((last == 0 || now - last >= INVALID_RECORD_LOG_INTERVAL)
                && LAST_INVALID_RECORD.compareAndSet(last, now)) {
            LOG.warning("Unrepresentable item tooltip record " + opcode + " (" + first + ", " + second + ")");
        }
    }

    public void writeNumericOption(int opcode, int value, int width) {
        if (width != 1 && width != 2 && width != 4) {
            throw new IllegalArgumentException("Unsupported item option width " + width);
        }
        buffer.reserve(width + 1);
        writeC(opcode);
        switch (width) {
            case 1 -> writeC(value);
            case 2 -> writeH(value);
            case 4 -> writeD(value);
        }
    }

	public ItemPresentOutStream() {
		this(32);
	}

	public ItemPresentOutStream(int capacity) {
		this(new ItemBuffer(capacity));
	}

	private ItemPresentOutStream(ItemBuffer buffer) {
		super(buffer);
		this.buffer = buffer;
	}

	private void writePositiveC(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 1);
	}

	private void writePositiveH(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 2);
	}

	private void writePositiveD(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 4);
	}

	public void writeDMG(int SmallDmg, int LargeDmg) {
		writeC(1);
		writeC(SmallDmg);
		writeC(LargeDmg);
	}

	public void writeLargeDMG(int DMG) {
		writeC(2);
		writeC(DMG);
	}

	public void writeDurability(int Durability) {
		writeC(3);
		writeC(Durability);
	}

	public void writeTwoHand() {
		writeC(4);
	}

	public void writeWeaponHIT(int WeaponHIT) {
		writePositiveC(5, WeaponHIT);
	}

	public void writeAddDMG(int AddDMG) {
		writePositiveC(6, AddDMG);
	}

	public void writeShortAddDMG(int AddDMG) {
		writeShortDMG(AddDMG);
	}

	public void writeClass(int Class) {
		writeC(7);
		writeC(Class);
	}

	public void writeaSTR_Bu(int STR_Bu) {
		writePositiveC(8, STR_Bu);
	}

	public void writeaDEX_Bu(int DEX_Bu) {
		writePositiveC(9, DEX_Bu);
	}

	public void writeaCON_Bu(int CON_Bu) {
		writePositiveC(10, CON_Bu);
	}

	public void writeaWIS_Bu(int WIS_Bu) {
		writePositiveC(11, WIS_Bu);
	}

	public void writeaINT_Bu(int INT_Bu) {
		writePositiveC(12, INT_Bu);
	}

	public void writeaCHA_Bu(int CHA_Bu) {
		writePositiveC(13, CHA_Bu);
	}

	public void writeAddMaxHP(int AddMaxHP) {
		writePositiveH(14, AddMaxHP);
	}

	public void writeAddMR(int AddMR) {
		writePositiveH(15, AddMR);
	}

	public void writeMpDrain() {
		writeC(16);
	}

	public void writeAddSP(int AddSP) {
		writePositiveC(17, AddSP);
	}

	public void writeHaste() {
		writeC(18);
	}

	public void writeaAcUP(int AcUP) {
		writePositiveC(19, AcUP);
	}

	public void writeAddLuck(int AddLuck) {
		writePositiveC(20, AddLuck);
	}

	public void writeFoodVolume(int FoodVolume) {
		writeC(21);
		writeH(FoodVolume);
	}

	public void writeLightRange(int LightRange) {
		writeC(22);
		writeH(LightRange);
	}

	public void writeMaterial(int Material, int Weight) {
		writeC(23);
		writeC(Material);
		writeD(Weight);
	}

	public void writeType(int type) {
		writeC(25);
		writeC(type);
	}

	public void writeLevel(int Level) {
		writeC(26);
		writeC(Level);
	}

	public void writeRegistFire(int Fire) {
		writePositiveC(27, Fire);
	}

	public void writeRegistWater(int Water) {
		writePositiveC(28, Water);
	}

	public void writeRegistWind(int Wind) {
		writePositiveC(29, Wind);
	}

	public void writeRegistEarth(int Earth) {
		writePositiveC(30, Earth);
	}

	public void writeHP(int HP) {
		writePositiveC(31, HP);
	}

	public void writeMaxMP(int MaxMP) {
		writePositiveH(32, MaxMP);
	}

	public void writeRegistSleep(int Sleep) {
		writePositiveC(33, Sleep);
	}

	public void writeHpDrain() {
		writeC(34);
	}

	public void writeLongDMG(int LongDMG) {
		writePositiveC(35, LongDMG);
	}

	public void writeLongHIT(int LongHIT) {
		writePositiveC(24, LongHIT);
	}

	public void writeAddEXP(int AddEXP) {
		writePositiveC(36, AddEXP);
	}

	public void writeAddHPPrecovery(int AddHPrecovery) {
		writePositiveC(37, AddHPrecovery);
	}

	public void writeAddMPPrecovery(int AddMPPrecovery) {
		writePositiveC(38, AddMPPrecovery);
	}

	public void writeAddStunHit(int AddStunHit) {
		if (AddStunHit <= 0) {
			return;
		}

		writeText(String.format("스턴 적중 +%d", AddStunHit));
	}

	public void writeMagicHIT(int MagicHIT) {
		writePositiveC(40, MagicHIT);
	}

	public void writeExp(int Exp) {
		writePositiveC(41, Exp);
	}

	public void writeShortDMG(int DMG) {
		writeNativeOption(MELEE_DAMAGE_OPTION, DMG);
	}

	public void writeShortHIT(int HIT) {
		writeNativeOption(48, HIT);
	}

	public void writeMagicCritical(int MagicCritical) {
		writePositiveH(50, MagicCritical);
	}

	public void writeAddAc(int Ac) {
		writePositiveC(56, Ac);
	}

	public void writeaSecond(int Second) {
		writeC(58);
		writeC(Second);
	}

	public void writePVPAddDMG(int PVPAddDMG) {
		writePositiveC(59, PVPAddDMG);
	}

	public void writePVPAddDMGdown(int PVPAddDMGdown) {
		writePositiveC(60, PVPAddDMGdown);
	}

	public void writeAutoDelete(int Delete) {
		writeC(61);
		writeD(Delete);
	}

	public void writeDMGdown(int DMGdown) {
		writePositiveC(63, DMGdown);
	}

	public void writeDMGdownprobability(int DMGdownprobability, int dmgdown) {
		if (DMGdownprobability <= 0 || dmgdown <= 0) {
			return;
		}

		writeC(64);
		writeC(DMGdownprobability);
		writeC(dmgdown);
	}

	public void writePotionrecovery(int Potionrecovery, int Percent) {
		if (Potionrecovery <= 0 && Percent <= 0) {
			return;
		}

		writeC(65);
		writeC(Math.max(0, Potionrecovery));
		writeC(Math.max(0, Percent));
	}

	public void writeAddWeightPer(int WeightPer) {
		writePositiveC(65, WeightPer);
	}

	public void writeSetItem() {
		writeC(69);
	}

	public void writePoisonImmunity() {
		writeNativeOption(70, 2);
	}

	public void writeSetItemOption(int Option) {
		writeC(71);
		writeH(Option);
	}

	public void writeMagic(String Magic) {
		if (validString(73, Magic)) buffer.appendString(73, Magic.getBytes(MS949));
	}

	public void writeMagic2(String Magic) {
		if (validString(74, Magic)) buffer.appendString(74, Magic.getBytes(MS949));
	}

	public void writeLawful(int Lawful) {
		writeC(75);
		writeC(Lawful);
	}

	public void writeSkillNumber(int number) {
		if (number < 0 || number > 0xff) {
			reportInvalidRecord(76, number, 0);
			return;
		}
		writeNumericOption(76, number, 1);
	}

	public void writeStep(int Step) {
		writeC(77);
		writeC(Step);
	}

	public void writeAttr(int Attr) {
		writeC(78);
		writeC(Attr);
	}

	public void writeUseLevel(int UseLevel) {
		writeC(79);
		writeC(UseLevel);
	}

	public void writeaHPUP(int HPUP) {
		writePositiveC(87, HPUP);
	}

	public void writeaMPUP(int MPUP) {
		writePositiveC(88, MPUP);
	}

	public void writeMagicDodge(int MagicDodge) {
		writePositiveD(89, MagicDodge);
	}

	public void writeAddWeight(int AddWeight) {
		writePositiveH(90, AddWeight);
	}

	public void writePenetrate(int Penetrate) {
		writePositiveC(94, Penetrate);
	}

	public void writeAddDmgPer(int Dmg, int Dmgper) {
		if (Dmg <= 0 || Dmgper <= 0) {
			return;
		}

		writeC(95);
		writeC(Dmg);
		writeC(Dmgper);
	}

	public void writeHealDefence(int Defence) {
		writePositiveC(96, Defence);
	}

	public void writeReductiondown(int Reductiondown) {
		writePositiveC(97, Reductiondown);
	}

	public void writeLongCritical(int longCritical) {
		writePositiveC(99, longCritical);
	}

	public void writeShortCritical(int ShortCritical) {
		writePositiveC(100, ShortCritical);
	}

	public void writeaFouslayer(int Fouslayer) {
		writePositiveC(101, Fouslayer);
	}

	public void writeaTitan(int Titan) {
		writePositiveC(102, Titan);
	}

	public void writeaPercentDmg(int Dmg) {
		writePositiveC(103, Dmg);
	}

	public void writeWeaponDmg(int SmallDmg, int LargeDmg) {
		writeNativePair(107, SmallDmg, LargeDmg);
	}

	public void writeAttrDmg(int AttrDmg) {
		writePositiveC(109, AttrDmg);
	}

	public void writeLimitLevel(int MinLevel, int MaxLevel) {
		if (MinLevel < 0 || MinLevel > 0xff || MaxLevel < 0 || MaxLevel > 0xffff) {
			reportInvalidRecord(111, MinLevel, MaxLevel);
			return;
		}
		writeC(111);
		writeC(MinLevel);
		writeH(MaxLevel);
	}

	public void writeLimitTime(int Time) {
		writeC(112);
		writeD(Time);
	}

	public static final int EFFECT_DURATION_OPCODE = 140;

	public static boolean isEffectDurationValue(long seconds) {
		return seconds > 0 && seconds <= 0xffff;
	}

	public void writeEffectDuration(long seconds) {
		if (!isEffectDurationValue(seconds)) {
			if (seconds != 0) reportInvalidRecord(EFFECT_DURATION_OPCODE, seconds, 0);
			return;
		}
		writeC(EFFECT_DURATION_OPCODE);
		writeH((int) seconds);
	}

	public void writeaBlesssomo(int Blesssomo) {
		writePositiveH(116, Blesssomo);
	}

	public void writeability_resis(int ability_resis) {
		writePositiveC(117, ability_resis);
	}

	public void writeaspirit_resis(int spirit_resis) {
		writePositiveC(118, spirit_resis);
	}

	public void writeadragonS_resis(int dragonS_resis) {
		writePositiveC(119, dragonS_resis);
	}

	public void writeafear_resis(int fear_resis) {
		writePositiveC(120, fear_resis);
	}

	public void writeaAll_resis(int All_resis) {
		writePositiveC(121, All_resis);
	}

	public void writeability_pierce(int ability_pierce) {
		writePositiveC(122, ability_pierce);
	}

	public void writeaspirit_pierce(int spirit_pierce) {
		writePositiveC(123, spirit_pierce);
	}

	public void writeadragonS_pierce(int dragonS_pierce) {
		writePositiveC(124, dragonS_pierce);
	}

	public void writeafear_pierce(int fear_pierce) {
		writePositiveC(125, fear_pierce);
	}

	public void writeaAll_pierce(int All_pierc) {
		writePositiveC(126, All_pierc);
	}

	public void writeAddStun(int AddStun) {
		if (AddStun <= 0) {
			return;
		}

		writeH(0x521);
		writeC(AddStun);
	}
}
