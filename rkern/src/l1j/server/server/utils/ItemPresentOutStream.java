package l1j.server.server.utils;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.logging.Logger;

public class ItemPresentOutStream extends BinaryOutputStream {
    private static final int INITIAL_CAPACITY = 64;
    private static final int MAX_RETAINED_CAPACITY = 512;
    private static final int MAX_RETAINED_DESCRIPTION_INDEX = 128;
    private static final int MELEE_DAMAGE_OPTION = 47;
    private static final Charset MS949 = Charset.forName("MS949");
    private static final Logger LOG = Logger.getLogger(ItemPresentOutStream.class.getName());
    private static final AtomicLong LAST_INVALID_RECORD = new AtomicLong();
    private static final AtomicLongArray LAST_EXACT_TEXT_RECORD = new AtomicLongArray(256);
    private static final long INVALID_RECORD_LOG_INTERVAL = TimeUnit.MINUTES.toNanos(1);
    private static final ThreadLocal<ItemPresentOutStream> SCRATCH =
            ThreadLocal.withInitial(() -> new ItemPresentOutStream(INITIAL_CAPACITY));

    // One writer owns the bytes. Use ByteArrayOutputStream's original growth
    // path only when the retained array is too small for a write.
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

    /** Thread-confined. Finish a write or take an owned copy before closing. */
    public static ItemPresentOutStream borrow() {
        return borrow(false);
    }

    /** Track complete optional description records for an unsigned-byte length packet. */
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

    /** Length of the legacy tooltip without a packet prefix. */
    public int size() { return buffer.size(); }

    /** Only the first size() bytes are valid, and only until this writer closes. */
    public byte[] buffer() { return buffer.array(); }

    @Override public void close() {
        if (!borrowed) return;
        borrowed = false;
        reset();
        trackDescriptions = false;
        if (descriptions != null && descriptions.length > MAX_RETAINED_DESCRIPTION_INDEX) descriptions = null;
        if (buffer.array().length > MAX_RETAINED_CAPACITY) SCRATCH.remove();
    }

    /** Discard the entire render, including recorded optional segments. */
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

    /** Keep mandatory bytes and early complete descriptions in their original order. */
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
                 40, 47, 48, 56, 59, 60, 63, 70, 87, 88, 94, 96, 97, 99, 100, 101, 102, 103, 109,
                 117, 118, 119, 120, 121, 122, 123, 124, 125, 126 -> 1;
            case 14, 15, 32, 50, 90, 116 -> 2;
            case 89 -> 4;
            default -> 0;
        };
    }

    public static boolean isNativeOptionValue(int opcode, long value) {
        // Historical ordinary enchant records wrote signed enchant unchanged into byte 2.
        if (opcode == 2) return value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE;
        if (value < 0) return false;
        return switch (nativeWidth(opcode)) {
            case 1 -> value <= 0xff;
            case 2 -> value <= 0xffff;
            case 4 -> value <= Integer.MAX_VALUE;
            default -> false;
        };
    }

    public boolean writeNativeOption(int opcode, long value) {
        if (opcode == MELEE_DAMAGE_OPTION && value < 0) {
            return writeRequiredText("근거리 추가 대미지 " + value);
        }
        if (!isNativeOptionValue(opcode, value)) {
            reportInvalidRecord(opcode, value, 0);
            return false;
        }
        if (value != 0) writeNumericOption(opcode, (int) value, nativeWidth(opcode));
        return true;
    }

    /** An exact equipment stat stays mandatory when the native record cannot represent it. */
    public void writeNativeOptionOrText(int opcode, long value, String label, int itemId, int enchant) {
        if (isNativeOptionValue(opcode, value)) {
            if (value != 0) writeNumericOption(opcode, (int) value, nativeWidth(opcode));
            return;
        }
        if (nativeWidth(opcode) == 0) {
            reportInvalidRecord(opcode, value, 0);
            return;
        }
        final String text = label + (value >= 0 ? " +" : " ") + value;
        // This is a live amount, so it is outside the optional description index.
        if (!writeRequiredText(text)) return;
        final long last = LAST_EXACT_TEXT_RECORD.get(opcode);
        final long now = System.nanoTime();
        if ((last == 0 || now - last >= INVALID_RECORD_LOG_INTERVAL)
                && LAST_EXACT_TEXT_RECORD.compareAndSet(opcode, last, now)) {
            LOG.info("Item tooltip exact text item=" + itemId + " enchant=" + enchant
                    + " option=" + opcode + " value=" + value + " label=" + label
                    + " format=" + (trackDescriptions ? "legacy" : "expanded"));
        }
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

	// =====================================================================
	// 옵션 출력 공통 방어
	// =====================================================================

	/**
	 * 1 byte 옵션.
	 * 0 이하 값은 옵션 자체를 패킷에 기록하지 않는다.
	 */
	private void writePositiveC(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 1);
	}

	/**
	 * 2 byte 옵션.
	 * 0 이하 값은 옵션 자체를 패킷에 기록하지 않는다.
	 */
	private void writePositiveH(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 2);
	}

	/**
	 * 4 byte 옵션.
	 * 0 이하 값은 옵션 자체를 패킷에 기록하지 않는다.
	 */
	private void writePositiveD(int opcode, int value) {
		if (value <= 0) {
			return;
		}

		writeNumericOption(opcode, value, 4);
	}

	// TODO 작은몹 대미지
	public void writeDMG(int SmallDmg, int LargeDmg) {
		writeC(1);
		writeC(SmallDmg);
		writeC(LargeDmg);
	}

	// TODO 큰몹 대미지
	public void writeLargeDMG(int DMG) {
		writeC(2);
		writeC(DMG);
	}

	// TODO 손상도
	public void writeDurability(int Durability) {
		writeC(3);
		writeC(Durability);
	}

	// TODO 양손무기
	public void writeTwoHand() {
		writeC(4);
	}

	// TODO 무기 명중
	public void writeWeaponHIT(int WeaponHIT) {
		writePositiveC(5, WeaponHIT);
	}

	// TODO 추가 대미지
	public void writeAddDMG(int AddDMG) {
		writePositiveC(6, AddDMG);
	}

	// TODO 추가 대미지
	public void writeShortAddDMG(int AddDMG) {
		writeShortDMG(AddDMG);
	}

	// TODO 사용 가능 클래스
	public void writeClass(int Class) {
		writeC(7);
		writeC(Class);
	}

	// TODO STR
	public void writeaSTR_Bu(int STR_Bu) {
		writePositiveC(8, STR_Bu);
	}

	// TODO DEX
	public void writeaDEX_Bu(int DEX_Bu) {
		writePositiveC(9, DEX_Bu);
	}

	// TODO CON
	public void writeaCON_Bu(int CON_Bu) {
		writePositiveC(10, CON_Bu);
	}

	// TODO WIS
	public void writeaWIS_Bu(int WIS_Bu) {
		writePositiveC(11, WIS_Bu);
	}

	// TODO INT
	public void writeaINT_Bu(int INT_Bu) {
		writePositiveC(12, INT_Bu);
	}

	// TODO CHA
	public void writeaCHA_Bu(int CHA_Bu) {
		writePositiveC(13, CHA_Bu);
	}

	// TODO 최대 HP
	public void writeAddMaxHP(int AddMaxHP) {
		writePositiveH(14, AddMaxHP);
	}

	// TODO MR
	public void writeAddMR(int AddMR) {
		writePositiveH(15, AddMR);
	}

	// TODO MP 흡수
	public void writeMpDrain() {
		writeC(16);
	}

	// TODO SP
	public void writeAddSP(int AddSP) {
		writePositiveC(17, AddSP);
	}

	// TODO 헤이스트 효과
	public void writeHaste() {
		writeC(18);
	}

	// TODO AC
	public void writeaAcUP(int AcUP) {
		writePositiveC(19, AcUP);
	}

	// TODO 행운
	public void writeAddLuck(int AddLuck) {
		writePositiveC(20, AddLuck);
	}

	// TODO 영양
	public void writeFoodVolume(int FoodVolume) {
		writeC(21);
		writeH(FoodVolume);
	}

	// TODO 밝기
	public void writeLightRange(int LightRange) {
		writeC(22);
		writeH(LightRange);
	}

	// TODO 재질
	public void writeMaterial(int Material, int Weight) {
		writeC(23);
		writeC(Material);
		writeD(Weight);
	}

	// TODO 종류
	public void writeType(int type) {
		writeC(25);
		writeC(type);
	}

	// TODO 레벨
	public void writeLevel(int Level) {
		writeC(26);
		writeC(Level);
	}

	// TODO 불 속성 저항
	public void writeRegistFire(int Fire) {
		writePositiveC(27, Fire);
	}

	// TODO 물 속성 저항
	public void writeRegistWater(int Water) {
		writePositiveC(28, Water);
	}

	// TODO 바람 속성 저항
	public void writeRegistWind(int Wind) {
		writePositiveC(29, Wind);
	}

	// TODO 땅 속성 저항
	public void writeRegistEarth(int Earth) {
		writePositiveC(30, Earth);
	}

	// TODO HP
	public void writeHP(int HP) {
		writePositiveC(31, HP);
	}

	// TODO 최대 MP
	public void writeMaxMP(int MaxMP) {
		writePositiveH(32, MaxMP);
	}

	// TODO 수면내성
	public void writeRegistSleep(int Sleep) {
		writePositiveC(33, Sleep);
	}

	// TODO HP 흡수
	public void writeHpDrain() {
		writeC(34);
	}

	// TODO 원거리 대미지
	public void writeLongDMG(int LongDMG) {
		writePositiveC(35, LongDMG);
	}

	// TODO 원거리 명중
	public void writeLongHIT(int LongHIT) {
		writePositiveC(24, LongHIT);
	}

	// TODO 경험치 보너스
	public void writeAddEXP(int AddEXP) {
		writePositiveC(36, AddEXP);
	}

	// TODO HP 회복
	public void writeAddHPPrecovery(int AddHPrecovery) {
		writePositiveC(37, AddHPrecovery);
	}

	// TODO MP 회복
	public void writeAddMPPrecovery(int AddMPPrecovery) {
		writePositiveC(38, AddMPPrecovery);
	}

	// TODO 스턴적중
	public void writeAddStunHit(int AddStunHit) {
		if (AddStunHit <= 0) {
			return;
		}

		writeText(String.format("스턴 적중 +%d", AddStunHit));
	}

	// TODO 마법 적중
	public void writeMagicHIT(int MagicHIT) {
		writePositiveC(40, MagicHIT);
	}

	// TODO 경험치
	public void writeExp(int Exp) {
		writePositiveC(41, Exp);
	}

	// TODO 근거리 대미지
	public void writeShortDMG(int DMG) {
		if (DMG < 0) {
			writeNativeOption(MELEE_DAMAGE_OPTION, DMG);
		} else {
			writePositiveC(MELEE_DAMAGE_OPTION, DMG);
		}
	}

	// TODO 근거리 명중
	public void writeShortHIT(int HIT) {
		writePositiveC(48, HIT);
	}

	// TODO 마법 치명타
	public void writeMagicCritical(int MagicCritical) {
		writePositiveH(50, MagicCritical);
	}

	// TODO 추가 방어력
	public void writeAddAc(int Ac) {
		writePositiveC(56, Ac);
	}

	// TODO 초(시간)
	public void writeaSecond(int Second) {
		writeC(58);
		writeC(Second);
	}

	// TODO PVP 추가 대미지
	public void writePVPAddDMG(int PVPAddDMG) {
		writePositiveC(59, PVPAddDMG);
	}

	// TODO PVP 대미지 감소
	public void writePVPAddDMGdown(int PVPAddDMGdown) {
		writePositiveC(60, PVPAddDMGdown);
	}

	// TODO 자동 삭제
	public void writeAutoDelete(int Delete) {
		writeC(61);
		writeD(Delete);
	}

	// TODO 대미지 감소
	public void writeDMGdown(int DMGdown) {
		writePositiveC(63, DMGdown);
	}

	// TODO 대미지 감소 확률
	public void writeDMGdownprobability(int DMGdownprobability, int dmgdown) {
		if (DMGdownprobability <= 0 || dmgdown <= 0) {
			return;
		}

		writeC(64);
		writeC(DMGdownprobability);
		writeC(dmgdown);
	}

	// TODO 물약 회복량
	public void writePotionrecovery(int Potionrecovery, int Percent) {
		if (Potionrecovery <= 0 && Percent <= 0) {
			return;
		}

		writeC(65);
		writeC(Math.max(0, Potionrecovery));
		writeC(Math.max(0, Percent));
	}

	/**
	 * TODO 소지 무게 증가(확률)
	 *
	 * 주의:
	 * writePotionrecovery()와 opcode 65를 같이 사용하고 있음.
	 * 프로토콜 확인 전에는 번호를 임의 변경하지 않는다.
	 */
	public void writeAddWeightPer(int WeightPer) {
		writePositiveC(65, WeightPer);
	}

	// TODO 세트 아이템
	public void writeSetItem() {
		writeC(69);
	}

	public void writePoisonImmunity() {
		writeNativeOption(70, 2);
	}

	// TODO 세트 아이템 옵션
	public void writeSetItemOption(int Option) {
		writeC(71);
		writeH(Option);
	}

	// TODO 마법 발동
	public void writeMagic(String Magic) {
		if (validString(73, Magic)) buffer.appendString(73, Magic.getBytes(MS949));
	}

	// TODO 마법 발동2
	public void writeMagic2(String Magic) {
		if (validString(74, Magic)) buffer.appendString(74, Magic.getBytes(MS949));
	}

	// TODO 성향
	public void writeLawful(int Lawful) {
		writeC(75);
		writeC(Lawful);
	}

	// TODO 단계
	public void writeStep(int Step) {
		writeC(77);
		writeC(Step);
	}

	// TODO 속성
	public void writeAttr(int Attr) {
		writeC(78);
		writeC(Attr);
	}

	// TODO 사용 레벨
	public void writeUseLevel(int UseLevel) {
		writeC(79);
		writeC(UseLevel);
	}

	// TODO HP 절대회복(32초)
	public void writeaHPUP(int HPUP) {
		writePositiveC(87, HPUP);
	}

	// TODO MP 절대회복(64초)
	public void writeaMPUP(int MPUP) {
		writePositiveC(88, MPUP);
	}

	// TODO 확률 마법 회피
	public void writeMagicDodge(int MagicDodge) {
		writePositiveD(89, MagicDodge);
	}

	// TODO 소지 무게 증가(+숫자)
	public void writeAddWeight(int AddWeight) {
		writePositiveH(90, AddWeight);
	}

	// TODO 관통 효과
	public void writePenetrate(int Penetrate) {
		writePositiveC(94, Penetrate);
	}

	// TODO 추가 대미지 확률
	public void writeAddDmgPer(int Dmg, int Dmgper) {
		if (Dmg <= 0 || Dmgper <= 0) {
			return;
		}

		writeC(95);
		writeC(Dmg);
		writeC(Dmgper);
	}

	// TODO 회복 악화 방어
	public void writeHealDefence(int Defence) {
		writePositiveC(96, Defence);
	}

	// TODO 대미지 리덕션 무시
	public void writeReductiondown(int Reductiondown) {
		writePositiveC(97, Reductiondown);
	}

	// TODO 원거리 치명타
	public void writeLongCritical(int longCritical) {
		writePositiveC(99, longCritical);
	}

	// TODO 근거리 치명타
	public void writeShortCritical(int ShortCritical) {
		writePositiveC(100, ShortCritical);
	}

	// TODO 포우 슬레이어 대미지
	public void writeaFouslayer(int Fouslayer) {
		writePositiveC(101, Fouslayer);
	}

	// TODO 타이탄 계열 발동 구간 3%
	public void writeaTitan(int Titan) {
		writePositiveC(102, Titan);
	}

	// TODO 확률적 근거리 대미지
	public void writeaPercentDmg(int Dmg) {
		writePositiveC(103, Dmg);
	}

	// Native small/large weapon enhancement damage.
	public void writeWeaponDmg(int SmallDmg, int LargeDmg) {
		writeNativePair(107, SmallDmg, LargeDmg);
	}

	// TODO 무기 속성 대미지
	public void writeAttrDmg(int AttrDmg) {
		writePositiveC(109, AttrDmg);
	}

	// TODO 레벨 제한
	public void writeLimitLevel(int MinLevel, int MaxLevel) {
		writeC(111);
		writeC(MinLevel);
		writeH(MaxLevel);
	}

	// TODO 제한 시간
	public void writeLimitTime(int Time) {
		writeC(112);
		writeD(Time);
	}

	// TODO 축복 소모 효율
	public void writeaBlesssomo(int Blesssomo) {
		writePositiveH(116, Blesssomo);
	}

	// TODO 기술내성
	public void writeability_resis(int ability_resis) {
		writePositiveC(117, ability_resis);
	}

	// TODO 정령내성
	public void writeaspirit_resis(int spirit_resis) {
		writePositiveC(118, spirit_resis);
	}

	// TODO 용언내성
	public void writeadragonS_resis(int dragonS_resis) {
		writePositiveC(119, dragonS_resis);
	}

	// TODO 공포내성
	public void writeafear_resis(int fear_resis) {
		writePositiveC(120, fear_resis);
	}

	// TODO 모든내성
	public void writeaAll_resis(int All_resis) {
		writePositiveC(121, All_resis);
	}

	// TODO 기술적중
	public void writeability_pierce(int ability_pierce) {
		writePositiveC(122, ability_pierce);
	}

	// TODO 정령적중
	public void writeaspirit_pierce(int spirit_pierce) {
		writePositiveC(123, spirit_pierce);
	}

	// TODO 용언적중
	public void writeadragonS_pierce(int dragonS_pierce) {
		writePositiveC(124, dragonS_pierce);
	}

	// TODO 공포적중
	public void writeafear_pierce(int fear_pierce) {
		writePositiveC(125, fear_pierce);
	}

	// TODO 모든적중
	public void writeaAll_pierce(int All_pierc) {
		writePositiveC(126, All_pierc);
	}

	// TODO 스턴내성
	public void writeAddStun(int AddStun) {
		if (AddStun <= 0) {
			return;
		}

		writeH(0x521);
		writeC(AddStun);
	}
}
