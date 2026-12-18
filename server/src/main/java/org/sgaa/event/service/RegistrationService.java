package org.sgaa.event.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.sgaa.common.BizException;
import org.sgaa.common.ErrorCode;
import org.sgaa.common.csv.CsvWriter;
import org.sgaa.common.text.TextRules;
import org.sgaa.common.web.ClientInfo;
import org.sgaa.event.dto.EventDto;
import org.sgaa.event.entity.Event;
import org.sgaa.event.entity.EventRegistration;
import org.sgaa.event.mapper.EventMapper;
import org.sgaa.event.mapper.EventRegistrationMapper;
import org.sgaa.event.rule.EventPhase;
import org.sgaa.event.rule.EventPhaseResolver;
import org.sgaa.event.rule.RegistrationRules;
import org.sgaa.member.rule.MemberProfileRules;
import org.sgaa.notify.service.NotificationService;
import org.sgaa.system.service.OperationLogService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {
    private final EventMapper events;
    private final EventRegistrationMapper registrations;
    private final NotificationService notifications;
    private final OperationLogService audit;
    private final Clock clock;

    @Transactional
    public void register(long id, long memberId, EventDto.Register body) {
        if (!MemberProfileRules.isValidRealName(body.name())) throw BizException.badRequest("请填写 2–20 字的报名人姓名");
        if (!MemberProfileRules.isMainlandPhone(body.phone())) throw BizException.badRequest("请输入 11 位中国大陆手机号");
        int n;
        try {
            n = body.attendees() == null ? 0 : body.attendees().intValueExact();
        } catch (ArithmeticException ex) {
            throw BizException.badRequest("报名人数需为 1–5 的整数");
        }
        if (!RegistrationRules.isValidAttendees(n, 0, 0)) throw BizException.badRequest("报名人数需为 1–5 的整数");

        // 先条件更新锁定活动行。后续重复报名、凭证或通知写入失败都会在同一事务退回名额。
        int reserved = events.reserve(id, n, LocalDateTime.now(clock));
        Event event = events.lock(id);
        EventQueryService.requireVisible(event);
        LocalDateTime now = LocalDateTime.now(clock);
        // 等待行锁时也可能跨过截止时间。
        EventPhase phase = EventPhaseResolver.resolve(event.getStatus(), event.getEndTime(), event.getRegDeadline(),
                event.getCapacity(), event.getRegisteredCount(), now);
        if (phase == EventPhase.ENDED || phase == EventPhase.DEADLINE) throw BizException.conflict(phase.text());
        if (reserved == 0) throw new BizException(ErrorCode.EVENT_CAPACITY_EXCEEDED);

        EventRegistration old = lockRegistration(id, memberId);
        if (old != null && !"cancelled".equals(old.getStatus())) throw BizException.conflict("您已报名，请勿重复提交");
        EventRegistration r = new EventRegistration();
        r.setEventId(id);
        r.setMemberId(memberId);
        r.setName(TextRules.trim(body.name()));
        r.setPhone(TextRules.trim(body.phone()));
        r.setAttendees(n);
        r.setRemark(body.remark() == null ? "" : body.remark());
        r.setStatus("confirmed");
        r.setCheckedIn(false);
        r.setCreateTime(now);
        if (old == null) {
            registrations.insert(r);
        } else {
            registrations.update(r, new LambdaUpdateWrapper<EventRegistration>()
                    .eq(EventRegistration::getId, old.getId())
                    .set(EventRegistration::getCancelledAt, null).set(EventRegistration::getCheckedInAt, null));
        }
        notifyMember(event, memberId, n, true);
    }

    @Transactional
    public void cancel(long id, long memberId) {
        Event event = events.lock(id);
        EventQueryService.requireVisible(event);
        EventRegistration r = lockRegistration(id, memberId);
        if (r == null || !"confirmed".equals(r.getStatus())) throw BizException.conflict("当前没有有效报名");
        if (r.getCheckedIn()) throw BizException.conflict("已签到，请联系活动负责人");
        LocalDateTime now = LocalDateTime.now(clock);
        if (now.isAfter(event.getEndTime())) throw BizException.conflict("活动已结束");
        if (events.release(id, r.getAttendees(), now) != 1) throw BizException.conflict("名额异常，请联系活动负责人");
        registrations.update(null, new LambdaUpdateWrapper<EventRegistration>()
                .eq(EventRegistration::getId, r.getId()).set(EventRegistration::getStatus, "cancelled")
                .set(EventRegistration::getCancelledAt, now).set(EventRegistration::getUpdateTime, now)
                .set(EventRegistration::getUpdateUser, null));
        notifyMember(event, memberId, r.getAttendees(), false);
    }

    private EventRegistration lockRegistration(long id, long memberId) {
        return registrations.selectOne(new LambdaQueryWrapper<EventRegistration>()
                .eq(EventRegistration::getEventId, id).eq(EventRegistration::getMemberId, memberId).last("FOR UPDATE"));
    }

    private void notifyMember(Event event, long memberId, int n, boolean registered) {
        String type = registered ? "event.registered" : "event.cancelled";
        String title = registered ? "活动报名成功" : "已取消报名";
        String content = "《" + event.getTitle() + "》" + title + "，共 " + n + " 人。";
        notifications.toMember(type, memberId, title, content, "/event/" + event.getId(), "event", event.getId());
        notifications.toAdmins(type, "event:registration", title, content, "/events", "event", event.getId());
    }

    public List<EventDto.Row> roster(long id) {
        if (!events.exists(new LambdaQueryWrapper<Event>().eq(Event::getId, id))) throw BizException.notFound();
        return registrations.selectList(new LambdaQueryWrapper<EventRegistration>()
                .eq(EventRegistration::getEventId, id).eq(EventRegistration::getStatus, "confirmed")
                .orderByAsc(EventRegistration::getCreateTime, EventRegistration::getId))
                .stream().map(EventDto.Row::from).toList();
    }

    @Transactional
    public void checkIn(long adminId, long id, long registrationId, boolean target, ClientInfo client) {
        LocalDateTime now = LocalDateTime.now(clock);
        int changed = registrations.update(null, new LambdaUpdateWrapper<EventRegistration>()
                .eq(EventRegistration::getEventId, id).eq(EventRegistration::getId, registrationId)
                .eq(EventRegistration::getStatus, "confirmed").eq(EventRegistration::getCheckedIn, !target)
                .set(EventRegistration::getCheckedIn, target).set(EventRegistration::getCheckedInAt, target ? now : null)
                .set(EventRegistration::getUpdateTime, now).set(EventRegistration::getUpdateUser, adminId));
        if (changed != 1) throw BizException.conflict("报名或签到状态已变化，请刷新名单");
        audit.record(adminId, "event", target ? "check_in" : "undo_check_in", "event_registration", registrationId,
                Map.of("eventId", id), client);
    }

    @Transactional
    public String export(long adminId, long id, ClientInfo client) {
        var time = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        var rows = roster(id).stream().map(r -> List.of(r.name(), r.phone(), r.attendees(),
                r.remark() == null ? "" : r.remark(), time.format(r.createTime()), "已确认", r.checkedIn() ? "已签到" : "未签到"))
                .toList();
        String csv = CsvWriter.document(List.of("姓名", "电话", "人数", "备注", "报名时间", "状态", "签到状态"), rows);
        audit.record(adminId, "event", "export", "event", id, Map.of("rows", rows.size()), client);
        log.info("导出活动报名名单 adminId={} eventId={} rows={}", adminId, id, rows.size());
        return csv;
    }
}
