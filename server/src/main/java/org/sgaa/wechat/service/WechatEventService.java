package org.sgaa.wechat.service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.sgaa.common.log.LogMasks;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.wechat.entity.WechatEvent;
import org.sgaa.wechat.mapper.WechatEventMapper;
import org.sgaa.wechat.rule.WechatEvents;
import org.sgaa.wechat.rule.WechatXml;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;

import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * 微信推送的落库与处理（docs/database.md 4.7）：先落库再立即返回，保证 5 秒内响应微信；
 * dedupe_key 唯一索引去掉微信的重试；处理放到后台线程。
 *
 * <ul>
 *   <li>关注 / 取消关注：更新 member_wechat 的 subscribed。取消关注只做标记，绑定保留（4.1）；</li>
 *   <li>扫带参数二维码：交给 {@link WechatSceneListener}（M1-5 第二批）；</li>
 *   <li>其他消息（用户发的文字、点菜单等）只落库，不处理。</li>
 * </ul>
 * 服务重启等原因漏处理的，每分钟补一次；处理过的推送保留 90 天。
 */
@Slf4j
@Service
public class WechatEventService {

    static final String RECEIVED = "received";
    static final String PROCESSED = "processed";
    static final String FAILED = "failed";
    private static final int RETENTION_DAYS = 90;

    private final WechatEventMapper eventMapper;
    private final MemberWechatMapper wechatMapper;
    private final ObjectProvider<WechatSceneListener> sceneListeners;
    private final Clock clock;
    private final ExecutorService executor;

    public WechatEventService(WechatEventMapper eventMapper, MemberWechatMapper wechatMapper,
            ObjectProvider<WechatSceneListener> sceneListeners, Clock clock) {
        this.eventMapper = eventMapper;
        this.wechatMapper = wechatMapper;
        this.sceneListeners = sceneListeners;
        this.clock = clock;
        AtomicInteger n = new AtomicInteger();
        this.executor = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "wechat-event-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        });
    }

    /**
     * 落库并交给后台线程处理。重复推送（微信重试）直接忽略。
     *
     * @param fields 解析后的字段（WechatXml）
     * @param xml    解密后的原始报文
     */
    public void record(Map<String, String> fields, String xml) {
        WechatEvent e = new WechatEvent();
        e.setDedupeKey(truncate(WechatEvents.dedupeKey(fields), 128));
        e.setOpenid(truncate(fields.getOrDefault("FromUserName", ""), 64));
        e.setMsgType(truncate(fields.getOrDefault("MsgType", ""), 16));
        e.setEventType(truncate(fields.get("Event"), 32));
        e.setEventKey(truncate(fields.get("EventKey"), 128));
        e.setRawXml(xml);
        e.setStatus(RECEIVED);
        try {
            eventMapper.insert(e);
        } catch (DuplicateKeyException dup) {
            log.debug("重复的微信推送，忽略 key={}", e.getDedupeKey());
            return;
        }
        Long id = e.getId();
        if (id != null) {
            executor.execute(() -> process(id));
        }
    }

    /** 处理一条推送；已处理过的跳过。 */
    void process(long id) {
        WechatEvent e = eventMapper.selectById(id);
        if (e == null || !RECEIVED.equals(e.getStatus())) {
            return;
        }
        String status = PROCESSED;
        String error = null;
        try {
            handle(WechatXml.parse(e.getRawXml()));
        } catch (RuntimeException ex) {
            status = FAILED;
            error = truncate(ex.getClass().getSimpleName() + "：" + ex.getMessage(), 500);
            log.error("处理微信推送失败 id={} event={}", id, e.getEventType(), ex);
        }
        eventMapper.update(null, new LambdaUpdateWrapper<WechatEvent>()
                .set(WechatEvent::getStatus, status)
                .set(WechatEvent::getProcessedAt, LocalDateTime.now(clock))
                .set(WechatEvent::getErrorMsg, error)
                .eq(WechatEvent::getId, id)
                .eq(WechatEvent::getStatus, RECEIVED));
    }

    private void handle(Map<String, String> m) {
        if (!"event".equals(m.get("MsgType"))) {
            return;
        }
        String openid = m.get("FromUserName");
        String event = m.get("Event");
        LocalDateTime now = LocalDateTime.now(clock);
        if (WechatEvents.SUBSCRIBE.equals(event)) {
            int n = wechatMapper.update(null, new LambdaUpdateWrapper<MemberWechat>()
                    .set(MemberWechat::getSubscribed, true)
                    .set(MemberWechat::getSubscribedAt, now)
                    .eq(MemberWechat::getOpenid, openid));
            log.info("微信关注 openid={} 已绑定会员={}", LogMasks.id(openid), n > 0);
        } else if (WechatEvents.UNSUBSCRIBE.equals(event)) {
            int n = wechatMapper.update(null, new LambdaUpdateWrapper<MemberWechat>()
                    .set(MemberWechat::getSubscribed, false)
                    .set(MemberWechat::getUnsubscribedAt, now)
                    .eq(MemberWechat::getOpenid, openid));
            log.info("微信取消关注 openid={} 已绑定会员={}", LogMasks.id(openid), n > 0);
        }
        String scene = WechatEvents.scene(m);
        if (scene != null) {
            sceneListeners.orderedStream().forEach(listener -> listener.onScan(scene, openid, true));
        }
    }

    /** 补处理：服务重启、线程池满等原因落了库却没处理的推送。 */
    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void retryPending() {
        List<WechatEvent> pending = eventMapper.selectList(new LambdaQueryWrapper<WechatEvent>()
                .select(WechatEvent::getId)
                .eq(WechatEvent::getStatus, RECEIVED)
                .lt(WechatEvent::getCreateTime, LocalDateTime.now(clock).minusMinutes(1))
                .orderByAsc(WechatEvent::getId)
                .last("LIMIT 50"));
        for (WechatEvent e : pending) {
            process(e.getId());
        }
    }

    /** 每天凌晨删掉 90 天以前的推送。 */
    @Scheduled(cron = "0 20 4 * * *")
    public void purgeOld() {
        int n = eventMapper.delete(new LambdaQueryWrapper<WechatEvent>()
                .lt(WechatEvent::getCreateTime, LocalDateTime.now(clock).minusDays(RETENTION_DAYS)));
        if (n > 0) {
            log.info("清理 {} 天前的微信推送 {} 条", RETENTION_DAYS, n);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
