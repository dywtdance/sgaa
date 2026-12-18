package org.sgaa.common.file;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.LocalDate;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.UploadFileMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class ImageUploadService {

    public record Result(long id, String url, String thumbUrl, int width, int height, long sizeBytes, String mimeType) {}

    private final FileStorage storage;
    private final UploadFileMapper files;
    private final TransactionTemplate transactions;

    public Result upload(String bizType, MultipartFile file) {
        try {
            return save(bizType, ImageProcessor.prepare(file));
        } catch (IOException e) {
            var error = new BizException(ErrorCode.INTERNAL_ERROR, "图片保存失败，请稍后重试");
            error.initCause(e);
            throw error;
        }
    }

    private Result save(String bizType, ImageProcessor.Image image) throws IOException {
        var today = LocalDate.now();
        String path = StoragePaths.newPath(bizType, image.mimeType(), today);
        String thumb = StoragePaths.newPath(bizType, "image/png", today);
        String url = storage.publicUrl(path);
        String thumbUrl = storage.publicUrl(thumb);
        var row = new UploadFile();
        row.setBizType(bizType);
        row.setStorageType(storage.type());
        row.setPath(path);
        row.setThumbPath(thumb);
        row.setOriginalName(image.name());
        row.setMimeType(image.mimeType());
        row.setSizeBytes((long) image.original().length);
        row.setWidth(image.width());
        row.setHeight(image.height());

        try {
            storage.store(path, new ByteArrayInputStream(image.original()), image.original().length, image.mimeType());
            storage.store(thumb, new ByteArrayInputStream(image.thumbnail()), image.thumbnail().length, "image/png");
            // 传输期间不占数据库连接。提交异常也必须触发对象清理。
            transactions.executeWithoutResult(status -> {
                if (files.insert(row) != 1 || row.getId() == null) {
                    throw new IllegalStateException("上传记录写入失败");
                }
            });
        } catch (IOException | RuntimeException failure) {
            // 请求超时时远端可能已经写入，两个随机键都要尝试删除。
            cleanup(thumb, failure);
            cleanup(path, failure);
            throw failure;
        }
        return new Result(row.getId(), url, thumbUrl, image.width(), image.height(), row.getSizeBytes(), image.mimeType());
    }

    private void cleanup(String path, Exception failure) {
        try {
            storage.delete(path);
        } catch (IOException | RuntimeException e) {
            log.error("上传补偿删除失败 storage={} path={}", storage.type(), path, e);
            failure.addSuppressed(e);
        }
    }
}
