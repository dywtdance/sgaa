-- =====================================================================
-- V4：微信公众号参数存数据库（docs/database.md 第 7 节 2026-12-13、2026-12-14），
--     系统管理下新增「微信配置」页面（admin 路由 WechatConfig，后端 wechat.controller.AdminWechatConfigController）。
-- AppSecret、Token、EncodingAESKey 以 AES-GCM 密文存放，主密钥是环境变量 SGAA_SECRET_KEY（common.crypto.SecretCipher）。
-- 按 db/migration/README.md 的约定，新增的菜单与权限同时授予内置角色 super_admin（id = 1）。
-- =====================================================================

CREATE TABLE wechat_config (
    id             BIGINT       NOT NULL COMMENT '固定为 1：一个环境只对接一个公众号',
    app_id         VARCHAR(32)  NULL     COMMENT '公众号 AppID（测试号或正式服务号）',
    app_secret_enc VARCHAR(255) NULL     COMMENT 'AppSecret 密文，格式 v1:<Base64>；明文不落库',
    token_enc      VARCHAR(255) NULL     COMMENT '服务器配置 Token 密文',
    aes_key_enc    VARCHAR(255) NULL     COMMENT 'EncodingAESKey 密文；明文模式可为空',
    encrypt_mode   VARCHAR(8)   NOT NULL DEFAULT 'plain' COMMENT 'plain 明文模式（测试号只支持明文）/ safe 安全模式（正式服务号必须用）',
    template_ids   JSON         NULL     COMMENT '模板消息：{"模板编码": "微信模板 ID"}，M1-5 第三批使用',
    create_user    BIGINT       NULL,
    create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user    BIGINT       NULL,
    update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '微信公众号参数：后台「微信配置」维护，保存后立即生效';

INSERT INTO wechat_config (id) VALUES (1);

INSERT INTO sys_menu (id, parent_id, type, name, icon, route_name, sort, visible, status) VALUES
    (56, 5, 'menu', '微信配置', NULL, 'WechatConfig', 60, 1, 'enabled');

INSERT INTO sys_permission (id, code, name, sort, remark) VALUES
    (551, 'wechat:config', '查看与修改微信公众号参数', 10, '含 AppSecret、Token 等密钥；默认只授予超级管理员');

INSERT INTO sys_menu_permission (menu_id, permission_id) VALUES (56, 551);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 56);
INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 551);
