package org.sgaa.wechat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.sgaa.member.entity.MemberWechat;
import org.sgaa.member.mapper.MemberWechatMapper;
import org.sgaa.support.MybatisPlusTestSupport;
import org.sgaa.support.TestAuth;
import org.sgaa.wechat.entity.WechatEvent;
import org.sgaa.wechat.mapper.WechatEventMapper;
import org.sgaa.wechat.rule.WechatXml;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.dao.DuplicateKeyException;

/** 推送落库、去重与关注 / 取关 / 扫码的处理。openid 为虚构。 */
class WechatEventServiceTest {

    private final WechatEventMapper eventMapper = mock(WechatEventMapper.class);
    private final MemberWechatMapper wechatMapper = mock(MemberWechatMapper.class);
    private final WechatSceneListener listener = mock(WechatSceneListener.class);
    @SuppressWarnings("unchecked")
    private final ObjectProvider<WechatSceneListener> listeners = mock(ObjectProvider.class);
    private final WechatEventService service;

    WechatEventServiceTest() {
        when(listeners.orderedStream()).thenAnswer(inv -> Stream.of(listener));
        service = new WechatEventService(eventMapper, wechatMapper, listeners, TestAuth.fixedClock());
    }

    @BeforeAll
    static void initTableInfo() {
        MybatisPlusTestSupport.init(WechatEvent.class, MemberWechat.class);
    }

    private static String xml(String event, String key) {
        return "<xml><FromUserName><![CDATA[oTestOpenid0001]]></FromUserName><CreateTime>1700000000</CreateTime>"
                + "<MsgType><![CDATA[event]]></MsgType><Event><![CDATA[" + event + "]]></Event>"
                + (key == null ? "" : "<EventKey><![CDATA[" + key + "]]></EventKey>") + "</xml>";
    }

    private void stored(long id, String xml) {
        WechatEvent e = new WechatEvent();
        e.setId(id);
        e.setStatus("received");
        e.setEventType("x");
        e.setRawXml(xml);
        when(eventMapper.selectById(id)).thenReturn(e);
    }

    @Test
    void recordStoresTheEventWithItsDedupeKey() {
        String x = xml("subscribe", null);
        service.record(WechatXml.parse(x), x);
        ArgumentCaptor<WechatEvent> e = ArgumentCaptor.forClass(WechatEvent.class);
        verify(eventMapper).insert(e.capture());
        assertEquals("evt:oTestOpenid0001:1700000000:subscribe", e.getValue().getDedupeKey());
        assertEquals("oTestOpenid0001", e.getValue().getOpenid());
        assertEquals("received", e.getValue().getStatus());
    }

    @Test
    void duplicatePushIsIgnored() {
        doThrow(new DuplicateKeyException("dup")).when(eventMapper).insert(any(WechatEvent.class));
        String x = xml("subscribe", null);
        service.record(WechatXml.parse(x), x);
        verify(eventMapper, never()).selectById(any());
    }

    @Test
    void subscribeAndUnsubscribeUpdateTheBindingFlag() {
        stored(1, xml("subscribe", null));
        service.process(1);
        stored(2, xml("unsubscribe", null));
        service.process(2);
        verify(wechatMapper, times(2)).update(isNull(), any());
        verify(eventMapper, times(2)).update(isNull(), any());
        verify(listener, never()).onScan(any(), any(), org.mockito.ArgumentMatchers.anyBoolean());
    }

    @Test
    void scansAreHandedToTheSceneListener() {
        stored(3, xml("SCAN", "a1b2c3"));
        service.process(3);
        verify(listener).onScan("a1b2c3", "oTestOpenid0001", true);

        stored(4, xml("subscribe", "qrscene_d4e5f6"));
        service.process(4);
        verify(listener).onScan("d4e5f6", "oTestOpenid0001", true);
    }

    @Test
    void processedEventsAreNotHandledTwice() {
        WechatEvent done = new WechatEvent();
        done.setId(5L);
        done.setStatus("processed");
        when(eventMapper.selectById(5L)).thenReturn(done);
        service.process(5);
        verify(wechatMapper, never()).update(any(), any());
    }
}
