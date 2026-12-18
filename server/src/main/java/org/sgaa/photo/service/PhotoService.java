package org.sgaa.photo.service;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.sgaa.common.PageResult;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.text.TextRules;
import org.sgaa.photo.dto.PhotoDto;
import org.sgaa.photo.entity.Photo;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.photo.rule.PhotoRules;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

/**
 * 前台照片墙只读查询（游客与会员通用，仅返回上架项）。
 */
@Service
@RequiredArgsConstructor
public class PhotoService {

    private static final long DEFAULT_PAGE_SIZE = 12;

    private final PhotoMapper photoMapper;
    private final CategoryMapper categoryMapper;
    private final UploadFileMapper fileMapper;
    private final FileStorage storage;

    /** 返回启用中的照片分类，按后台排序升序。 */
    public List<PhotoDto.CategoryOption> categories() {
        List<Category> rows = categoryMapper.selectList(new LambdaQueryWrapper<Category>()
                .eq(Category::getScope, PhotoRules.CATEGORY_SCOPE)
                .eq(Category::getStatus, CategoryRules.STATUS_ENABLED)
                .orderByAsc(Category::getSort)
                .orderByAsc(Category::getId));
        return rows.stream()
                .map(c -> new PhotoDto.CategoryOption(c.getId(), c.getName()))
                .toList();
    }

    /**
     * 分页查询已上架照片，支持按分类筛选；按 sort 升序、id 降序展示。
     * 未上架照片（unpublished）永远不会出现在返回结果中。
     */
    public PageResult<PhotoDto.PublicItem> page(Long categoryId, long page, long size) {
        long p = PhotoRules.clampPage(page);
        long s = PhotoRules.clampSize(size, DEFAULT_PAGE_SIZE);

        LambdaQueryWrapper<Photo> query = new LambdaQueryWrapper<Photo>()
                .eq(Photo::getStatus, PhotoRules.STATUS_PUBLISHED)
                .eq(categoryId != null && categoryId > 0, Photo::getCategoryId, categoryId)
                .orderByAsc(Photo::getSort)
                .orderByDesc(Photo::getId);

        Page<Photo> result = photoMapper.selectPage(new Page<>(p, s), query);
        List<Photo> rows = result.getRecords();
        if (rows.isEmpty()) {
            return new PageResult<>(List.of(), result.getTotal(), result.getCurrent(), result.getSize());
        }

        Map<Long, UploadFile> files = loadFiles(rows);
        Map<Long, Category> cats = loadCategories(rows);

        List<PhotoDto.PublicItem> items = rows.stream()
                .map(photo -> toPublicItem(photo, files.get(photo.getFileId()), cats.get(photo.getCategoryId())))
                .toList();
        return new PageResult<>(items, result.getTotal(), result.getCurrent(), result.getSize());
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

    private PhotoDto.PublicItem toPublicItem(Photo photo, UploadFile file, Category category) {
        String url = file == null ? "" : storage.publicUrl(file.getPath());
        String thumbUrl = file == null ? ""
                : (TextRules.isBlank(file.getThumbPath()) ? url : storage.publicUrl(file.getThumbPath()));
        int width = file == null || file.getWidth() == null ? 0 : file.getWidth();
        int height = file == null || file.getHeight() == null ? 0 : file.getHeight();
        return new PhotoDto.PublicItem(
                photo.getId(),
                photo.getTitle(),
                photo.getCategoryId(),
                category == null ? "" : category.getName(),
                url,
                thumbUrl,
                width,
                height,
                PhotoRules.aspect(width, height),
                photo.getTakenDate(),
                photo.getLocation() == null ? "" : photo.getLocation(),
                photo.getDescription() == null ? "" : photo.getDescription(),
                photo.getSort() == null ? 0 : photo.getSort());
    }
}
