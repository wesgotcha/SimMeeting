package com.simmeeting.config;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 解析项目根目录、数据目录和配置文件位置，保证 run.bat、IDE 和 java -jar 三种方式都能找到同一套数据。
 */
public record AppPaths(Path home, Path dataDir, Path configFile, Path usersFile, Path rolesFile,
                       Path meetingsDir, Path voiceDir) {

    public static AppPaths resolve() {
        Path home = resolveHome();
        String dataOverride = System.getProperty("simmeeting.dataDir");
        Path dataDir = (dataOverride == null || dataOverride.isBlank())
                ? home.resolve("data")
                : home.resolve(dataOverride).normalize();
        return from(home, dataDir);
    }

    public static AppPaths forHome(Path home) {
        Path normalized = home.toAbsolutePath().normalize();
        return from(normalized, normalized.resolve("data"));
    }

    private static AppPaths from(Path home, Path dataDir) {
        Path config = home.resolve("config.properties");
        String configOverride = System.getProperty("simmeeting.config");
        if (configOverride != null && !configOverride.isBlank()) {
            config = home.resolve(configOverride).normalize();
        } else if (!Files.isRegularFile(config)) {
            Path cwdConfig = Paths.get("config.properties").toAbsolutePath().normalize();
            if (Files.isRegularFile(cwdConfig)) {
                config = cwdConfig;
            }
        }
        return new AppPaths(
                home,
                dataDir,
                config,
                dataDir.resolve("users.json"),
                dataDir.resolve("roles.json"),
                dataDir.resolve("meetings"),
                dataDir.resolve("voice")
        );
    }

    private static Path resolveHome() {
        String prop = System.getProperty("simmeeting.home");
        if (prop != null && !prop.isBlank()) {
            return Paths.get(prop).toAbsolutePath().normalize();
        }
        String env = System.getenv("SIMMEETING_HOME");
        if (env != null && !env.isBlank()) {
            return Paths.get(env).toAbsolutePath().normalize();
        }
        try {
            URI location = AppPaths.class.getProtectionDomain().getCodeSource().getLocation().toURI();
            Path path = Paths.get(location).toAbsolutePath().normalize();
            if (Files.isRegularFile(path)) {
                Path dir = path.getParent();
                String name = dir.getFileName() == null ? "" : dir.getFileName().toString().toLowerCase();
                if (("release".equals(name) || "dist".equals(name) || "target".equals(name))
                        && dir.getParent() != null) {
                    return dir.getParent();
                }
                return dir;
            }
            Path cursor = path;
            for (int i = 0; i < 5 && cursor != null; i++) {
                if (Files.isRegularFile(cursor.resolve("pom.xml"))) {
                    return cursor;
                }
                cursor = cursor.getParent();
            }
        } catch (Exception ignored) {
            // 回退到当前工作目录
        }
        return Paths.get("").toAbsolutePath().normalize();
    }
}
