package org.sgaa.moderation.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.moderation.dto.SensitiveWordDto;
import org.sgaa.moderation.entity.SensitiveWord;
import org.sgaa.moderation.mapper.SensitiveWordMapper;
import org.sgaa.moderation.rule.SensitiveWordRules;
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
 * 后台敏感词表增删改查（表 sensitive_word，docs/spec/SPEC.md 4.6、docs/database.md 4.5）。
 * 保存前转小写并去全部空格；空词或重复词拒绝；全部写操作记入操作日志。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminSensitiveWordService {

    private final SensitiveWordMapper mapper;
    private final OperationLogService operationLog;
    private final Clock clock;

    public List<SensitiveWordDto.Item> list(String keyword) {
        String kw = SensitiveWordRules.normalize(keyword);
        return mapper.selectList(new LambdaQueryWrapper<SensitiveWord>()
                        .like(!kw.isEmpty(), SensitiveWord::getWord, kw)
                        .orderByDesc(SensitiveWord::getId))
                .stream()
                .map(AdminSensitiveWordService::toItem)
                .toList();
    }

    @Transactional
    public SensitiveWordDto.Item create(AdminPrincipal me, String rawWord, ClientInfo client) {
        String normalized = normalizeAndValidate(rawWord);
        ensureUnique(normalized, null);

        SensitiveWord entity = new SensitiveWord();
        entity.setWord(normalized);
        try {
            mapper.insert(entity);
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("该敏感词已存在");
        }
        operationLog.record(me.id(), "sensitive_word", "create", "sensitive_word", entity.getId(),
                Map.of("word", normalized), client);
        log.info("新增敏感词 id={} word={} adminId={}", entity.getId(), normalized, me.id());
        SensitiveWord saved = mapper.selectById(entity.getId());
        return toItem(saved == null ? entity : saved);
    }

    @Transactional
    public SensitiveWordDto.Item update(AdminPrincipal me, long id, String rawWord, ClientInfo client) {
        SensitiveWord existing = mustExist(id);
        String normalized = normalizeAndValidate(rawWord);
        if (normalized.equals(existing.getWord())) {
            return toItem(existing);
        }
        ensureUnique(normalized, id);

        LocalDateTime now = LocalDateTime.now(clock);
        try {
            mapper.update(null, new LambdaUpdateWrapper<SensitiveWord>()
                    .set(SensitiveWord::getWord, normalized)
                    .set(SensitiveWord::getUpdateUser, me.id())
                    .set(SensitiveWord::getUpdateTime, now)
                    .eq(SensitiveWord::getId, id));
        } catch (DuplicateKeyException e) {
            throw BizException.conflict("该敏感词已存在");
        }
        operationLog.record(me.id(), "sensitive_word", "update", "sensitive_word", id,
                Map.of("before", existing.getWord(), "after", normalized), client);
        log.info("修改敏感词 id={} before={} after={} adminId={}", id, existing.getWord(), normalized, me.id());
        return toItem(mustExist(id));
    }

    @Transactional
    public void delete(AdminPrincipal me, long id, ClientInfo client) {
        SensitiveWord existing = mustExist(id);
        mapper.deleteById(id);
        operationLog.record(me.id(), "sensitive_word", "delete", "sensitive_word", id,
                Map.of("word", existing.getWord()), client);
        log.info("删除敏感词 id={} word={} adminId={}", id, existing.getWord(), me.id());
    }

    private SensitiveWord mustExist(long id) {
        SensitiveWord word = mapper.selectById(id);
        if (word == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "敏感词不存在");
        }
        return word;
    }

    private void ensureUnique(String normalized, Long excludeId) {
        boolean exists = mapper.exists(new LambdaQueryWrapper<SensitiveWord>()
                .eq(SensitiveWord::getWord, normalized)
                .ne(excludeId != null, SensitiveWord::getId, excludeId));
        if (exists) {
            throw BizException.conflict("该敏感词已存在");
        }
    }

    private static String normalizeAndValidate(String rawWord) {
        String normalized = SensitiveWordRules.normalize(rawWord);
        String error = SensitiveWordRules.checkNormalized(normalized);
        if (error != null) {
            throw BizException.badRequest(error);
        }
        return normalized;
    }

    private static SensitiveWordDto.Item toItem(SensitiveWord w) {
        return new SensitiveWordDto.Item(w.getId(), w.getWord(), w.getCreateTime(), w.getUpdateTime());
    }
}
