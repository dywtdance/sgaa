package org.sgaa.photo.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.PageResult;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.photo.dto.AdminPhotoDto;
import org.sgaa.photo.entity.Photo;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.photo.rule.PhotoRules;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台照片管理（表 photo，SPEC 4.2、4.12）。
 *
 * <p>编辑（photo:edit）与上下架（photo:publish）权限分离：新建默认下架，上架需显式调用状态切换接口。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminPhotoService {

    private static final long DEFAULT_PAGE_SIZE = 20;

    private final PhotoMapper photoMapper;
    private final CategoryMapper categoryMapper;
    private final UploadFileMapper fileMapper;
    private final FileStorage storage;
    private final OperationLogService operationLog;
    private final Clock clock;

    /** 返回全部照片分类（含停用项，供后台筛选与已有照片回显）。 */
    public List<AdminPhotoDto.CategoryOption> categories() {
        return categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                        .eq(Category::getScope, PhotoRules.CATEGORY_SCOPE)
                        .orderByAsc(Category::getSort)
                        .orderByAsc(Category::getId))
                .stream()
                .map(c -> new AdminPhotoDto.CategoryOption(c.getId(), c.getName(), c.getStatus()))
                .toList();
    }

    public PageResult<AdminPhotoDto.Item> page(Long categoryId, String status, String keyword, long page, long size) {
        String st = TextRules.trim(status);
        if (!st.isEmpty()) {
            require(PhotoRules.checkStatus(st));
        }
        String kw = TextRules.trim(keyword);
        long p = PhotoRules.clampPage(page);
        long s = PhotoRules.clampSize(size, DEFAULT_PAGE_SIZE);

        LambdaQueryWrapper<Photo> query = new LambdaQueryWrapper<Photo>()
                .eq(categoryId != null && categoryId > 0, Photo::getCategoryId, categoryId)
                .eq(!st.isEmpty(), Photo::getStatus, st)
                .and(!kw.isEmpty(), w -> w.like(Photo::getTitle, kw).or().like(Photo::getLocation, kw))
                .orderByAsc(Photo::getSort)
                .orderByDesc(Photo::getId);

        Page<Photo> result = photoMapper.selectPage(new Page<>(p, s), query);
        List<Photo> rows = result.getRecords();
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), result.getCurrent(), result.getSize());
        }

        Map<Long, UploadFile> files = loadFiles(rows);
        Map<Long, Category> cats = loadCategories(rows);

        List<AdminPhotoDto.Item> items = rows.stream()
                .map(photo -> toItem(photo, files.get(photo.getFileId()), cats.get(photo.getCategoryId())))
                .toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional
    public AdminPhotoDto.Item create(AdminPrincipal me, AdminPhotoDto.SaveRequest req, ClientInfo client) {
        String title = TextRules.trim(req.title());
        String location = emptyToNull(TextRules.trim(req.location()));
        String description = emptyToNull(TextRules.trim(req.description()));
        int sort = req.sort() == null ? 0 : req.sort();

        require(PhotoRules.checkTitle(title));
        require(PhotoRules.checkLocation(location));
        require(PhotoRules.checkDescription(description));
        require(PhotoRules.checkSort(sort));

        Category category = requirePhotoCategory(req.categoryId(), null);
        UploadFile file = requirePhotoFile(req.fileId());

        Photo entity = new Photo();
        entity.setTitle(title);
        entity.setCategoryId(category.getId());
        entity.setFileId(file.getId());
        entity.setTakenDate(req.takenDate());
        entity.setLocation(location);
        entity.setDescription(description);
        entity.setStatus(PhotoRules.STATUS_UNPUBLISHED);
        entity.setSort(sort);
        photoMapper.insert(entity);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("title", title);
        detail.put("categoryId", category.getId());
        detail.put("fileId", file.getId());
        detail.put("sort", sort);
        detail.put("status", PhotoRules.STATUS_UNPUBLISHED);
        operationLog.record(me.id(), "photo", "create", "photo", entity.getId(), detail, client);
        log.info("新建照片 id={} categoryId={} fileId={} sort={}", entity.getId(), category.getId(), file.getId(), sort);

        Photo saved = photoMapper.selectById(entity.getId());
        return toItem(saved == null ? entity : saved, file, category);
    }

    @Transactional
    public AdminPhotoDto.Item update(AdminPrincipal me, long id, AdminPhotoDto.SaveRequest req, ClientInfo client) {
        Photo existing = mustExist(id);
        String title = TextRules.trim(req.title());
        String location = emptyToNull(TextRules.trim(req.location()));
        String description = emptyToNull(TextRules.trim(req.description()));
        // 省略 sort 时保留原值，不能静默重置为 0 打乱前台顺序
        int sort = req.sort() != null ? req.sort() : existing.getSort() == null ? 0 : existing.getSort();

        require(PhotoRules.checkTitle(title));
        require(PhotoRules.checkLocation(location));
        require(PhotoRules.checkDescription(description));
        require(PhotoRules.checkSort(sort));

        Category category = requirePhotoCategory(req.categoryId(), existing.getCategoryId());
        UploadFile file = requirePhotoFile(req.fileId());

        photoMapper.update(null, new LambdaUpdateWrapper<Photo>()
                .set(Photo::getTitle, title)
                .set(Photo::getCategoryId, category.getId())
                .set(Photo::getFileId, file.getId())
                .set(Photo::getTakenDate, req.takenDate())
                .set(Photo::getLocation, location)
                .set(Photo::getDescription, description)
                .set(Photo::getSort, sort)
                .set(Photo::getUpdateUser, OperatorContext.adminUserId())
                .set(Photo::getUpdateTime, LocalDateTime.now(clock))
                .eq(Photo::getId, id));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("title", title);
        detail.put("categoryId", category.getId());
        detail.put("fileId", file.getId());
        detail.put("sort", sort);
        operationLog.record(me.id(), "photo", "update", "photo", id, detail, client);
        log.info("修改照片 id={} categoryId={} fileId={} sort={}", id, category.getId(), file.getId(), sort);

        return toItem(mustExist(id), file, category);
    }

    @Transactional
    public AdminPhotoDto.Item updateSort(AdminPrincipal me, long id, AdminPhotoDto.SortRequest req, ClientInfo client) {
        Photo existing = mustExist(id);
        require(PhotoRules.checkSort(req.sort()));
        int sort = req.sort();

        photoMapper.update(null, new LambdaUpdateWrapper<Photo>()
                .set(Photo::getSort, sort)
                .set(Photo::getUpdateUser, OperatorContext.adminUserId())
                .set(Photo::getUpdateTime, LocalDateTime.now(clock))
                .eq(Photo::getId, id));

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("title", existing.getTitle());
        detail.put("oldSort", existing.getSort() == null ? 0 : existing.getSort());
        detail.put("sort", sort);
        operationLog.record(me.id(), "photo", "update", "photo", id, detail, client);
        log.info("调整照片排序 id={} sort={}", id, sort);

        Photo updated = mustExist(id);
        UploadFile file = updated.getFileId() == null ? null : fileMapper.selectById(updated.getFileId());
        Category cat = updated.getCategoryId() == null ? null : categoryMapper.selectById(updated.getCategoryId());
        return toItem(updated, file, cat);
    }

    @Transactional
    public AdminPhotoDto.Item updateStatus(AdminPrincipal me, long id, AdminPhotoDto.StatusRequest req,
            ClientInfo client) {
        Photo existing = mustExist(id);
        String status = TextRules.trim(req.status());
        require(PhotoRules.checkStatus(status));

        photoMapper.update(null, new LambdaUpdateWrapper<Photo>()
                .set(Photo::getStatus, status)
                .set(Photo::getUpdateUser, OperatorContext.adminUserId())
                .set(Photo::getUpdateTime, LocalDateTime.now(clock))
                .eq(Photo::getId, id));

        String action = PhotoRules.STATUS_PUBLISHED.equals(status) ? "publish" : "unpublish";
        operationLog.record(me.id(), "photo", action, "photo", id,
                Map.of("title", existing.getTitle(), "status", status), client);
        log.info("切换照片上下架状态 id={} status={}", id, status);

        Photo updated = mustExist(id);
        UploadFile file = updated.getFileId() == null ? null : fileMapper.selectById(updated.getFileId());
        Category cat = updated.getCategoryId() == null ? null : categoryMapper.selectById(updated.getCategoryId());
        return toItem(updated, file, cat);
    }

    private Photo mustExist(long id) {
        Photo photo = photoMapper.selectById(id);
        if (photo == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "照片不存在");
        }
        return photo;
    }

    private Category requirePhotoCategory(Long categoryId, Long currentCategoryId) {
        if (categoryId == null) {
            throw BizException.badRequest("请选择照片分类");
        }
        Category category = categoryMapper.selectById(categoryId);
        if (category == null || !PhotoRules.CATEGORY_SCOPE.equals(category.getScope())) {
            throw BizException.badRequest("所选分类不存在或不属于照片墙");
        }
        boolean keepingUnchanged = currentCategoryId != null && Objects.equals(currentCategoryId, categoryId);
        if (!keepingUnchanged && !CategoryRules.STATUS_ENABLED.equals(category.getStatus())) {
            throw BizException.badRequest("该分类已停用，请改选启用中的照片分类");
        }
        return category;
    }

    private UploadFile requirePhotoFile(Long fileId) {
        if (fileId == null) {
            throw BizException.badRequest("请先上传照片");
        }
        UploadFile file = fileMapper.selectById(fileId);
        if (file == null || !PhotoRules.FILE_BIZ_TYPE.equals(file.getBizType())) {
            throw BizException.badRequest("所选图片不存在或用途不符，请重新上传");
        }
        return file;
    }

    private Map<Long, UploadFile> loadFiles(List<Photo> rows) {
        Set<Long> ids = rows.stream().map(Photo::getFileId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return fileMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(UploadFile::getId, Function.identity()));
    }

    private Map<Long, Category> loadCategories(List<Photo> rows) {
        Set<Long> ids = rows.stream().map(Photo::getCategoryId).filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return categoryMapper.selectByIds(ids).stream()
                .collect(Collectors.toMap(Category::getId, Function.identity()));
    }

    private AdminPhotoDto.Item toItem(Photo photo, UploadFile file, Category category) {
        AdminPhotoDto.ImageView image = toImageView(file);
        int width = image == null ? 0 : image.width();
        int height = image == null ? 0 : image.height();
        return new AdminPhotoDto.Item(
                photo.getId(),
                photo.getTitle(),
                photo.getCategoryId(),
                category == null ? "" : category.getName(),
                category == null ? "" : category.getStatus(),
                photo.getFileId(),
                image,
                PhotoRules.aspect(width, height),
                photo.getTakenDate(),
                photo.getLocation() == null ? "" : photo.getLocation(),
                photo.getDescription() == null ? "" : photo.getDescription(),
                photo.getStatus(),
                photo.getSort() == null ? 0 : photo.getSort(),
                photo.getCreateTime(),
                photo.getUpdateTime());
    }

    private AdminPhotoDto.ImageView toImageView(UploadFile file) {
        if (file == null) {
            return null;
        }
        String url = storage.publicUrl(file.getPath());
        String thumbUrl = TextRules.isBlank(file.getThumbPath()) ? url : storage.publicUrl(file.getThumbPath());
        return new AdminPhotoDto.ImageView(
                file.getId(),
                url,
                thumbUrl,
                file.getWidth() == null ? 0 : file.getWidth(),
                file.getHeight() == null ? 0 : file.getHeight(),
                file.getSizeBytes() == null ? 0L : file.getSizeBytes(),
                file.getMimeType() == null ? "" : file.getMimeType());
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }
}
