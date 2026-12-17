package com.socialshuffle.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Configures the Supabase PostgreSQL HikariDataSource.
 *
 * Supports:
 * 1. Direct Supabase connection strings (db.<projectRef>.supabase.co:5432) and
 *    raw postgresql:// URIs (including passwords containing unencoded '@' characters).
 * 2. Automatic IPv4 Supavisor pooler fallback when running in IPv4-only cloud
 *    environments (such as Render) where Supabase's IPv6-only direct host is unreachable.
 */
@Configuration
public class SupabaseDataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(SupabaseDataSourceConfig.class);

    private static final Pattern SUPABASE_DIRECT_HOST_PATTERN =
            Pattern.compile("^db\\.([a-z0-9]+)\\.supabase\\.co$", Pattern.CASE_INSENSITIVE);

    private static final Pattern JDBC_PG_PATTERN =
            Pattern.compile("^jdbc:postgresql://([^/:?]+)(?::(\\d+))?/([^?]+)(\\?.*)?$", Pattern.CASE_INSENSITIVE);

    @Value("${app.db.database-url:}")
    private String rawDatabaseUrl;

    @Value("${spring.datasource.url}")
    private String springDatasourceUrl;

    @Value("${spring.datasource.username:postgres}")
    private String springUsername;

    @Value("${spring.datasource.password:}")
    private String springPassword;

    @Value("${app.db.pooler-host:aws-0-ap-southeast-2.pooler.supabase.com}")
    private String poolerHost;

    @Value("${app.db.pooler-port:6543}")
    private int poolerPort;

    @Value("${spring.datasource.hikari.pool-name:SocialShuffleHikariPool}")
    private String poolName;

    @Value("${spring.datasource.hikari.maximum-pool-size:5}")
    private int maximumPoolSize;

    @Value("${spring.datasource.hikari.minimum-idle:1}")
    private int minimumIdle;

    @Value("${spring.datasource.hikari.initialization-fail-timeout:60000}")
    private long initializationFailTimeout;

    @Value("${spring.datasource.hikari.connection-timeout:30000}")
    private long connectionTimeout;

    @Value("${spring.datasource.hikari.idle-timeout:60000}")
    private long idleTimeout;

    @Value("${spring.datasource.hikari.max-lifetime:240000}")
    private long maxLifetime;

    @Value("${spring.datasource.hikari.keepalive-time:30000}")
    private long keepaliveTime;

    @Value("${spring.datasource.hikari.leak-detection-threshold:60000}")
    private long leakDetectionThreshold;

    @Bean
    @Primary
    public DataSource dataSource() {
        String effectiveUrl = (rawDatabaseUrl != null && !rawDatabaseUrl.isBlank())
                ? rawDatabaseUrl.trim()
                : (springDatasourceUrl != null ? springDatasourceUrl.trim() : "");
        String effectiveUser = springUsername != null ? springUsername.trim() : "postgres";
        String effectivePass = springPassword != null ? springPassword : "";

        // Normalize postgresql:// or postgres:// URI into jdbc:postgresql:// (handles unencoded '@' in password)
        if (effectiveUrl.startsWith("postgresql://") || effectiveUrl.startsWith("postgres://")) {
            ParsedPostgresUri parsed = parsePostgresUri(effectiveUrl, effectiveUser, effectivePass);
            effectiveUrl = parsed.jdbcUrl;
            effectiveUser = parsed.username;
            effectivePass = parsed.password;
        }

        boolean usingPooler = effectiveUrl.contains("pooler.supabase.com");

        // If configured for Supabase's IPv6-only direct host, verify TCP reachability first.
        // On IPv4-only runtimes (e.g., Render), automatically fall back to the same project's IPv4 Supavisor pooler.
        Matcher jdbcMatcher = JDBC_PG_PATTERN.matcher(effectiveUrl);
        if (jdbcMatcher.matches()) {
            String host = jdbcMatcher.group(1);
            int port = jdbcMatcher.group(2) != null ? Integer.parseInt(jdbcMatcher.group(2)) : 5432;
            String dbName = jdbcMatcher.group(3);
            String query = jdbcMatcher.group(4) != null ? jdbcMatcher.group(4) : "";

            Matcher supaMatcher = SUPABASE_DIRECT_HOST_PATTERN.matcher(host);
            if (supaMatcher.matches()) {
                String projectRef = supaMatcher.group(1);
                if (isTcpReachable(host, port, 2500)) {
                    log.info("Supabase direct database {}:{} is reachable — connecting directly.", host, port);
                } else {
                    String fallbackQuery = ensureQueryParam(ensureQueryParam(query, "sslmode", "require"), "prepareThreshold", "0");
                    effectiveUrl = "jdbc:postgresql://" + poolerHost + ":" + poolerPort + "/" + dbName + fallbackQuery;
                    if (!effectiveUser.endsWith("." + projectRef)) {
                        effectiveUser = effectiveUser + "." + projectRef;
                    }
                    usingPooler = true;
                    log.warn(
                            "Direct Supabase host {}:{} is unreachable from this network (IPv6-only host on IPv4-only runtime). " +
                            "Automatically routing to the same Supabase project ({}) via IPv4 Pooler {}:{}.",
                            host, port, projectRef, poolerHost, poolerPort
                    );
                }
            }
        }

        HikariConfig config = new HikariConfig();
        config.setPoolName(poolName);
        config.setDriverClassName("org.postgresql.Driver");
        config.setJdbcUrl(effectiveUrl);
        config.setUsername(effectiveUser);
        config.setPassword(effectivePass);
        config.setMaximumPoolSize(maximumPoolSize);
        config.setMinimumIdle(minimumIdle);
        config.setInitializationFailTimeout(initializationFailTimeout);
        config.setConnectionTimeout(connectionTimeout);
        config.setIdleTimeout(idleTimeout);
        config.setMaxLifetime(maxLifetime);
        config.setKeepaliveTime(keepaliveTime);
        config.setLeakDetectionThreshold(leakDetectionThreshold);
        config.addDataSourceProperty("connectTimeout", "15");
        config.addDataSourceProperty("socketTimeout", "30");
        config.addDataSourceProperty("tcpKeepAlive", "true");
        config.addDataSourceProperty("reWriteBatchedInserts", "true");
        if (usingPooler) {
            config.addDataSourceProperty("prepareThreshold", "0");
        }

        return new HikariDataSource(config);
    }

    private static boolean isTcpReachable(String host, int port, int timeoutMs) {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(host);
            for (InetAddress address : addresses) {
                try (Socket socket = new Socket()) {
                    socket.connect(new InetSocketAddress(address, port), timeoutMs);
                    return true;
                } catch (Exception ignored) {
                    // Try next resolved address
                }
            }
        } catch (Exception ignored) {
            // DNS resolution failed or unreachable
        }
        return false;
    }

    private static ParsedPostgresUri parsePostgresUri(String uri, String defaultUser, String defaultPass) {
        int schemeIdx = uri.indexOf("://");
        String rest = schemeIdx >= 0 ? uri.substring(schemeIdx + 3) : uri;

        String user = defaultUser;
        String pass = defaultPass;
        String hostAndPath = rest;

        int slashIdx = rest.indexOf('/');
        String authority = slashIdx >= 0 ? rest.substring(0, slashIdx) : rest;
        String pathAndQuery = slashIdx >= 0 ? rest.substring(slashIdx) : "/postgres";

        int atIdx = authority.lastIndexOf('@');
        if (atIdx >= 0) {
            String userInfo = authority.substring(0, atIdx);
            String hostPort = authority.substring(atIdx + 1);
            hostAndPath = hostPort + pathAndQuery;

            int colonIdx = userInfo.indexOf(':');
            if (colonIdx >= 0) {
                user = safeDecode(userInfo.substring(0, colonIdx));
                pass = safeDecode(userInfo.substring(colonIdx + 1));
            } else if (!userInfo.isBlank()) {
                user = safeDecode(userInfo);
            }
        }

        String jdbcUrl = "jdbc:postgresql://" + hostAndPath;
        if (!jdbcUrl.contains("sslmode=")) {
            jdbcUrl += (jdbcUrl.contains("?") ? "&" : "?") + "sslmode=require";
        }
        return new ParsedPostgresUri(jdbcUrl, user, pass);
    }

    private static String safeDecode(String value) {
        if (value == null || !value.contains("%")) {
            return value;
        }
        try {
            return URLDecoder.decode(value, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return value;
        }
    }

    private static String ensureQueryParam(String query, String key, String value) {
        if (query == null || query.isBlank()) {
            return "?" + key + "=" + value;
        }
        if (query.toLowerCase().contains(key.toLowerCase() + "=")) {
            return query;
        }
        return query + "&" + key + "=" + value;
    }

    private record ParsedPostgresUri(String jdbcUrl, String username, String password) {}
}
