-- =====================================================================
-- V3：系统管理下新增「服务监控」页面（admin 路由 ServerMonitor，后端 system.controller.MonitorController）。
-- 查看服务器 CPU、内存、磁盘，后端进程运行状况，MySQL、Redis 与邮件服务的状态。
-- 按 db/migration/README.md 的约定，新增的菜单与权限同时授予内置角色 super_admin（id = 1）。
-- =====================================================================

INSERT INTO sys_menu (id, parent_id, type, name, icon, route_name, sort, visible, status) VALUES
    (55, 5, 'menu', '服务监控', NULL, 'ServerMonitor', 50, 1, 'enabled');

INSERT INTO sys_permission (id, code, name, sort, remark) VALUES
    (541, 'monitor:view', '查看服务监控', 10, '服务器 CPU、内存、磁盘，后端运行状况，数据库与 Redis 连接；不含任何会员数据');

INSERT INTO sys_menu_permission (menu_id, permission_id) VALUES (55, 541);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 55);
INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 541);
