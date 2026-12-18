# 第 06 步 · 照片墙

本单用于交付和验收「照片墙」，依据 2026-12-17 交接方案第 2.4 节。先读 [AGENTS.md](../../AGENTS.md) 和 [需求与设计](../spec/)，共享文件按第 0 节登记。

## 1. 范围

- **目标与范围**　提供照片列表和分类查询。前台支持双列瀑布流和灯箱滑动，后台支持上传、排序与上下架。
- **前置条件**　第 2、3、4 步。参阅[SPEC](../spec/SPEC.md) 4.2、4.12，[手机端版面](../spec/design/mobile/README.md)。
- **涉及模块**　server 照片与分类查询、web 照片墙、admin 照片管理。
- **边界**　不开放照片评论。

## 2. 验收标准与测试方式

| 编号 | 前置条件与操作 | 预期结果 | 自动化命令或手测步骤 | 实测结果与证据 |
| --- | --- | --- | --- | --- |
| 1 | 上传、分类、排序、下架（含 EXIF 方向矫正与脱敏） | 双列按分类和后台顺序展示，仅展示上架项；竖拍图自动回正并剥离敏感 EXIF/GPS；后台写接口受 `@PreAuthorize` 保护并记操作日志 | `mvn -B -ntp -f server/pom.xml test`（`ImageProcessorTest`、`PhotoRulesTest`、`PhotoServiceAndAdminTest`、`PhotoSecurityTest`、`AdminEndpointSecurityTest`）与无头浏览器实测 | **通过**：后端全量 362 个用例全绿；验证分类筛选、按 `sort ASC, id DESC` 排序、下架后前台立即可见性为 0、停用分类留存规则、只读/分离角色越权返回 403 且数据与日志无变更；JPEG/PNG/WebP EXIF 方向 3/6/8 自动矫正且 GPS/注释元数据完全剥离 |
| 2 | 滚动列表并左右滑动灯箱 | 图片懒加载，灯箱可切换和退出，无评论入口 | `web/`、`admin/` 各自 `npm run type-check` 与 `npm run build`；无头 Chrome 核对 360 / 390 / 768 / 1440 宽布局、懒加载属性、分类切换与灯箱切换退出 | **通过**：两端 type-check 与 build 均退出码 0；列表图片全部带 `loading="lazy"`，支持瀑布流/网格切换、毛玻璃标题 `.glass-caption` 与 24px 边缘防误触滑动灯箱；全页面与接口均无评论入口；四宽度 `scrollWidth <= innerWidth`（零横向溢出） |

## 3. 截图与交付

- 已跑通 `mvn -B -ntp -f server/pom.xml test`（362/362 通过），`web/` 与 `admin/` 各自 `npm run type-check` 和 `npm run build` 均退出码 `0`。
- 截图（均使用虚构演示数据，位于 `docs/plan/screenshots/`）：
  - 前台照片墙 360px 双列瀑布流：[06-web-photos-360.png](screenshots/06-web-photos-360.png)
  - 前台照片墙 390px 双列瀑布流：[06-web-photos-390.png](screenshots/06-web-photos-390.png)
  - 前台照片墙 768px 平板双列瀑布流：[06-web-photos-768.png](screenshots/06-web-photos-768.png)
  - 前台照片墙 1440px 桌面三列瀑布流：[06-web-photos-1440.png](screenshots/06-web-photos-1440.png)
  - 前台全屏灯箱 390px（第 1 张）：[06-web-lightbox-390.png](screenshots/06-web-lightbox-390.png)
  - 前台全屏灯箱 1440px（点击下一张切换至第 2 张）：[06-web-lightbox-1440.png](screenshots/06-web-lightbox-1440.png)
  - 后台照片管理 360px 移动卡片列表：[06-admin-photos-360.png](screenshots/06-admin-photos-360.png)
  - 后台照片管理 768px 表格列表：[06-admin-photos-768.png](screenshots/06-admin-photos-768.png)
  - 后台照片管理 1440px 表格列表：[06-admin-photos-1440.png](screenshots/06-admin-photos-1440.png)
  - 后台照片编辑弹窗（复用第 03 步 ImageUpload 与第 04 步分类）：[06-admin-photos-edit-1440.png](screenshots/06-admin-photos-edit-1440.png)
- [PR](../../.github/pull_request_template.md) 逐项附实测结果、截图、CI 链接与未决问题。只交付本步，CI 通过后保留待审，不自动合并。
