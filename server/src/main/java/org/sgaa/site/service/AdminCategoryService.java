package org.sgaa.site.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.context.OperatorContext;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.site.dto.AdminCategoryDto;
import org.sgaa.site.entity.Category;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.system.security.AdminPrincipal;
import org.sgaa.system.service.OperationLogService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 后台分类管理（表 category，docs/database.md 4.4）。
 * 文章、照片、活动分类与留言板主题标签共用，停用后不能再选、已有内容保留，不做物理删除。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminCategoryService {

    private static final Comparator<Category> ORDER = Comparator
            .comparingInt((Category c) -> CategoryRules.scopeRank(c.getScope()))
            .thenComparingInt(c -> c.getSort() == null ? 0 : c.getSort())
            .thenComparingLong(c -> c.getId() == null ? 0L : c.getId());

    private final CategoryMapper mapper;
    private final OperationLogService operationLog;
    private final Clock clock;

    public List<AdminCategoryDto.Item> list(String scope, String status, String keyword) {
        String s = TextRules.trim(scope);
        if (!s.isEmpty()) {
            require(CategoryRules.checkScope(s));
        }
        String st = TextRules.trim(status);
        if (!st.isEmpty()) {
            require(CategoryRules.checkStatus(st));
        }
        String kw = TextRules.trim(keyword);
        List<Category> rows = mapper.selectList(new LambdaQueryWrapper<Category>()
                .eq(!s.isEmpty(), Category::getScope, s)
                .eq(!st.isEmpty(), Category::getStatus, st)
                .like(!kw.isEmpty(), Category::getName, kw)
                .orderByAsc(Category::getSort)
                .orderByAsc(Category::getId));
        return rows.stream().sorted(ORDER).map(AdminCategoryService::toItem).toList();
    }

    @Transactional
    public AdminCategoryDto.Item create(AdminPrincipal me, AdminCategoryDto.CreateRequest req, ClientInfo client) {
        String scope = TextRules.trim(req.scope());
        String name = TextRules.trim(req.name());
        Integer sort = req.sort();
        String status = TextRules.isBlank(req.status()) ? CategoryRules.STATUS_ENABLED : TextRules.trim(req.status());

        require(CategoryRules.checkScope(scope));
        require(CategoryRules.checkName(name));
        require(CategoryRules.checkSort(sort));
        require(CategoryRules.checkStatus(status));
        ensureUnique(scope, name, null);

        Category entity = new Category();
        entity.setScope(scope);
        entity.setName(name);
        entity.setSort(sort);
        entity.setStatus(status);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("该板块下已存在同名分类");
        }
        operationLog.record(me.id(), "category", "create", "category", entity.getId(),
                Map.of("scope", scope, "name", name, "sort", sort, "status", status), client);
        log.info("新建分类 id={} scope={} sort={} status={}", entity.getId(), scope, sort, status);
        Category saved = mapper.selectById(entity.getId());
        return toItem(saved == null ? entity : saved);
    }

    @Transactional
    public AdminCategoryDto.Item update(AdminPrincipal me, long id, AdminCategoryDto.UpdateRequest req, ClientInfo client) {
        Category existing = mustExist(id);
        String name = TextRules.trim(req.name());
        Integer sort = req.sort();
        String status = TextRules.trim(req.status());

        require(CategoryRules.checkName(name));
        require(CategoryRules.checkSort(sort));
        require(CategoryRules.checkStatus(status));
        ensureUnique(existing.getScope(), name, id);

        try {
            mapper.update(null, new LambdaUpdateWrapper<Category>()
                    .set(Category::getName, name)
                    .set(Category::getSort, sort)
                    .set(Category::getStatus, status)
                    .set(Category::getUpdateUser, OperatorContext.adminUserId())
                    .set(Category::getUpdateTime, LocalDateTime.now(clock))
                    .eq(Category::getId, id));
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("该板块下已存在同名分类");
        }
        operationLog.record(me.id(), "category", "update", "category", id,
                Map.of("scope", existing.getScope(), "name", name, "sort", sort, "status", status), client);
        log.info("修改分类 id={} scope={} sort={} status={}", id, existing.getScope(), sort, status);
        return toItem(mustExist(id));
    }

    @Transactional
    public AdminCategoryDto.Item updateStatus(AdminPrincipal me, long id, AdminCategoryDto.StatusRequest req,
            ClientInfo client) {
        Category existing = mustExist(id);
        String status = TextRules.trim(req.status());
        require(CategoryRules.checkStatus(status));

        mapper.update(null, new LambdaUpdateWrapper<Category>()
                .set(Category::getStatus, status)
                .set(Category::getUpdateUser, OperatorContext.adminUserId())
                .set(Category::getUpdateTime, LocalDateTime.now(clock))
                .eq(Category::getId, id));
        String action = CategoryRules.STATUS_ENABLED.equals(status) ? "enable" : "disable";
        operationLog.record(me.id(), "category", action, "category", id,
                Map.of("scope", existing.getScope(), "name", existing.getName()), client);
        log.info("切换分类状态 id={} scope={} status={}", id, existing.getScope(), status);
        return toItem(mustExist(id));
    }

    private Category mustExist(long id) {
        Category c = mapper.selectById(id);
        if (c == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "分类不存在");
        }
        return c;
    }

    private void ensureUnique(String scope, String name, Long excludeId) {
        boolean taken = mapper.exists(new LambdaQueryWrapper<Category>()
                .eq(Category::getScope, scope)
                .eq(Category::getName, name)
                .ne(excludeId != null, Category::getId, excludeId));
        if (taken) {
            throw BizException.conflict("该板块下已存在同名分类");
        }
    }

    private static void require(String error) {
        if (error != null) {
            throw BizException.badRequest(error);
        }
    }

    private static AdminCategoryDto.Item toItem(Category c) {
        return new AdminCategoryDto.Item(c.getId(), c.getScope(), c.getName(), c.getSort() == null ? 0 : c.getSort(),
                c.getStatus(), c.getCreateTime(), c.getUpdateTime());
    }
}
