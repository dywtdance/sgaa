package org.sgaa.moderation.service;

import java.util.List;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.moderation.entity.SensitiveWord;
import org.sgaa.moderation.mapper.SensitiveWordMapper;
import org.sgaa.moderation.rule.SensitiveWordMatcher;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;

import lombok.RequiredArgsConstructor;

/**
 * 发布前的敏感词检查（docs/spec/SPEC.md 4.6 节）：文章评论、留言板主留言与留言评论共用。
 * 命中即拦截、不保存，提示命中的词；词表维护在第 09 步（互动治理）的后台页面。
 */
@Service
@RequiredArgsConstructor
public class SensitiveWordService {

    private final SensitiveWordMapper mapper;

    /** 命中时抛出 {@link ErrorCode#SENSITIVE_WORD}，提示「内容包含敏感词：xx，请修改后再发布」。 */
    public void check(String text) {
        List<String> words = mapper.selectList(new LambdaQueryWrapper<SensitiveWord>().select(SensitiveWord::getWord))
                .stream().map(SensitiveWord::getWord).toList();
        List<String> hits = SensitiveWordMatcher.findHits(text, words);
        if (!hits.isEmpty()) {
            throw new BizException(ErrorCode.SENSITIVE_WORD, "内容包含敏感词：" + String.join("、", hits) + "，请修改后再发布");
        }
    }
}
