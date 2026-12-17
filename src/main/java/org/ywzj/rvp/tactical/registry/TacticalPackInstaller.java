package org.ywzj.rvp.tactical.registry;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.net.JarURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Enumeration;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Stream;
import net.minecraftforge.fml.loading.FMLPaths;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.ywzj.rvp.tactical.TacticalEquipmentMod;
import org.ywzj.vehicle.custom.serialize.GsonUtil;

/**
 * 内容包自解压安装器（与 LV/RVP 载具包同款逻辑）：模组 jar 内嵌 {@code /rvp_gadget} 内容包，
 * 首次启动自动解压到游戏目录 {@code rvp_gadget/}（含 {@code pack.meta.json} / {@code pack.mcmeta} /
 * {@code data/} / {@code assets/}），供 {@link EquipmentPackFinder} 作为高优先级资源/数据包加载。
 * 已存在且 {@code pack.meta.json} 版本与内嵌一致时跳过（保留玩家改动）；版本变化或清单损坏时先把旧目录
 * 备份到 {@code rvp_gadget_backup/rvp_gadget_<时间戳>} 再重新解压。
 */
public final class TacticalPackInstaller {

    private static final Logger LOGGER = LogManager.getLogger("rvp_gadget");
    /** jar 内嵌内容包根目录。 */
    private static final String PACK_RESOURCE_ROOT = "/rvp_gadget";
    /** 游戏目录下的外部内容包目录名。 */
    private static final String PACK_FOLDER_NAME = "rvp_gadget";
    private static final String META_FILE = "pack.meta.json";
    private static final String JAR_ENTRY_PREFIX = "rvp_gadget/";

    private TacticalPackInstaller() {}

    public static void ensureInstalled() {
        Path targetPath = FMLPaths.GAMEDIR.get().resolve(PACK_FOLDER_NAME);
        try {
            if (shouldSkipInstall(targetPath)) {
                return;
            }
            backupExisting(targetPath);
            extractEmbedded(targetPath);
            LOGGER.info("[rvp_gadget] 已解压内容包到 {}", targetPath);
        } catch (Exception exception) {
            LOGGER.warn("[rvp_gadget] 解压内容包失败 {}: {}", targetPath, exception.toString());
        }
    }

    /** 已安装且版本与内嵌一致返回 true；版本不同时先备份并清理旧目录返回 false。 */
    private static boolean shouldSkipInstall(Path targetPath) throws IOException {
        Path metaPath = targetPath.resolve(META_FILE);
        if (!Files.isDirectory(targetPath) || !Files.isRegularFile(metaPath)) {
            return false;
        }
        String installedVersion = readVersion(Files.readString(metaPath, StandardCharsets.UTF_8));
        if (installedVersion == null) {
            return false;
        }
        String embeddedVersion = readEmbeddedVersion();
        if (embeddedVersion == null) {
            // 开发/异常环境读不到内嵌版本时不覆盖已有目录
            return true;
        }
        return installedVersion.equals(embeddedVersion);
    }

    private static void backupExisting(Path targetPath) throws IOException {
        if (!Files.exists(targetPath)) {
            return;
        }
        Path backupRoot = FMLPaths.GAMEDIR.get().resolve(PACK_FOLDER_NAME + "_backup");
        Files.createDirectories(backupRoot);
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
        Path backupPath = backupRoot.resolve(PACK_FOLDER_NAME + "_" + timestamp);
        copyFolder(targetPath, backupPath);
        deleteTree(targetPath);
        LOGGER.info("[rvp_gadget] 旧内容包已备份到 {}", backupPath);
    }

    private static String readEmbeddedVersion() throws IOException {
        try (InputStream in = TacticalEquipmentMod.class.getResourceAsStream(PACK_RESOURCE_ROOT + "/" + META_FILE)) {
            if (in == null) {
                return null;
            }
            return readVersion(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    private static String readVersion(String metaJson) {
        try {
            JsonObject obj = GsonUtil.GSON.fromJson(metaJson, JsonObject.class);
            if (obj == null || !obj.has("version") || !obj.get("version").isJsonPrimitive()) {
                return null;
            }
            String version = obj.get("version").getAsString();
            return version.isBlank() ? null : version;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 把内嵌在 jar（或开发目录）里的 {@code /rvp_gadget} 内容复制到目标目录。 */
    private static void extractEmbedded(Path targetPath) throws Exception {
        URL url = TacticalEquipmentMod.class.getResource(PACK_RESOURCE_ROOT);
        if (url == null) {
            LOGGER.warn("[rvp_gadget] 模组内缺少内嵌内容包 {}", PACK_RESOURCE_ROOT);
            return;
        }
        Files.createDirectories(targetPath);
        if ("jar".equals(url.getProtocol())) {
            JarURLConnection connection = (JarURLConnection) url.openConnection();
            try (JarFile jar = connection.getJarFile()) {
                Enumeration<JarEntry> entries = jar.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (!name.startsWith(JAR_ENTRY_PREFIX) || entry.isDirectory()) {
                        continue;
                    }
                    Path dest = targetPath.resolve(name.substring(JAR_ENTRY_PREFIX.length())).normalize();
                    if (!dest.startsWith(targetPath.normalize())) {
                        continue;
                    }
                    Files.createDirectories(dest.getParent());
                    try (InputStream in = jar.getInputStream(entry)) {
                        Files.copy(in, dest, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            }
        } else {
            // 生产为 file:，开发运行（Forge UnionFileSystem）为 union:；统一按 NIO Path 目录遍历
            Path source = Paths.get(url.toURI());
            copyFolder(source, targetPath);
        }
    }

    private static void copyFolder(Path source, Path target) throws IOException {
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : (Iterable<Path>) walk::iterator) {
                Path dest = target.resolve(source.relativize(path).toString());
                if (Files.isDirectory(path)) {
                    Files.createDirectories(dest);
                } else {
                    Files.createDirectories(dest.getParent());
                    Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
