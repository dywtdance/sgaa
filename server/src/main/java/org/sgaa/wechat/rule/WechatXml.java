package org.sgaa.wechat.rule;

import java.io.StringReader;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;

import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * 解析微信推送的 XML：只取根元素下一层的各个字段（ToUserName、FromUserName、MsgType、Event、EventKey……）。
 *
 * <p>推送来自公网，按不可信输入处理：禁用 DOCTYPE、外部实体和外部 DTD，防止 XXE；报文长度由调用方限制。
 */
public final class WechatXml {

    /** 推送报文的上限，正常的事件推送只有几百字节。 */
    public static final int MAX_LENGTH = 64 * 1024;

    private WechatXml() {
    }

    public static Map<String, String> parse(String xml) {
        if (xml == null || xml.isBlank() || xml.length() > MAX_LENGTH) {
            throw new IllegalArgumentException("推送报文为空或过长");
        }
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            DocumentBuilder builder = factory.newDocumentBuilder();
            builder.setErrorHandler(null);
            Element root = builder.parse(new InputSource(new StringReader(xml))).getDocumentElement();
            Map<String, String> fields = new LinkedHashMap<>();
            NodeList children = root.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                Node node = children.item(i);
                if (node.getNodeType() == Node.ELEMENT_NODE) {
                    fields.put(node.getNodeName(), node.getTextContent().trim());
                }
            }
            return fields;
        } catch (Exception e) {
            throw new IllegalArgumentException("推送报文不是合法的 XML", e);
        }
    }
}
