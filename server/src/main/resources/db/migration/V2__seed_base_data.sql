-- =====================================================================
-- 一期预置数据：内置角色、后台菜单与操作权限、默认分类、站点设置骨架
-- 说明见 docs/database.md 第 6 节。
--
-- 不在这里预置：
--   * 后台账号：首个超级管理员由后端启动时按环境变量创建（M1 实现），仓库里不出现任何密码或哈希
--   * 敏感词：上线前由管理员录入真实词表
--   * 任何演示数据（PHASE1_REQUIREMENTS.md 3.7 节）
--
-- 以后新增菜单或权限时，在新的迁移脚本里登记，并同时授予 super_admin（它是内置角色，后台不能改它的权限）。
-- =====================================================================

-- ---------------------------------------------------------------------
-- 内置角色
-- ---------------------------------------------------------------------
INSERT INTO sys_role (id, code, name, remark, builtin, status, sort) VALUES
    (1, 'super_admin', '超级管理员', '内置角色，拥有全部菜单与权限，不可删除、不可修改权限', 1, 'enabled', 0);

-- ---------------------------------------------------------------------
-- 后台菜单（route_name 对应 admin/src/router 中的路由 name）
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, type, name, icon, route_name, sort, visible, status) VALUES
    (1,  0, 'dir',  '会员管理',       'User',         NULL,               10, 1, 'enabled'),
    (11, 1, 'menu', '会员审核',       NULL,           'MemberList',       10, 1, 'enabled'),

    (2,  0, 'dir',  '内容管理',       'Document',     NULL,               20, 1, 'enabled'),
    (21, 2, 'menu', '文章与富文本',   NULL,           'ArticleList',      10, 1, 'enabled'),
    (22, 2, 'menu', '照片墙管理',     NULL,           'PhotoList',        20, 1, 'enabled'),
    (23, 2, 'menu', '活动管理',       NULL,           'EventList',        30, 1, 'enabled'),
    (24, 2, 'menu', '分类管理',       NULL,           'CategoryList',     40, 1, 'enabled'),

    (3,  0, 'dir',  '互动治理',       'ChatDotRound', NULL,               30, 1, 'enabled'),
    (31, 3, 'menu', '留言与评论管理', NULL,           'ModerationCenter', 10, 1, 'enabled'),

    (4,  0, 'dir',  '通知与站点',     'Bell',         NULL,               40, 1, 'enabled'),
    (41, 4, 'menu', '系统与审核通知', NULL,           'NoticeList',       10, 1, 'enabled'),
    (42, 4, 'menu', '站点设置',       NULL,           'SiteSetting',      20, 1, 'enabled'),

    (5,  0, 'dir',  '系统管理',       'Setting',      NULL,               90, 1, 'enabled'),
    (51, 5, 'menu', '后台账号',       NULL,           'SysUserList',      10, 1, 'enabled'),
    (52, 5, 'menu', '角色管理',       NULL,           'RoleList',         20, 1, 'enabled'),
    (53, 5, 'menu', '菜单管理',       NULL,           'MenuList',         30, 1, 'enabled'),
    (54, 5, 'menu', '操作日志',       NULL,           'OperationLog',     40, 1, 'enabled');

-- ---------------------------------------------------------------------
-- 操作权限
-- 约定：每个页面有一个 <模块>:view，供后端列表与详情接口校验；
--       后台勾选菜单时自动勾选它的 :view，勾选任一操作时自动勾选其所属菜单。
-- ---------------------------------------------------------------------
INSERT INTO sys_permission (id, code, name, sort, remark) VALUES
    (101, 'member:view',             '查看会员',             10, '会员列表与详情，含手机号、学号等个人信息'),
    (102, 'member:audit',            '审核认证申请',         20, '通过 / 驳回；同时接收「新的认证申请」通知'),
    (103, 'member:disable',          '停用 / 恢复会员',      30, NULL),
    (104, 'member:reset-password',   '重置会员密码',         40, '生成临时密码，72 小时有效'),
    (105, 'member:rebind-wechat',    '换绑会员微信',         50, NULL),

    (201, 'article:view',            '查看文章',             10, NULL),
    (202, 'article:edit',            '新建 / 编辑文章',      20, NULL),
    (203, 'article:publish',         '上架 / 下架 / 置顶文章', 30, NULL),

    (211, 'photo:view',              '查看照片',             10, NULL),
    (212, 'photo:edit',              '上传 / 编辑照片',      20, NULL),
    (213, 'photo:publish',           '上架 / 下架照片',      30, NULL),

    (221, 'event:view',              '查看活动',             10, NULL),
    (222, 'event:edit',              '新建 / 编辑活动',      20, NULL),
    (223, 'event:publish',           '发布 / 截止 / 下架活动', 30, NULL),
    (224, 'event:registration',      '查看报名名单与签到',   40, '名单含报名人姓名和手机号'),
    (225, 'event:export',            '导出报名名单',         50, '每次导出记入操作日志'),
    (226, 'banner:manage',           '首页轮播配置',         60, NULL),

    (231, 'category:view',           '查看分类',             10, NULL),
    (232, 'category:manage',         '维护分类',             20, NULL),

    (301, 'comment:view',            '查看留言与评论',       10, NULL),
    (302, 'comment:moderate',        '复核 / 下架 / 恢复',   20, NULL),
    (303, 'sensitive-word:manage',   '维护敏感词',           30, NULL),

    (401, 'notice:view',             '查看通知',             10, NULL),
    (402, 'notice:publish',          '发布全站公告',         20, NULL),

    (411, 'site:view',               '查看站点设置',         10, NULL),
    (412, 'site:setting',            '修改站点设置与品牌页', 20, NULL),

    (501, 'sys-user:view',           '查看后台账号',         10, NULL),
    (502, 'sys-user:edit',           '新建 / 编辑后台账号',  20, NULL),
    (503, 'sys-user:disable',        '停用 / 启用后台账号',  30, NULL),
    (504, 'sys-user:reset-password', '重置后台账号密码',     40, NULL),
    (505, 'role:assign',             '给后台账号分配角色',   50, NULL),

    (511, 'role:view',               '查看角色',             10, NULL),
    (512, 'role:edit',               '新建 / 编辑 / 删除角色并配置菜单与权限', 20, NULL),

    (521, 'menu:view',               '查看菜单',             10, NULL),
    (522, 'menu:edit',               '调整菜单名称、排序、分组与显示', 20, NULL),

    (531, 'operation-log:view',      '查看操作日志',         10, NULL);

-- 操作挂在哪些菜单下（多对多：首页轮播配置同时出现在「活动管理」和「站点设置」）
INSERT INTO sys_menu_permission (menu_id, permission_id) VALUES
    (11, 101), (11, 102), (11, 103), (11, 104), (11, 105),
    (21, 201), (21, 202), (21, 203),
    (22, 211), (22, 212), (22, 213),
    (23, 221), (23, 222), (23, 223), (23, 224), (23, 225), (23, 226),
    (24, 231), (24, 232),
    (31, 301), (31, 302), (31, 303),
    (41, 401), (41, 402),
    (42, 411), (42, 412), (42, 226),
    (51, 501), (51, 502), (51, 503), (51, 504), (51, 505),
    (52, 511), (52, 512),
    (53, 521), (53, 522),
    (54, 531);

-- 超级管理员拥有全部菜单与权限
INSERT INTO sys_role_menu (role_id, menu_id) SELECT 1, id FROM sys_menu;
INSERT INTO sys_role_permission (role_id, permission_id) SELECT 1, id FROM sys_permission;

-- ---------------------------------------------------------------------
-- 默认分类（取自原型，管理员可在「分类管理」中修改）
-- ---------------------------------------------------------------------
INSERT INTO category (scope, name, sort) VALUES
    ('article',   '会务公告', 10),
    ('article',   '活动纪实', 20),
    ('article',   '校友专访', 30),
    ('photo',     '返校聚会', 10),
    ('photo',     '行业沙龙', 20),
    ('photo',     '校园记忆', 30),
    ('photo',     '文体活动', 40),
    ('event',     '返校聚会', 10),
    ('event',     '行业沙龙', 20),
    ('event',     '城市茶话', 30),
    ('event',     '文体活动', 40),
    ('guestbook', '校友问候', 10),
    ('guestbook', '活动建议', 20),
    ('guestbook', '资源对接', 30),
    ('guestbook', '校园回忆', 40);

-- ---------------------------------------------------------------------
-- 站点设置骨架（真实内容上线前由管理员录入）
-- ---------------------------------------------------------------------
INSERT INTO site_setting (setting_key, setting_value, remark) VALUES
    ('site.profile',
     '{"siteName": "SGAA 校友会", "slogan": "", "intro": "", "secretaryEmail": "", "wechatQrFileId": null, "reviewEtaText": "一般在 1–2 个工作日内完成审核", "showStats": true}',
     '站点基本信息；siteName 须与备案的网站名称一致'),
    ('home.banner',
     '{"enabled": true, "style": "ticker", "autoplaySeconds": 4, "headlinePrefix": "校友活动快讯"}',
     '首页轮播：style 为 ticker 滚动消息条或 banner 大图'),
    ('brand.about',
     '{"mission": "", "orgStructure": [], "milestones": []}',
     '关于我们：orgStructure 为 [{name, desc}]，milestones 为 [{year, text}]'),
    ('brand.join',
     '{"conditions": [], "steps": [], "benefits": []}',
     '加入我们'),
    ('brand.contact',
     '{"chapters": []}',
     '联系我们：chapters 为 [{name, contact}]'),
    ('privacy.policy',
     '{"version": null, "effectiveDate": null, "contentHtml": ""}',
     '隐私政策；修改正文时递增 version，会员同意的版本记在 member.privacy_version'),
    ('site.icp',
     '{"icpNumber": "", "icpLink": "https://beian.miit.gov.cn/"}',
     '页脚备案号，链接到工信部备案官网');
