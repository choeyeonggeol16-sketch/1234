package l1j.server.swing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import l1j.server.Config;

/** Only the launcher reads the optional next-start file. No live reload or game thread does I/O here. */
record CManagerSettings(short chat, short capacity, double xp, double adena, double items,
                        double weight, double lawful, double karma) {
    static final String FILE = "config/manager-startup.properties";
    private static final String HEADER = "# RKern manager startup v1";
    private static final String[] KEYS = {"GlobalChatLevel", "MaximumOnlineUsers", "RateXp", "RateDropAdena",
            "RateDropItems", "RateWeightLimit", "RateLawful", "RateKarma"};
    private static final int LIMIT = 4096;
    private static final AtomicBoolean writing = new AtomicBoolean();

    CManagerSettings {
        if (chat < 0) throw new IllegalArgumentException("채팅 레벨은 0 이상이어야 합니다.");
        if (capacity < 1) throw new IllegalArgumentException("최대 인원은 1~32767명입니다.");
        for (double rate : new double[]{xp, adena, items, weight, lawful, karma}) {
            if (!Double.isFinite(rate) || rate < 0)
                throw new IllegalArgumentException("배율에는 0 이상의 유한한 숫자를 입력하세요.");
        }
        if (weight == 0) throw new IllegalArgumentException("무게 배율은 0보다 커야 합니다.");
    }

    static CManagerSettings Parse(String... text) {
        if (text.length != KEYS.length) throw new IllegalArgumentException("설정 항목 수 오류");
        for (int i = 0; i < text.length; ++i) {
            if (text[i].length() > 32 || text[i].isBlank())
                throw new IllegalArgumentException("빈 값 또는 너무 긴 숫자가 있습니다.");
            text[i] = text[i].trim();
        }
        try {
            return new CManagerSettings(Short.parseShort(text[0]), Short.parseShort(text[1]),
                    Double.parseDouble(text[2]), Double.parseDouble(text[3]), Double.parseDouble(text[4]),
                    Double.parseDouble(text[5]), Double.parseDouble(text[6]), Double.parseDouble(text[7]));
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("레벨과 최대 인원은 정수, 배율은 숫자로 입력하세요.");
        }
    }

    void ApplyLive() {
        // The listener and its buffer pool are sized together at boot.
        if (capacity != Config.MAX_ONLINE_USERS)
            throw new IllegalArgumentException("최대 인원 변경은 ‘다음 시작용 저장’을 사용하세요.");
        Config.GLOBAL_CHAT_LEVEL = chat;
        Config.RATE_XP = xp;
        Config.RATE_DROP_ADENA = adena;
        Config.RATE_DROP_ITEMS = items;
        Config.RATE_WEIGHT_LIMIT = weight;
        Config.RATE_LAWFUL = lawful;
        Config.RATE_KARMA = karma;
    }

    private String Encode() {
        Object[] values = {chat, capacity, xp, adena, items, weight, lawful, karma};
        StringBuilder out = new StringBuilder(HEADER).append('\n');
        for (int i = 0; i < KEYS.length; ++i) out.append(KEYS[i]).append('=').append(values[i]).append('\n');
        return out.toString();
    }

    private static String ReadOwnedFile(Path path) throws IOException {
        try {
            if (Files.isSymbolicLink(path.getParent())) throw new IOException("설정 경로 확인 필요");
            var info = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            if (!info.isRegularFile() || info.size() > LIMIT) throw new IOException("설정 파일 형식 오류");
            try (var in = Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
                byte[] data = in.readNBytes(LIMIT + 1);
                String text = new String(data, StandardCharsets.US_ASCII);
                if (data.length > LIMIT || !text.startsWith(HEADER + "\n")) throw new IOException("설정 파일 식별 실패");
                return text;
            }
        } catch (NoSuchFileException missing) {
            return null;
        }
    }

    static CManagerSettings ReadStartup() throws IOException {
        String text = ReadOwnedFile(Path.of(FILE));
        if (text == null) return null;
        String[] lines = text.split("\n", -1);
        if (lines.length != KEYS.length + 2 || !lines[lines.length - 1].isEmpty())
            throw new IOException("설정 파일 길이 오류");
        String[] values = new String[KEYS.length];
        for (int i = 0; i < KEYS.length; ++i) {
            String prefix = KEYS[i] + "=";
            if (!lines[i + 1].startsWith(prefix)) throw new IOException("설정 항목 오류");
            values[i] = lines[i + 1].substring(prefix.length());
        }
        return Parse(values);
    }

    /** Called once before launching the server. A delayed reader cannot apply anything later. */
    static String LoadStartup() {
        FutureTask<CManagerSettings> read = new FutureTask<>(CManagerSettings::ReadStartup);
        try {
            Thread.ofPlatform().daemon().name("RKern-ReadSettings").start(read);
            CManagerSettings settings = read.get(500, TimeUnit.MILLISECONDS);
            if (settings == null) return "기본 설정 파일 사용";
            Config.MAX_ONLINE_USERS = settings.capacity;
            settings.ApplyLive();
            return "다음 시작용 설정 적용 완료";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (Exception unavailable) {
            // Use the already loaded base configuration. Never partially apply malformed data.
        }
        read.cancel(false);
        return "다음 시작용 설정 읽기 실패 · 기본 설정 파일 사용";
    }

    /** Null restores the original three properties files on the next launch. */
    static void SaveStartup(CManagerSettings settings) throws IOException {
        if (!writing.compareAndSet(false, true)) throw new IOException("저장 작업 실행 중");
        try {
            Path file = Path.of(FILE);
            boolean exists = ReadOwnedFile(file) != null;
            if (settings == null) {
                if (exists) Files.delete(file);
                return;
            }
            Path temp = Files.createTempFile(file.getParent(), ".rkern-settings-", ".tmp");
            try {
                Files.writeString(temp, settings.Encode(), StandardCharsets.US_ASCII);
                Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        } finally {
            writing.set(false);
        }
    }
}
