// 자동 입력 방지 문제를 읽어 객체로 만든다.
package l1j.server.server.auth.captcha.loader;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.auth.captcha.CaptchaData;
import l1j.server.server.shared.GameRandom;

public class CaptchaDataLoader {
    private static final Logger LOG = Logger.getLogger(CaptchaDataLoader.class.getName());
    private static CaptchaDataLoader instance;
    private volatile List<CaptchaData> challenges;

    private CaptchaDataLoader() {
        var rows = new ArrayList<CaptchaData>();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var statement = connection.prepareStatement("select * from captcha");
                var rs = statement.executeQuery()) {
            while (rs.next()) rows.add(CaptchaData.newInstance(rs));
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(CaptchaDataLoader.class, "load", failure);
        }
        challenges = List.copyOf(rows);
        if (challenges.isEmpty()) LOG.warning("No captcha challenges loaded from captcha");
    }

    public static synchronized CaptchaDataLoader getInstance() {
        if (instance == null) instance = new CaptchaDataLoader();
        return instance;
    }

    public static synchronized void release() {
        instance = null;
    }

    public static synchronized void reload() {
        CaptchaDataLoader replacement = new CaptchaDataLoader();
        if (instance == null || !replacement.challenges.isEmpty()) instance = replacement;
    }

    public CaptchaData to_rand_captcha() {
        List<CaptchaData> snapshot = challenges;
        return snapshot.isEmpty() ? null : snapshot.get(GameRandom.secureIndex(snapshot.size()));
    }

    public void dispose() {
        challenges = List.of();
    }
}
