-- 仅供本机 Compose 在 Flyway 建表后手动导入。全部为虚构数据，不创建账号。
USE sgaa_dev;
SET NAMES utf8mb4;
START TRANSACTION;

INSERT INTO article (title, category_id, summary, author_name, content_html, status, published_at)
SELECT '【演示】云杉校园的第一场读书会', c.id, '三本书与一段校园记忆。', '演示编辑部',
       '<p>周六下午，大家在云杉书屋分享了各自的第一本藏书。</p>', 'published', NOW()
FROM category c
LEFT JOIN article existing ON existing.title = '【演示】云杉校园的第一场读书会'
WHERE c.scope = 'article' AND c.name = '活动纪实' AND existing.id IS NULL;

INSERT INTO event (title, category_id, location, start_time, end_time, reg_deadline,
                   capacity, status, show_in_banner, published_at)
SELECT '【演示】云杉校园漫步', c.id, '虚构校区 · 云杉书屋',
       NOW() + INTERVAL 7 DAY, NOW() + INTERVAL 7 DAY + INTERVAL 2 HOUR,
       NOW() + INTERVAL 6 DAY, 20, 'published', 1, NOW()
FROM category c
LEFT JOIN event existing ON existing.title = '【演示】云杉校园漫步'
WHERE c.scope = 'event' AND c.name = '返校聚会' AND existing.id IS NULL;

INSERT INTO notification (type, audience, title, content)
SELECT 'announcement', 'all', '【演示】欢迎来到云杉校园', '本机演示活动仅供测试，请勿填写真实个人信息。'
FROM notification WHERE title = '【演示】欢迎来到云杉校园' HAVING COUNT(*) = 0;

COMMIT;
