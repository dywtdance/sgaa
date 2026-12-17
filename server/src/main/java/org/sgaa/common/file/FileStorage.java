package org.sgaa.common.file;

import java.io.IOException;
import java.io.InputStream;

/**
 * 文件存储。开发期用 {@link LocalFileStorage}（服务器本地目录，Nginx 提供访问），正式环境换成 COS 实现（M5），
 * 业务代码只依赖这个接口（docs/spec/PHASE1_REQUIREMENTS.md 4.4 节“为迁移做的设计要求”）。
 *
 * <p>路径一律由 {@link StoragePaths#newPath} 生成；访问地址一律由 {@link #publicUrl} 返回，前端不拼接。
 */
public interface FileStorage {

    /** 存储方式，写入 upload_file.storage_type：local 或 cos。 */
    String type();

    /**
     * 写入文件。同一路径已存在时覆盖。
     *
     * @param path 由 {@link StoragePaths#newPath} 生成的路径
     */
    void store(String path, InputStream content, long size, String contentType) throws IOException;

    /** 删除文件；不存在时什么也不做。 */
    void delete(String path) throws IOException;

    /** 访问前缀，如 {@code /uploads} 或 {@code https://img.example.cn}，末尾不带斜杠；富文本地址替换用。 */
    String urlPrefix();

    /** 文件的访问地址。 */
    default String publicUrl(String path) {
        if (!StoragePaths.isSafe(path)) {
            throw new IllegalArgumentException("非法的存储路径");
        }
        return urlPrefix() + "/" + path;
    }
}
