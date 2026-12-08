-- =====================================================================
-- SGAA 校友会网站 · 一期表结构（31 张表）
-- 设计说明见 docs/database.md。本脚本执行过后不得修改，表结构变更请新增 V<n>__*.sql。
--
-- 约定：
--   * InnoDB + utf8mb4，时间一律 DATETIME（北京时间），主键 BIGINT 自增
--   * 不建物理外键，关联完整性由应用层保证，关联列都建索引
--   * 公共字段 create_user / create_time / update_user / update_time：
--     create_user、update_user 只存后台账号 sys_user.id；会员在前台的操作为空，由业务字段 member_id 记录
--   * 纯关联表只留 create_user、create_time；日志类表只留 create_time（有操作人的加 create_user）
--   * 状态字段存英文短字符串，取值见各列注释
--   * 排序规则默认 utf8mb4_0900_ai_ci（不区分大小写）；外部系统标识与文件路径用 utf8mb4_bin（区分大小写）：
--     openid、unionid、令牌哈希与令牌链、微信事件去重键与场景值、文件存储路径
--   * 图片一律引用 upload_file.id，不存完整网址；富文本中的图片存为 sgaa-file:<存储路径>
-- =====================================================================

-- ---------------------------------------------------------------------
-- 一、会员与账号
-- ---------------------------------------------------------------------

CREATE TABLE member (
    id                       BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
    username                 VARCHAR(32)   NOT NULL COMMENT '登录名，唯一',
    nickname                 VARCHAR(32)   NOT NULL COMMENT '前台显示名，默认取姓名；显示为「昵称 · 2016 届」',
    avatar_file_id           BIGINT        NULL     COMMENT '头像，upload_file.id',
    real_name                VARCHAR(20)   NOT NULL COMMENT '真实姓名，2–20 字；后台与报名名单显示',
    grad_year                SMALLINT      NOT NULL COMMENT '毕业年份，1950 至当年 + 4',
    major                    VARCHAR(64)   NOT NULL COMMENT '院系专业',
    student_no               VARCHAR(20)   NULL     COMMENT '学号，选填，1–20 位字母或数字',
    phone                    VARCHAR(11)   NULL     COMMENT '手机号，选填，仅作联系方式，不验证；与邮箱至少填一个',
    email                    VARCHAR(128)  NULL     COMMENT '邮箱，选填',
    email_verified_at        DATETIME      NULL     COMMENT '邮箱验证通过时间；验证过的邮箱可用于登录和接收验证码',
    email_verified_key       VARCHAR(128)  GENERATED ALWAYS AS (IF(email_verified_at IS NULL, NULL, email)) STORED
                                                    COMMENT '生成列：已验证时等于 email，用于保证已验证邮箱唯一；应用不得写入',
    recommender              VARCHAR(20)   NULL     COMMENT '推荐人，选填',
    apply_note               VARCHAR(500)  NULL     COMMENT '申请备注',
    bio                      VARCHAR(500)  NULL     COMMENT '个人简介',
    password_hash            VARCHAR(100)  NOT NULL COMMENT 'BCrypt 密码哈希',
    must_change_password     TINYINT(1)    NOT NULL DEFAULT 0 COMMENT '1=当前为临时密码，登录后必须修改',
    temp_password_expires_at DATETIME      NULL     COMMENT '临时密码过期时间（重置后 72 小时）',
    status                   VARCHAR(16)   NOT NULL DEFAULT 'pending' COMMENT 'pending 待审核 / approved 已认证 / rejected 已驳回 / disabled 已停用',
    reject_reason            VARCHAR(255)  NULL     COMMENT '最近一次驳回原因',
    submitted_at             DATETIME      NOT NULL COMMENT '最近一次提交（含重新提交）认证申请的时间',
    approved_at              DATETIME      NULL     COMMENT '认证通过时间',
    privacy_version          VARCHAR(32)   NULL     COMMENT '同意的隐私政策版本，对应 site_setting privacy.policy',
    privacy_agreed_at        DATETIME      NULL     COMMENT '同意隐私政策的时间',
    last_login_time          DATETIME      NULL     COMMENT '最近登录时间',
    create_user              BIGINT        NULL,
    create_time              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user              BIGINT        NULL,
    update_time              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_username (username),
    UNIQUE KEY uk_member_email_verified (email_verified_key),
    KEY idx_member_status_submitted (status, submitted_at),
    KEY idx_member_real_name (real_name),
    KEY idx_member_grad_year (grad_year),
    KEY idx_member_phone (phone),
    KEY idx_member_email (email)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '会员';

CREATE TABLE member_wechat (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    member_id       BIGINT       NOT NULL COMMENT 'member.id，一个会员只绑一个微信',
    openid          VARCHAR(64)  COLLATE utf8mb4_bin NOT NULL COMMENT '服务号 openid，一个微信只绑一个会员',
    unionid         VARCHAR(64)  COLLATE utf8mb4_bin NULL     COMMENT '开放平台 unionid，二期 App 打通身份用',
    subscribed      TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否关注服务号；未关注不推送模板消息',
    subscribed_at   DATETIME     NULL     COMMENT '最近关注时间',
    unsubscribed_at DATETIME     NULL     COMMENT '最近取消关注时间；取消关注只做标记，绑定保留',
    bound_at        DATETIME     NOT NULL COMMENT '绑定时间（换绑后为新的绑定时间）',
    create_user     BIGINT       NULL,
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user     BIGINT       NULL,
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_member_wechat_member (member_id),
    UNIQUE KEY uk_member_wechat_openid (openid),
    KEY idx_member_wechat_unionid (unionid)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '会员微信绑定';

CREATE TABLE member_audit_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    member_id   BIGINT       NOT NULL,
    action      VARCHAR(32)  NOT NULL COMMENT 'submit / resubmit / approve / reject / disable / restore / reset_password / rebind_wechat',
    from_status VARCHAR(16)  NULL,
    to_status   VARCHAR(16)  NULL,
    reason      VARCHAR(255) NULL     COMMENT '驳回、停用等原因',
    snapshot    JSON         NULL     COMMENT '提交时的申请内容快照，重新提交后仍可查看上一版',
    create_user BIGINT       NULL     COMMENT '后台操作人；会员自己提交时为空',
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_member_audit_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '会员审核与状态变更记录';

-- ---------------------------------------------------------------------
-- 二、后台账号与权限
-- ---------------------------------------------------------------------

CREATE TABLE sys_user (
    id                       BIGINT       NOT NULL AUTO_INCREMENT,
    username                 VARCHAR(32)  NOT NULL COMMENT '后台登录名',
    password_hash            VARCHAR(100) NOT NULL COMMENT 'BCrypt',
    real_name                VARCHAR(20)  NOT NULL,
    phone                    VARCHAR(11)  NULL,
    member_id                BIGINT       NULL     COMMENT '关联的会员账号：前台显示「管理员 / 运营」标记、以该会员身份发言、复用其微信绑定接收推送',
    status                   VARCHAR(16)  NOT NULL DEFAULT 'enabled' COMMENT 'enabled / disabled',
    must_change_password     TINYINT(1)   NOT NULL DEFAULT 0,
    temp_password_expires_at DATETIME     NULL,
    last_login_time          DATETIME     NULL,
    last_login_ip            VARCHAR(45)  NULL,
    create_user              BIGINT       NULL,
    create_time              DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user              BIGINT       NULL,
    update_time              DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_user_username (username),
    UNIQUE KEY uk_sys_user_member (member_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台账号';

CREATE TABLE sys_role (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(32)  NOT NULL COMMENT '角色编码，如 super_admin',
    name        VARCHAR(32)  NOT NULL,
    remark      VARCHAR(255) NULL,
    builtin     TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '1=内置角色：不可删除，菜单与权限不可修改（防锁死）',
    status      VARCHAR(16)  NOT NULL DEFAULT 'enabled' COMMENT 'enabled / disabled；停用后该角色的权限立即不算',
    sort        INT          NOT NULL DEFAULT 0,
    create_user BIGINT       NULL,
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT       NULL,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_role_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台角色';

CREATE TABLE sys_menu (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    parent_id   BIGINT       NOT NULL DEFAULT 0 COMMENT '上级菜单，顶层为 0',
    type        VARCHAR(8)   NOT NULL COMMENT 'dir 目录（仅分组）/ menu 页面',
    name        VARCHAR(32)  NOT NULL COMMENT '显示名称',
    icon        VARCHAR(64)  NULL     COMMENT 'Element Plus 图标名',
    route_name  VARCHAR(64)  NULL     COMMENT '对应 admin 前端路由 name；目录为空',
    sort        INT          NOT NULL DEFAULT 0,
    visible     TINYINT(1)   NOT NULL DEFAULT 1 COMMENT '是否显示在侧边栏（如编辑页可进入但不显示）',
    status      VARCHAR(16)  NOT NULL DEFAULT 'enabled' COMMENT 'enabled / disabled',
    remark      VARCHAR(255) NULL,
    create_user BIGINT       NULL,
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT       NULL,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_menu_route (route_name),
    KEY idx_sys_menu_parent (parent_id, sort)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台菜单：决定能看到哪些页面';

CREATE TABLE sys_permission (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    code        VARCHAR(64)  NOT NULL COMMENT '权限编码，如 member:disable；前端控制按钮、后端 @PreAuthorize 都用它',
    name        VARCHAR(64)  NOT NULL,
    sort        INT          NOT NULL DEFAULT 0,
    remark      VARCHAR(255) NULL     COMMENT '告诉管理员勾上这一项意味着什么',
    create_user BIGINT       NULL,
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT       NULL,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sys_permission_code (code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台操作权限：决定页面里能做什么。由开发随代码在迁移脚本中登记';

CREATE TABLE sys_menu_permission (
    menu_id       BIGINT   NOT NULL,
    permission_id BIGINT   NOT NULL,
    create_user   BIGINT   NULL,
    create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (menu_id, permission_id),
    KEY idx_sys_menu_permission_perm (permission_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '操作挂在哪些菜单下（多对多，勾选权限时显示成树）';

CREATE TABLE sys_role_menu (
    role_id     BIGINT   NOT NULL,
    menu_id     BIGINT   NOT NULL,
    create_user BIGINT   NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id, menu_id),
    KEY idx_sys_role_menu_menu (menu_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色可见的菜单';

CREATE TABLE sys_role_permission (
    role_id       BIGINT   NOT NULL,
    permission_id BIGINT   NOT NULL,
    create_user   BIGINT   NULL,
    create_time   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (role_id, permission_id),
    KEY idx_sys_role_permission_perm (permission_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '角色拥有的操作权限';

CREATE TABLE sys_user_role (
    user_id     BIGINT   NOT NULL,
    role_id     BIGINT   NOT NULL,
    create_user BIGINT   NULL COMMENT '授予人',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (user_id, role_id),
    KEY idx_sys_user_role_role (role_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台账号的角色';

-- ---------------------------------------------------------------------
-- 三、登录
-- ---------------------------------------------------------------------

CREATE TABLE refresh_token (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    subject_type  VARCHAR(8)   NOT NULL COMMENT 'member 前台会员 / admin 后台账号',
    subject_id    BIGINT       NOT NULL COMMENT 'member.id 或 sys_user.id',
    token_hash    CHAR(64)     COLLATE utf8mb4_bin NOT NULL COMMENT 'refresh token 的 SHA-256（十六进制），不存原文',
    family_id     CHAR(36)     COLLATE utf8mb4_bin NOT NULL COMMENT '令牌链：同一次登录轮换产生的令牌共用；旧令牌被重复使用时整条作废',
    expires_at    DATETIME     NOT NULL,
    used_at       DATETIME     NULL     COMMENT '已被轮换（换出了新令牌）的时间',
    revoked_at    DATETIME     NULL     COMMENT '作废时间',
    revoke_reason VARCHAR(32)  NULL     COMMENT 'logout / reuse_detected / password_changed / disabled / role_changed / password_reset',
    ip            VARCHAR(45)  NULL,
    user_agent    VARCHAR(255) NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_refresh_token_hash (token_hash),
    KEY idx_refresh_token_subject (subject_type, subject_id),
    KEY idx_refresh_token_family (family_id),
    KEY idx_refresh_token_expires (expires_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = 'refresh token（前台与后台共用）';

-- ---------------------------------------------------------------------
-- 四、分类与文件
-- ---------------------------------------------------------------------

CREATE TABLE category (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    scope       VARCHAR(16) NOT NULL COMMENT 'article / photo / event / guestbook',
    name        VARCHAR(32) NOT NULL,
    sort        INT         NOT NULL DEFAULT 0 COMMENT '筛选栏顺序',
    status      VARCHAR(16) NOT NULL DEFAULT 'enabled' COMMENT 'enabled / disabled；停用后不能再选，已有内容保留',
    create_user BIGINT      NULL,
    create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT      NULL,
    update_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_category_scope_name (scope, name),
    KEY idx_category_scope_sort (scope, status, sort)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '分类（文章、照片、活动分类与留言板主题标签）';

CREATE TABLE upload_file (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    storage_type  VARCHAR(8)   NOT NULL COMMENT 'local 开发期本地 / cos 正式环境',
    path          VARCHAR(255) COLLATE utf8mb4_bin NOT NULL COMMENT '存储路径，如 photos/2026/12/abc.jpg，不含域名；访问地址由后端按配置拼接',
    thumb_path    VARCHAR(255) COLLATE utf8mb4_bin NULL     COMMENT '缩略图存储路径',
    original_name VARCHAR(255) NULL,
    mime_type     VARCHAR(64)  NOT NULL,
    size_bytes    BIGINT       NOT NULL,
    width         INT          NULL,
    height        INT          NULL,
    biz_type      VARCHAR(32)  NOT NULL COMMENT 'article_cover / article_content / photo / event_cover / avatar / site',
    member_id     BIGINT       NULL     COMMENT '会员上传（头像）时记录是谁；后台上传用 create_user',
    create_user   BIGINT       NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user   BIGINT       NULL,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_upload_file_path (path),
    KEY idx_upload_file_biz (biz_type, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '上传文件登记';

-- ---------------------------------------------------------------------
-- 五、文章与照片
-- ---------------------------------------------------------------------

CREATE TABLE article (
    id             BIGINT       NOT NULL AUTO_INCREMENT,
    type           VARCHAR(16)  NOT NULL DEFAULT 'rich' COMMENT 'rich 站内富文本 / wechat 公众号文章链接',
    title          VARCHAR(100) NOT NULL,
    summary        VARCHAR(300) NULL,
    category_id    BIGINT       NULL,
    cover_file_id  BIGINT       NULL     COMMENT 'upload_file.id',
    author_name    VARCHAR(32)  NULL     COMMENT '前台显示的作者，可编辑（如「秘书处」）；发布账号见 create_user',
    wechat_url     VARCHAR(500) NULL     COMMENT '仅 wechat 类型，必须以 https://mp.weixin.qq.com/ 开头',
    content_html   MEDIUMTEXT   NULL     COMMENT '仅 rich 类型；保存前白名单清洗，图片地址存为 sgaa-file:<路径>',
    read_minutes   SMALLINT     NULL     COMMENT '阅读时长（分钟），保存时按字数估算',
    pinned         TINYINT(1)   NOT NULL DEFAULT 0,
    status         VARCHAR(16)  NOT NULL DEFAULT 'unpublished' COMMENT 'published / unpublished',
    published_at   DATETIME     NULL     COMMENT '首次发布时间，上一篇 / 下一篇按它排序；为空表示从未发布',
    view_count     INT          NOT NULL DEFAULT 0,
    like_count     INT          NOT NULL DEFAULT 0,
    favorite_count INT          NOT NULL DEFAULT 0,
    comment_count  INT          NOT NULL DEFAULT 0 COMMENT '只统计公开评论',
    create_user    BIGINT       NULL,
    create_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user    BIGINT       NULL,
    update_time    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_article_list (status, pinned, published_at),
    KEY idx_article_category (category_id, status, published_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '文章';

CREATE TABLE article_like (
    article_id  BIGINT   NOT NULL,
    member_id   BIGINT   NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (article_id, member_id),
    KEY idx_article_like_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '文章点赞';

CREATE TABLE article_favorite (
    article_id  BIGINT   NOT NULL,
    member_id   BIGINT   NOT NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (article_id, member_id),
    KEY idx_article_favorite_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '文章收藏';

CREATE TABLE photo (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    title       VARCHAR(100) NOT NULL,
    category_id BIGINT       NULL,
    file_id     BIGINT       NOT NULL COMMENT 'upload_file.id；版式（普通 / 竖图 / 横图）由宽高推算',
    taken_date  DATE         NULL     COMMENT '拍摄日期',
    location    VARCHAR(100) NULL,
    description VARCHAR(500) NULL,
    status      VARCHAR(16)  NOT NULL DEFAULT 'unpublished' COMMENT 'published / unpublished',
    sort        INT          NOT NULL DEFAULT 0,
    create_user BIGINT       NULL,
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT       NULL,
    update_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_photo_list (status, category_id, sort)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '照片墙（纯展示，无评论）';

-- ---------------------------------------------------------------------
-- 六、活动
-- ---------------------------------------------------------------------

CREATE TABLE event (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    title            VARCHAR(100) NOT NULL,
    category_id      BIGINT       NULL,
    cover_file_id    BIGINT       NULL,
    summary          VARCHAR(300) NULL,
    content_html     MEDIUMTEXT   NULL,
    location         VARCHAR(200) NULL,
    start_time       DATETIME     NOT NULL,
    end_time         DATETIME     NOT NULL,
    reg_deadline     DATETIME     NOT NULL COMMENT '报名截止时间',
    capacity         INT          NOT NULL DEFAULT 0 COMMENT '名额，0 表示不限',
    registered_count INT          NOT NULL DEFAULT 0 COMMENT '有效报名人数之和（按 attendees 累加），用条件更新扣减防超员',
    status           VARCHAR(16)  NOT NULL DEFAULT 'unpublished' COMMENT 'published / closed 管理员手动截止报名 / unpublished',
    show_in_banner   TINYINT(1)   NOT NULL DEFAULT 0 COMMENT '是否上首页轮播（仅「报名中」时展示）',
    banner_notice    VARCHAR(100) NULL     COMMENT '轮播文案',
    published_at     DATETIME     NULL,
    create_user      BIGINT       NULL,
    create_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user      BIGINT       NULL,
    update_time      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_event_list (status, start_time),
    KEY idx_event_category (category_id, status, start_time),
    KEY idx_event_banner (show_in_banner, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '活动；报名中 / 名额已满 / 报名已截止 / 已结束 按时间与人数实时计算';

CREATE TABLE event_registration (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    event_id      BIGINT       NOT NULL,
    member_id     BIGINT       NOT NULL,
    name          VARCHAR(20)  NOT NULL COMMENT '报名人姓名',
    phone         VARCHAR(11)  NOT NULL COMMENT '11 位中国大陆手机号，报名时必填',
    attendees     TINYINT      NOT NULL DEFAULT 1 COMMENT '报名人数 1–5',
    remark        VARCHAR(200) NULL,
    status        VARCHAR(16)  NOT NULL DEFAULT 'confirmed' COMMENT 'confirmed / cancelled；取消后重新报名复用本行',
    cancelled_at  DATETIME     NULL,
    checked_in    TINYINT(1)   NOT NULL DEFAULT 0,
    checked_in_at DATETIME     NULL     COMMENT '签到操作人见 update_user',
    create_user   BIGINT       NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user   BIGINT       NULL,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_event_registration (event_id, member_id),
    KEY idx_event_registration_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '活动报名';

CREATE TABLE event_photo (
    event_id    BIGINT   NOT NULL,
    photo_id    BIGINT   NOT NULL,
    sort        INT      NOT NULL DEFAULT 0,
    create_user BIGINT   NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (event_id, photo_id),
    KEY idx_event_photo_photo (photo_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '活动回顾关联的照片';

CREATE TABLE event_article (
    event_id    BIGINT   NOT NULL,
    article_id  BIGINT   NOT NULL,
    sort        INT      NOT NULL DEFAULT 0,
    create_user BIGINT   NULL,
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (event_id, article_id),
    KEY idx_event_article_article (article_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '活动回顾关联的文章';

-- ---------------------------------------------------------------------
-- 七、互动与治理
-- ---------------------------------------------------------------------

CREATE TABLE guestbook_post (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    member_id     BIGINT       NOT NULL COMMENT '作者；后台人员以关联的会员账号发言',
    category_id   BIGINT       NULL     COMMENT '主题标签，category.scope = guestbook',
    content       VARCHAR(500) NOT NULL COMMENT '纯文本，输出时转义',
    status        VARCHAR(16)  NOT NULL DEFAULT 'approved' COMMENT 'approved 公开 / hidden 下架（先发后审）',
    review_status VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending 待复核 / reviewed 已复核',
    reviewed_at   DATETIME     NULL     COMMENT '复核人见 update_user',
    hide_reason   VARCHAR(255) NULL     COMMENT '下架原因，选填，随下架通知发给作者',
    comment_count INT          NOT NULL DEFAULT 0 COMMENT '只统计公开评论',
    create_user   BIGINT       NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user   BIGINT       NULL,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_guestbook_post_list (status, create_time),
    KEY idx_guestbook_post_review (review_status, create_time),
    KEY idx_guestbook_post_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '留言板主留言';

CREATE TABLE comment (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    target_type   VARCHAR(16)  NOT NULL COMMENT 'article / guestbook_post',
    target_id     BIGINT       NOT NULL COMMENT 'article.id 或 guestbook_post.id',
    member_id     BIGINT       NOT NULL,
    content       VARCHAR(500) NOT NULL COMMENT '纯文本，单层评论',
    status        VARCHAR(16)  NOT NULL DEFAULT 'approved' COMMENT 'approved / hidden',
    review_status VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending / reviewed',
    reviewed_at   DATETIME     NULL,
    hide_reason   VARCHAR(255) NULL,
    create_user   BIGINT       NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user   BIGINT       NULL,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_comment_target (target_type, target_id, status, create_time),
    KEY idx_comment_review (review_status, create_time),
    KEY idx_comment_member (member_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '评论（文章评论与留言评论合表）';

CREATE TABLE sensitive_word (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    word        VARCHAR(50) NOT NULL COMMENT '保存前转小写并去掉空格',
    create_user BIGINT      NULL,
    create_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user BIGINT      NULL,
    update_time DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_sensitive_word (word)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '敏感词';

CREATE TABLE sys_operation_log (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    user_id     BIGINT       NOT NULL COMMENT 'sys_user.id',
    module      VARCHAR(32)  NOT NULL COMMENT '如 member / event / comment / role',
    action      VARCHAR(64)  NOT NULL COMMENT '如 export_registrations / hide / restore / reset_password / assign_role',
    target_type VARCHAR(32)  NULL,
    target_id   BIGINT       NULL,
    detail      JSON         NULL     COMMENT '改了什么',
    ip          VARCHAR(45)  NULL,
    user_agent  VARCHAR(255) NULL,
    create_time DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_sys_operation_log_user (user_id, create_time),
    KEY idx_sys_operation_log_target (target_type, target_id),
    KEY idx_sys_operation_log_time (create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '后台操作日志';

-- ---------------------------------------------------------------------
-- 八、通知
-- ---------------------------------------------------------------------

CREATE TABLE notification (
    id                  BIGINT        NOT NULL AUTO_INCREMENT,
    type                VARCHAR(64)   NOT NULL COMMENT '事件编码，如 member.approved / event.registered / content.hidden / password.reset / member.applied / announcement',
    audience            VARCHAR(8)    NOT NULL COMMENT 'all 全站公告 / member 某个会员 / admin 后台',
    target_member_id    BIGINT        NULL     COMMENT 'audience = member 时填写',
    required_permission VARCHAR(64)   NULL     COMMENT 'audience = admin 时填写，如 member:audit，发给拥有该权限的后台账号',
    title               VARCHAR(100)  NOT NULL,
    content             VARCHAR(2000) NOT NULL,
    link                VARCHAR(255)  NULL     COMMENT '点击后跳转的页面路径',
    biz_type            VARCHAR(32)   NULL     COMMENT '关联对象类型',
    biz_id              BIGINT        NULL,
    expires_at          DATETIME      NULL     COMMENT '含临时密码的通知：过期或会员改密后正文中的临时密码替换为「已失效」',
    create_user         BIGINT        NULL,
    create_time         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user         BIGINT        NULL,
    update_time         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notification_member (audience, target_member_id, create_time),
    KEY idx_notification_admin (audience, required_permission, create_time),
    KEY idx_notification_biz (biz_type, biz_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '站内通知';

CREATE TABLE notification_read (
    reader_type     VARCHAR(8) NOT NULL COMMENT 'member / admin；游客已读状态存在浏览器本地',
    reader_id       BIGINT     NOT NULL,
    notification_id BIGINT     NOT NULL,
    create_time     DATETIME   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (reader_type, reader_id, notification_id),
    KEY idx_notification_read_notification (notification_id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '通知已读记录';

CREATE TABLE notification_delivery (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    notification_id BIGINT       NULL     COMMENT '发送验证码邮件时为空',
    channel         VARCHAR(16)  NOT NULL COMMENT 'wechat_template / email',
    recipient_type  VARCHAR(8)   NOT NULL COMMENT 'member / admin',
    recipient_id    BIGINT       NULL,
    to_address      VARCHAR(128) NULL     COMMENT '实际发往的 openid 或邮箱',
    template_code   VARCHAR(64)  NOT NULL COMMENT '模板编码（不是微信模板 ID，ID 在配置中按环境映射）',
    status          VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending / sent / failed / skipped',
    skip_reason     VARCHAR(32)  NULL     COMMENT 'not_subscribed / no_wechat / email_unverified',
    error_code      VARCHAR(32)  NULL,
    error_msg       VARCHAR(500) NULL,
    retry_count     INT          NOT NULL DEFAULT 0,
    sent_at         DATETIME     NULL,
    create_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_notification_delivery_notification (notification_id),
    KEY idx_notification_delivery_status (status, create_time),
    KEY idx_notification_delivery_recipient (recipient_type, recipient_id, create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '外发记录（微信模板消息、邮件）；验证码本身不入库';

-- ---------------------------------------------------------------------
-- 九、微信与站点
-- ---------------------------------------------------------------------

CREATE TABLE wechat_event (
    id           BIGINT       NOT NULL AUTO_INCREMENT,
    dedupe_key   VARCHAR(128) COLLATE utf8mb4_bin NOT NULL COMMENT '普通消息用 MsgId；事件用 openid + CreateTime + 事件类型',
    openid       VARCHAR(64)  COLLATE utf8mb4_bin NOT NULL,
    msg_type     VARCHAR(16)  NOT NULL COMMENT 'event / text / ...',
    event_type   VARCHAR(32)  NULL     COMMENT 'subscribe / unsubscribe / SCAN / ...',
    event_key    VARCHAR(128) COLLATE utf8mb4_bin NULL     COMMENT '扫码场景值（subscribe 时带 qrscene_ 前缀）',
    raw_xml      TEXT         NOT NULL COMMENT '解密后的原始报文',
    status       VARCHAR(16)  NOT NULL DEFAULT 'received' COMMENT 'received / processed / failed',
    processed_at DATETIME     NULL,
    error_msg    VARCHAR(500) NULL,
    create_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_wechat_event_dedupe (dedupe_key),
    KEY idx_wechat_event_status (status, create_time),
    KEY idx_wechat_event_time (create_time)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '微信推送：先落库再返回，异步处理，保留 90 天';

CREATE TABLE site_setting (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    setting_key   VARCHAR(64)  NOT NULL COMMENT '如 site.profile / home.banner / brand.about / privacy.policy',
    setting_value JSON         NOT NULL,
    remark        VARCHAR(255) NULL,
    create_user   BIGINT       NULL,
    create_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_user   BIGINT       NULL,
    update_time   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_site_setting_key (setting_key)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci COMMENT = '站点设置与品牌页内容';
