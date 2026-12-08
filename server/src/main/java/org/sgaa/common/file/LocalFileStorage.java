package org.sgaa.common.file;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import lombok.extern.slf4j.Slf4j;

/**
 * 本地文件存储：写到 {@code sgaa.storage.local.root-dir}，由 Nginx 按 {@code /uploads/} 提供访问
 * （deploy/nginx/sgaa.conf）。只在 {@code sgaa.storage.type=local}（默认）时启用。
 *
 * <p>先写临时文件再原子改名，避免读到写了一半的图片。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "sgaa.storage", name = "type", havingValue = "local", matchIfMissing = true)
public class LocalFileStorage implements FileStorage {

    private final Path root;
    private final String urlPrefix;

    public LocalFileStorage(StorageProperties properties) {
        StorageProperties.Local local = properties.local();
        String rootDir = local == null || local.rootDir() == null ? "./uploads" : local.rootDir();
        String prefix = local == null || local.publicUrlPrefix() == null ? "/uploads" : local.publicUrlPrefix();
        this.root = Path.of(rootDir).toAbsolutePath().normalize();
        this.urlPrefix = prefix.endsWith("/") ? prefix.substring(0, prefix.length() - 1) : prefix;
        log.info("本地文件存储 root={} urlPrefix={}", root, urlPrefix);
    }

    @Override
    public String type() {
        return "local";
    }

    @Override
    public void store(String path, InputStream content, long size, String contentType) throws IOException {
        Path target = resolve(path);
        Files.createDirectories(target.getParent());
        Path tmp = Files.createTempFile(target.getParent(), ".upload-", ".tmp");
        try {
            Files.copy(content, tmp, StandardCopyOption.REPLACE_EXISTING);
            Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } finally {
            Files.deleteIfExists(tmp);
        }
        log.debug("文件已写入 path={} size={}", path, size);
    }

    @Override
    public void delete(String path) throws IOException {
        Files.deleteIfExists(resolve(path));
    }

    @Override
    public String urlPrefix() {
        return urlPrefix;
    }

    /** 路径必须合法，且解析后仍在根目录内。 */
    Path resolve(String path) {
        if (!StoragePaths.isSafe(path)) {
            throw new IllegalArgumentException("非法的存储路径");
        }
        Path target = root.resolve(path).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("非法的存储路径");
        }
        return target;
    }
}
