package org.sgaa.event.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.jsoup.Jsoup;
import org.sgaa.common.BizException;
import org.sgaa.common.PageResult;
import org.sgaa.common.file.FileStorage;
import org.sgaa.common.file.ImageUploadService;
import org.sgaa.common.text.TextRules;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.entity.Event;
import org.sgaa.event.entity.EventRegistration;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.mapper.EventRegistrationMapper;
import org.sgaa.event.rule.EventPhase;
import org.sgaa.event.rule.EventPhaseResolver;
import org.sgaa.member.security.MemberPrincipal;
import org.sgaa.site.entity.Category;
import org.sgaa.site.entity.UploadFile;
import org.sgaa.site.mapper.CategoryMapper;
import org.sgaa.site.mapper.UploadFileMapper;
import org.sgaa.site.rule.CategoryRules;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EventQueryService {
    private final EventMapper events;
    private final EventRegistrationMapper registrations;
    private final CategoryMapper categories;
    private final UploadFileMapper files;
    private final FileStorage storage;
    private final Clock clock;

    public PageResult<EventDto.Item> page(String filter, MemberPrincipal me, long page, long size) {
        if (!List.of("all", "open", "closed", "past", "mine").contains(filter)) {
            throw BizException.badRequest("请选择有效的活动筛选条件");
        }
        Long memberId = me != null && me.approved() ? me.id() : null;
        if ("mine".equals(filter) && memberId == null) {
            return PageResult.empty(page, size);
        }
        LocalDateTime now = LocalDateTime.now(clock);
        // 排序有时间参数，自动改写 COUNT 会保留 ORDER BY 并生成非法聚合查询。
        Page<Event> request = new Page<Event>(page, size).setOptimizeCountSql(false);
        return items(events.visiblePage(request, filter, memberId, now), now);
    }

    /** 近期活动：未结束的公开活动，按开始时间从近到远（SPEC 4.1、第 08 步首页）。 */
    public List<EventDto.Item> upcoming(int limit) {
        if (limit <= 0) {
            return List.of();
        }
        LocalDateTime now = LocalDateTime.now(clock);
        List<Event> rows = events.selectList(new LambdaQueryWrapper<Event>()
                .select(Event.class, field -> !"content_html".equals(field.getColumn()))
                .in(Event::getStatus, List.of("published", "closed"))
                .ge(Event::getEndTime, now)
                .orderByAsc(Event::getStartTime)
                .orderByAsc(Event::getId)
                .last("LIMIT " + limit));
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = categories.selectList(new LambdaQueryWrapper<Category>()
                .eq(Category::getScope, CategoryRules.SCOPE_EVENT)).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
        return rows.stream().map(e -> item(e, names.get(e.getCategoryId()), now)).toList();
    }

    public PageResult<EventDto.Item> adminPage(String keyword, String status, long page, long size) {
        String kw = TextRules.escapeLike(TextRules.trim(keyword));
        var result = events.selectPage(new Page<>(page, size), new LambdaQueryWrapper<Event>()
                .select(Event.class, field -> !"content_html".equals(field.getColumn()))
                .eq(!TextRules.isBlank(status), Event::getStatus, status)
                .like(!kw.isEmpty(), Event::getTitle, kw)
                .orderByDesc(Event::getStartTime, Event::getId));
        return items(result, LocalDateTime.now(clock));
    }

    private PageResult<EventDto.Item> items(Page<Event> page, LocalDateTime now) {
        Map<Long, String> names = categories.selectList(new LambdaQueryWrapper<Category>()
                .eq(Category::getScope, CategoryRules.SCOPE_EVENT)).stream()
                .collect(Collectors.toMap(Category::getId, Category::getName));
        return PageResult.of(page, e -> item(e, names.get(e.getCategoryId()), now));
    }

    private EventDto.Item item(Event e, String category, LocalDateTime now) {
        EventPhase phase = EventPhaseResolver.resolve(e.getStatus(), e.getEndTime(), e.getRegDeadline(),
                e.getCapacity(), e.getRegisteredCount(), now);
        return new EventDto.Item(e.getId(), e.getTitle(), e.getCategoryId(), category, e.getSummary(),
                e.getLocation(), e.getStartTime(), e.getEndTime(), e.getRegDeadline(), e.getCapacity(),
                e.getRegisteredCount(), e.getStatus(), phase.code(), phase.text(), !now.isBefore(e.getStartTime()),
                e.getShowInBanner());
    }

    public EventDto.Detail detail(long id, MemberPrincipal me) {
        Event event = events.selectById(id);
        requireVisible(event);
        EventDto.Receipt receipt = null;
        if (me != null && me.approved()) {
            EventRegistration r = registrations.selectOne(new LambdaQueryWrapper<EventRegistration>()
                    .eq(EventRegistration::getEventId, id).eq(EventRegistration::getMemberId, me.id())
                    .eq(EventRegistration::getStatus, "confirmed"));
            if (r != null) {
                receipt = new EventDto.Receipt(r.getId(), r.getAttendees(), r.getCreateTime(), r.getCheckedIn());
            }
        }
        return detail(event, receipt);
    }

    static void requireVisible(Event event) {
        if (event == null || !List.of("published", "closed").contains(event.getStatus())) {
            throw BizException.notFound();
        }
    }

    public EventDto.Detail adminDetail(long id) {
        Event event = events.selectById(id);
        if (event == null) throw BizException.notFound();
        return detail(event, null);
    }

    private EventDto.Detail detail(Event e, EventDto.Receipt receipt) {
        Category category = e.getCategoryId() == null ? null : categories.selectById(e.getCategoryId());
        var item = item(e, category == null ? null : category.getName(), LocalDateTime.now(clock));
        List<EventDto.Photo> photos = events.photos(e.getId()).stream()
                .map(p -> new EventDto.Photo(p.id(), p.title(), storage.publicUrl(p.url()),
                        storage.publicUrl(p.thumbUrl() == null ? p.url() : p.thumbUrl()))).toList();
        String text = e.getContentHtml() == null ? "" : Jsoup.parseBodyFragment(e.getContentHtml()).body().wholeText();
        return new EventDto.Detail(item, text, cover(e.getCoverFileId()), e.getBannerNotice(), photos,
                events.articles(e.getId()), receipt);
    }

    private ImageUploadService.Result cover(Long id) {
        UploadFile f = id == null ? null : files.selectById(id);
        if (f == null || !"event_cover".equals(f.getBizType())) return null;
        String url = storage.publicUrl(f.getPath());
        return new ImageUploadService.Result(id, url, f.getThumbPath() == null ? url : storage.publicUrl(f.getThumbPath()),
                f.getWidth() == null ? 0 : f.getWidth(), f.getHeight() == null ? 0 : f.getHeight(),
                f.getSizeBytes(), f.getMimeType());
    }

    public EventDto.Options options(String keyword) {
        String pattern = "%" + TextRules.escapeLike(TextRules.trim(keyword)) + "%";
        return new EventDto.Options(events.photoOptions(pattern), events.articleOptions(pattern));
    }
}
