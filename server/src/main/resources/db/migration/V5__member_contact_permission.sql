-- 会员列表与详情默认脱敏，普通查看与审核角色不自动获得明文访问权。
UPDATE sys_permission SET remark = '会员列表与详情，联系方式与学号脱敏' WHERE code = 'member:view';

INSERT INTO sys_permission (id, code, name, sort, remark)
VALUES (106, 'member:view-contact', '查看完整联系方式与学号', 60, '逐人查看手机号、邮箱和学号，每次查看记操作日志');

INSERT INTO sys_menu_permission (menu_id, permission_id) VALUES (11, 106);
INSERT INTO sys_role_permission (role_id, permission_id) VALUES (1, 106);
