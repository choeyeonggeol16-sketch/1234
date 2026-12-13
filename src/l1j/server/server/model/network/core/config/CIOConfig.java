// 네트워크 입출력 설정값을 관리한다.
package l1j.server.server.model.network.core.config;

import java.io.IOException;
import java.io.StringReader;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

import l1j.server.server.utils.ConfigReader;

public final class CIOConfig {

    public static final int HEADER_SIZE = 2;

    public static final int MAX_WIRE_PACKET_SIZE = 0xFFFF;

    public static int READ_BUFFER_SIZE;

    public SocketAddress address;
    public boolean useNagle;

    public static int NETWORK_CLIENT_PERMISSION;
    public static int NETWORK_ADDRESS2ACCOUNT;
    public static int PACKET_LIMIT_PER_SEC;

    public static int MAX_PACKETS_PER_COMPLETION;

    public boolean usePreLoginTimeout;

    public int packetExecutorRingSize;

    public int packetExecutorMaxShards;

    public int packetExecutorShardCount;

    public CIOConfig(SocketAddress socketAddress) {
        address = socketAddress;

        final ConfigReader networkConfig =
                new ConfigReader("config/Network.ini");

        MAX_PACKETS_PER_COMPLETION =
                networkConfig.getInt("MaxPacketsPerCompletion", 32);

        READ_BUFFER_SIZE =
                networkConfig.getInt("ReadBufferSize", 65536);

        NETWORK_CLIENT_PERMISSION =
                networkConfig.getInt("NetworkClientPermission", 2);

        NETWORK_ADDRESS2ACCOUNT =
                networkConfig.getInt("NetworkAddress2Account", 2);

        PACKET_LIMIT_PER_SEC =
                networkConfig.getInt("PacketLimitPerSec", 200);

        usePreLoginTimeout =
                networkConfig.getBoolean("UsePreLoginTimeout", true);

        packetExecutorRingSize =
                networkConfig.getInt("DisruptorRingSize", 16384);

        packetExecutorMaxShards =
                networkConfig.getInt("DisruptorMaxShards", 16);

        packetExecutorShardCount =
                networkConfig.getInt("DisruptorShardCount", 0);
    }

    public static int loginTimeoutMs() { return TransportSettings.LOGIN_TIMEOUT_MS; }
    public static int macLimit() { return TransportSettings.MAC_LIMIT; }

    private static final class TransportSettings {
        private static final Properties SETTINGS = loadSettings();
        public static final int LOGIN_TIMEOUT_MS = bounded("ctransport.loginTimeoutMs",60000,0,600000);
        private static Properties loadSettings() {
            Properties result = new Properties();
            Path file = Path.of(System.getProperty("ctransport.config", "config/ctransport.properties"));
            try {
                if (Files.exists(file)) {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    if (text.startsWith("\ufeff")) text = text.substring(1);
                    result.load(new StringReader(text));
                } else if (System.getProperty("ctransport.config") != null) throw new IllegalArgumentException("CTransport config does not exist: " + file);
            } catch (IOException e) { throw new IllegalStateException("Cannot read CTransport config: " + file, e); }
            return result;
        }
        private static String setting(String key, String fallback) { return System.getProperty(key, SETTINGS.getProperty(key, fallback)).trim(); }
        public static final int MAC_LIMIT = bounded("ctransport.macLimit",0,0,100000);
        private static int bounded(String key,int fallback,int min,int max){
            int value=Integer.parseInt(setting(key,Integer.toString(fallback)));
            if(value<min||value>max)throw new IllegalArgumentException(key+" outside "+min+".."+max);
            return value;
        }
    }
}
