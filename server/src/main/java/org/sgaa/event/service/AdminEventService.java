package org.sgaa.event.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import org.jsoup.nodes.Entities;
import org.sgaa.article.entity.Article;
import org.sgaa.article.mapper.ArticleMapper;
import org.sgaa.common.BizException;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.entity.Event;
import org.sgaa.event.entity.EventArticle;
import org.sgaa.event.entity.EventPhoto;
import org.sgaa.event.mapper.EventArticleMapper;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.mapper.EventPhotoMapper;
import org.sgaa.photo.entity.Photo;
import org.sgaa.photo.mapper.PhotoMapper;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AdminEventService {
    private final EventMapper events;
    private final EventPhotoMapper eventPhotos;
    private final EventArticleMapper eventArticles;
    private final PhotoMapper photos;
    private final ArticleMapper articles;
    private final CategoryMapper categories;
    private final UploadFileMapper files;
    private final OperationLogService audit;
    private final Clock clock;

    @Transactional
    public long save(long adminId, Long id, EventDto.Save body, ClientInfo client) {
        Event existing = id == null ? null : lock(id);
        if (!body.endTime().isAfter(body.startTime()) || body.regDeadline().isAfter(body.endTime())) {
            throw BizException.badRequest("结束时间须晚于开始时间，报名截止不能晚于结束时间");
        }
        if (existing != null && body.capacity() > 0 && body.capacity() < existing.getRegisteredCount()) {
            throw BizException.conflict("活动名额不能少于已报名人数");
        }
        Category category = categories.selectById(body.categoryId());
        boolean unchanged = existing != null && body.categoryId().equals(existing.getCategoryId());
        if (category == null || !CategoryRules.SCOPE_EVENT.equals(category.getScope())
                || (!unchanged && !CategoryRules.STATUS_ENABLED.equals(category.getStatus()))) {
            throw BizException.badRequest("请选择有效的活动分类");
        }
        if (body.coverFileId() != null) {
            UploadFile file = files.selectById(body.coverFileId());
            if (file == null || !"event_cover".equals(file.getBizType())) throw BizException.badRequest("请重新上传活动封面");
        }
        Event e = new Event();
        e.setTitle(TextRules.trim(body.title()));
        e.setCategoryId(body.categoryId());
        e.setLocation(TextRules.trim(body.location()));
        e.setSummary(TextRules.trim(body.summary()));
        // 详情编辑器只接收纯文本，按 HTML 文本节点存入既有列，保留换行。
        e.setContentHtml(Entities.escape(TextRules.trim(body.content())));
        e.setStartTime(body.startTime());
        e.setEndTime(body.endTime());
        e.setRegDeadline(body.regDeadline());
        e.setCapacity(body.capacity());
        e.setShowInBanner(body.showInBanner());
        e.setBannerNotice(TextRules.trim(body.bannerNotice()));
        if (existing == null) {
            e.setCoverFileId(body.coverFileId());
            e.setStatus("unpublished");
            events.insert(e);
        } else {
            e.setId(id);
            events.update(e, new LambdaUpdateWrapper<Event>().eq(Event::getId, id)
                    .set(Event::getCoverFileId, body.coverFileId()));
        }
        saveReview(e.getId(), body.photoIds(), body.articleIds());
        audit.record(adminId, "event", id == null ? "create" : "update", "event", e.getId(),
                Map.of("capacity", e.getCapacity(), "showInBanner", e.getShowInBanner()), client);
        return e.getId();
    }

    private void saveReview(long id, List<Long> photoIds, List<Long> articleIds) {
        List<Long> p = photoIds == null ? List.of() : photoIds;
        List<Long> a = articleIds == null ? List.of() : articleIds;
        if (!p.isEmpty() && photos.selectCount(new LambdaQueryWrapper<Photo>()
                .in(Photo::getId, p).eq(Photo::getStatus, "published")) != p.size()) {
            throw BizException.badRequest("请重新选择已上架的照片");
        }
        if (!a.isEmpty() && articles.selectCount(new LambdaQueryWrapper<Article>()
                .in(Article::getId, a).eq(Article::getStatus, "published")) != a.size()) {
            throw BizException.badRequest("请重新选择已上架的文章");
        }
        eventPhotos.delete(new LambdaQueryWrapper<EventPhoto>().eq(EventPhoto::getEventId, id));
        eventArticles.delete(new LambdaQueryWrapper<EventArticle>().eq(EventArticle::getEventId, id));
        for (int i = 0; i < p.size(); i++) {
            var link = new EventPhoto();
            link.setEventId(id);
            link.setPhotoId(p.get(i));
            link.setSort(i);
            eventPhotos.insert(link);
        }
        for (int i = 0; i < a.size(); i++) {
            var link = new EventArticle();
            link.setEventId(id);
            link.setArticleId(a.get(i));
            link.setSort(i);
            eventArticles.insert(link);
        }
    }

    @Transactional
    public void status(long adminId, long id, String status, ClientInfo client) {
        Event existing = lock(id);
        String action = switch (status) {
            case "published" -> "publish";
            case "unpublished" -> "unpublish";
            case "closed" -> "close";
            default -> throw BizException.badRequest("无效的活动状态");
        };
        if (status.equals(existing.getStatus()) || ("closed".equals(status) && !"published".equals(existing.getStatus()))) {
            throw BizException.conflict("活动状态已变化，请刷新列表");
        }
        var update = new Event();
        update.setId(id);
        update.setStatus(status);
        if ("published".equals(status) && existing.getPublishedAt() == null) {
            update.setPublishedAt(LocalDateTime.now(clock));
        }
        events.updateById(update);
        audit.record(adminId, "event", action, "event", id, Map.of("status", status), client);
    }

    private Event lock(long id) {
        Event event = events.lock(id);
        if (event == null) throw BizException.notFound();
        return event;
    }
}
