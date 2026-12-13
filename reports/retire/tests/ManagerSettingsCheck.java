package l1j.server.swing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import l1j.server.Config;

/** Standalone JVM. Run with an empty temporary working directory and no server or database. */
public final class ManagerSettingsCheck {
    private static final Path DIR = Path.of("config");
    private static final Path FILE = DIR.resolve("manager-startup.properties");
    private static final List<String> BASE = List.of("server.properties", "rates.properties", "altsettings.properties");
    private static final List<String> CONTENT = List.of(
            "# original 1\r\nMaximumOnlineUsers=50\r\nUnrelated=true\r\n",
            "# original 2\nRateXp=1.5\nRateDropAdena=2\nRateDropItems=3\nRateWeightLimit=4\nRateLawful=5\nRateKarma=6\n",
            "# 기존 설정\r\nGlobalChatLevel=12\r\n");
    private static final CManagerSettings ORIGINAL = new CManagerSettings((short)12, (short)50, 1.5, 2, 3, 4, 5, 6);
    private static final CManagerSettings NEXT = new CManagerSettings((short)23, (short)345, 0.5, 1.25, 3.75, 7.5, 11, 0);
    private static final CManagerSettings OTHER = new CManagerSettings((short)0, (short)32767, 0, 2.25, 14, 0.125, 0, 25);

    private static void check(boolean valid) {
        if (!valid) throw new AssertionError();
    }

    // Stand in for Config.load() having already read the ordinary configuration.
    private static void seed() {
        Config.GLOBAL_CHAT_LEVEL = 12;
        Config.MAX_ONLINE_USERS = 50;
        Config.RATE_XP = 1.5;
        Config.RATE_DROP_ADENA = 2;
        Config.RATE_DROP_ITEMS = 3;
        Config.RATE_WEIGHT_LIMIT = 4;
        Config.RATE_LAWFUL = 5;
        Config.RATE_KARMA = 6;
    }

    private static void expect(CManagerSettings s) {
        check(Config.GLOBAL_CHAT_LEVEL == s.chat() && Config.MAX_ONLINE_USERS == s.capacity());
        check(Config.RATE_XP == s.xp() && Config.RATE_DROP_ADENA == s.adena() && Config.RATE_DROP_ITEMS == s.items());
        check(Config.RATE_WEIGHT_LIMIT == s.weight() && Config.RATE_LAWFUL == s.lawful() && Config.RATE_KARMA == s.karma());
    }

    private static void originals() throws IOException {
        for (int i = 0; i < BASE.size(); i++)
            check(Arrays.equals(Files.readAllBytes(DIR.resolve(BASE.get(i))), CONTENT.get(i).getBytes(StandardCharsets.UTF_8)));
        try (var entries = Files.list(DIR)) {
            check(entries.noneMatch(path -> path.getFileName().toString().endsWith(".tmp")));
        }
    }

    private static void live() throws Exception {
        seed();
        check(CManagerSettings.ReadStartup() == null);
        CManagerSettings.LoadStartup();
        expect(ORIGINAL);
        CManagerSettings.SaveStartup(null);
        var live = CManagerSettings.Parse(" 15 ", "50", "0", "23.5", "37", "1.25", "0.125", "80");
        live.ApplyLive();
        expect(new CManagerSettings((short)15, (short)50, 0, 23.5, 37, 1.25, 0.125, 80));
        int rejected = 0;
        String[] valid = {"11", "50", "12", "1", "5", "1", "2", "3"};
        String[][] invalid = {{"-1", "32768", "1.5"}, {"0", "32768", "51"}, {"-2", "NaN"},
                {"-1", "Infinity"}, {"", "1e400"}, {"0", "-0", "-1"}, {" ", "8".repeat(33)}, {"x", "-0.1"}};
        for (int i = 0; i < invalid.length; i++) {
            for (String bad : invalid[i]) {
                String[] args = valid.clone();
                args[i] = bad;
                try {
                    CManagerSettings.Parse(args).ApplyLive();
                    throw new AssertionError("accepted invalid field " + i);
                } catch (IllegalArgumentException expected) {
                    rejected++;
                }
                expect(live);
            }
        }
        check(!Files.exists(FILE, LinkOption.NOFOLLOW_LINKS));
        originals();
        System.out.println("PASS live settings, " + rejected + " invalid changes rejected without partial application");
    }

    private static void persisted() throws Exception {
        seed();
        CManagerSettings.SaveStartup(NEXT);
        expect(ORIGINAL);
        check(NEXT.equals(CManagerSettings.ReadStartup()));
        CManagerSettings.LoadStartup();
        expect(NEXT);
        CManagerSettings.SaveStartup(OTHER);
        expect(NEXT);
        seed();
        CManagerSettings.LoadStartup();
        expect(OTHER);
        CManagerSettings.SaveStartup(null);
        expect(OTHER);
        check(CManagerSettings.ReadStartup() == null);
        seed();
        CManagerSettings.LoadStartup();
        expect(ORIGINAL);
        originals();
        System.out.println("PASS optional startup save, replace, eight fields, removal and base fallback");
    }

    private static void invalidRead() throws Exception {
        seed();
        try {
            CManagerSettings.ReadStartup();
            throw new AssertionError("invalid override accepted");
        } catch (IllegalArgumentException | IOException expected) { }
        CManagerSettings.LoadStartup();
        expect(ORIGINAL);
    }

    private static void rejectOverwrite() throws Exception {
        invalidRead();
        for (CManagerSettings value : new CManagerSettings[]{OTHER, null}) {
            try {
                CManagerSettings.SaveStartup(value);
                throw new AssertionError("unexpected overwrite or deletion");
            } catch (IOException expected) { }
        }
        expect(ORIGINAL);
    }

    private static void malformed() throws Exception {
        CManagerSettings.SaveStartup(NEXT);
        String text = Files.readString(FILE);
        check(text.contains("RateKarma=0.0\n") && text.contains("RateWeightLimit=7.5\n"));
        for (String bad : List.of(text.substring(0, text.lastIndexOf("RateKarma=")),
                text.replace("RateKarma=0.0", "RateKarma=NaN"),
                text.replace("RateWeightLimit=7.5", "RateWeightLimit=0"),
                text.replace("RateKarma=", "RateLawful="),
                text + "Unexpected=1\n")) {
            Files.writeString(FILE, bad);
            invalidRead();
            check(Files.readString(FILE).equals(bad));
        }
        for (String bad : List.of("foreign settings file\n", text + "x".repeat(4097))) {
            Files.writeString(FILE, bad);
            rejectOverwrite();
            check(Files.readString(FILE).equals(bad));
        }
        Files.delete(FILE);
        Files.createDirectory(FILE);
        rejectOverwrite();
        check(Files.isDirectory(FILE, LinkOption.NOFOLLOW_LINKS));
        Files.delete(FILE);
        Path target = DIR.resolve("target.properties");
        Files.writeString(target, text);
        Files.createSymbolicLink(FILE, target.getFileName());
        rejectOverwrite();
        check(Files.isSymbolicLink(FILE) && Files.readString(target).equals(text));
        Files.delete(target);
        rejectOverwrite();
        check(Files.isSymbolicLink(FILE) && !Files.exists(target));
        Files.delete(FILE);
        originals();
        System.out.println("PASS malformed keys and values, truncated, foreign, oversized, directory, symlink and dangling symlink");
    }

    private static void linkedParent() throws Exception {
        CManagerSettings.SaveStartup(NEXT);
        byte[] contents = Files.readAllBytes(FILE);
        Path target = Files.move(DIR, Path.of("config-fixture"));
        Files.createSymbolicLink(DIR, target);
        try {
            rejectOverwrite();
            Path localCopy = target.resolve(FILE.getFileName());
            check(Arrays.equals(contents, Files.readAllBytes(localCopy)));
            Files.delete(localCopy);
            rejectOverwrite();
            check(!Files.exists(localCopy, LinkOption.NOFOLLOW_LINKS));
        } finally {
            Files.delete(DIR);
            Files.move(target, DIR);
        }
        originals();
        System.out.println("PASS parent directory symlink rejected for read, create, replace and delete");
    }

    private static void overlap() throws Exception {
        CManagerSettings.SaveStartup(NEXT);
        var step = new CyclicBarrier(2);
        final int rounds = 128;
        var worker = new FutureTask<Void>(() -> {
            for (int i = 0; i < rounds; i++) {
                step.await(10, TimeUnit.SECONDS);
                CManagerSettings.SaveStartup((i & 1) == 0 ? OTHER : NEXT);
            }
            return null;
        });
        Thread.ofPlatform().daemon().name("SettingsTestWriter").start(worker);
        for (int i = 0; i < rounds; i++) {
            step.await(10, TimeUnit.SECONDS);
            for (int n = 0; n < 4; n++) {
                var snapshot = CManagerSettings.ReadStartup();
                check(NEXT.equals(snapshot) || OTHER.equals(snapshot));
            }
        }
        worker.get(10, TimeUnit.SECONDS);
        check(NEXT.equals(CManagerSettings.ReadStartup()));
        CManagerSettings.SaveStartup(null);
        originals();
        System.out.println("PASS 128 replacements and 512 concurrent reads returned complete records, three base files unchanged");
    }

    public static void main(String[] args) throws Exception {
        check(Path.of("").toAbsolutePath().normalize().getParent() != null);
        check(Path.of(CManagerSettings.FILE).equals(FILE));
        // CREATE_DIRECTORY deliberately fails if any local configuration already exists.
        Files.createDirectory(DIR);
        for (int i = 0; i < BASE.size(); i++)
            Files.writeString(DIR.resolve(BASE.get(i)), CONTENT.get(i), StandardCharsets.UTF_8);
        live();
        persisted();
        malformed();
        linkedParent();
        overlap();
    }
}
