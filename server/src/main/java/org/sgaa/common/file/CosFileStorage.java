package org.sgaa.common.file;

import java.io.IOException;
import java.io.InputStream;

import com.qcloud.cos.COSClient;
import com.qcloud.cos.exception.CosClientException;
import com.qcloud.cos.model.ObjectMetadata;

/** 使用桶的默认权限，不在上传时放宽 ACL。Spring 关闭单例时释放 SDK 的连接池。 */
public final class CosFileStorage implements FileStorage, AutoCloseable {

    private final COSClient client;
    private final String bucket;
    private final String prefix;

    CosFileStorage(StorageProperties.Cos cos, COSClient client) {
        this.client = client;
        this.bucket = cos.bucket();
        this.prefix = cos.publicUrlPrefix().replaceFirst("/+$", "");
    }

    @Override
    public String type() {
        return "cos";
    }

    @Override
    public String urlPrefix() {
        return prefix;
    }

    @Override
    public void store(String path, InputStream content, long size, String contentType) throws IOException {
        checkPath(path);
        var metadata = new ObjectMetadata();
        metadata.setContentLength(size);
        metadata.setContentType(contentType);
        try {
            client.putObject(bucket, path, content, metadata);
        } catch (CosClientException e) {
            throw new IOException("COS 写入失败", e);
        }
    }

    @Override
    public void delete(String path) throws IOException {
        checkPath(path);
        try {
            client.deleteObject(bucket, path);
        } catch (CosClientException e) {
            throw new IOException("COS 删除失败", e);
        }
    }

    private static void checkPath(String path) {
        if (!StoragePaths.isSafe(path)) {
            throw new IllegalArgumentException("非法的存储路径");
        }
    }

    @Override
    public void close() {
        client.shutdown();
    }
}
