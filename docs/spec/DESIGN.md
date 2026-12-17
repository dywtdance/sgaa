# SGAA 视觉规范 · 方向 A

本文件是一期唯一视觉基准。布局、导航和手势见 [手机端规范](design/mobile/README.md)，业务与无障碍要求见 [一期需求](PHASE1_REQUIREMENTS.md)。2026-12-17 项目方选定方向 A，依据 dywtdance/alumni-site 的 [index.html](https://github.com/dywtdance/alumni-site/blob/main/index.html)（文件版本 `4ecc75a`）和 [PROMPTS.md](https://github.com/dywtdance/alumni-site/blob/main/PROMPTS.md)（`d9ce6b2`）整理。下列数值取自成稿，前后台现有 `tokens.css` 尚待后续界面任务同步。

## 1. 版面与层级

暖米白纸面上用丹霞红强调主操作和当前导航。首屏左侧信息面板，右侧留给年轮。眉题用短线和文字。标题直接开篇，避免卡片套卡片和装饰胶囊。故事卡、文章正文、表单、后台表格、移动端展开菜单用实色。

桌面内容区最大 1200px，普通页面两侧留白 20px，窄屏可收至 14px。区块纵向间距 64px，宽度达到 960px 时为 96px。手机端具体页面尺寸、底部五个标签和安全区按手机端规范。

## 2. 等高线背景

- 在暖纸色上叠右上淡红、左下淡赭与中央白色径向渐变。固定在内容下方的 Canvas 2D 只作装饰，忽略指针事件与读屏。画布不可用时保留渐变。
- 叠加噪声地形和以首屏右侧为中心的径向场，提取连续等高线，形成丹霞地貌与年轮。普通线 1px，`rgba(150,62,34,.075)`（小屏 .085），计曲线 1.2px（小屏 1.1px），`rgba(150,58,30,.13)`。
- 线条缓慢起伏。指针经过时局部偏移，点击产生涟漪，滚动缓慢改变相位和疏密，不拦截点击或滚动。手机减少采样和线条，交互时上限 30fps。空闲降帧，15 秒无操作降至 15fps，页面隐藏或离屏暂停。`prefers-reduced-motion: reduce` 下只画静态一帧，关闭涟漪、位移和过渡。

## 3. 视觉变量与组件状态

### 3.1 色板

| 用途 | 变量与取值 |
| --- | --- |
| 页面、实色卡片 | `--bg #f6f4ef`、`--paper #fff` |
| 标题与正文、次正文、辅助信息 | `--ink #1c1917`、`--ink2 #46403a`、`--muted #625b54` |
| 分隔线、控件边线 | `--line #e7e2d9`、`--line2 #d9d2c6` |
| 丹霞红、悬停深红、浅红底 | `--accent #b3361f`、`--accent-d #972c18`、`--accent-soft #f7e9e4` |
| 眉题与状态文字 | `--ochre #8a581c` |

### 3.2 字体和字号

```css
--sans: -apple-system, BlinkMacSystemFont, "PingFang SC", "Noto Sans SC", "Noto Sans CJK SC", "Microsoft YaHei", system-ui, sans-serif;
--serif: "Noto Serif SC", "Noto Serif CJK SC", "Source Han Serif SC", "Songti SC", STSong, "SimSun", serif;
```

首屏标题用衬线 700、`clamp(36px, 6vw, 64px)`、行高 1.18。区块标题用衬线 700、`clamp(26px, 3.4vw, 38px)`、行高 1.25。正文与控件用无衬线，默认 15px / 1.7，辅助信息 13–14px。阅读正文至少 16px，最大宽度 720px，手机 `.rich-content` 为 17px / 1.75。正文与 UI 不小于 13px。

### 3.3 圆角、阴影和反馈

- 大卡与悬浮导航 `--r-lg: 16px`，常规按钮与日期块 `--r-md: 12px`，首屏面板 22px，照片说明 10px。
- 卡片默认阴影 `--sh1: 0 1px 2px rgba(70,45,25,.06), 0 2px 10px rgba(70,45,25,.05)`。可悬停设备上浮 4px，转为 `--sh2: 0 2px 6px rgba(70,45,25,.08), 0 22px 44px -16px rgba(70,45,25,.28)`，过渡 350ms，`cubic-bezier(.22,1,.36,1)`。
- 主按钮白字丹霞红底，悬停深红，次按钮白底加边框。按下时复位，禁用时去掉悬停反馈并标明不可用。键盘焦点用 2px 强调色轮廓，外移 3px。只过渡具体属性，禁止 `transition: all`。

## 4. 毛玻璃只用四处

| 位置 | 白底不透明度 | 细节 |
| --- | --- | --- |
| 悬浮导航条 | 72% | 展开菜单实色，不叠玻璃 |
| 首屏信息面板 | 72% | 文字下保持足够遮盖 |
| 活动卡 | 72% | 日期块实色，重点活动日期用丹霞红 |
| 照片说明 | 50% | 仅图注，按成稿采用 50%，避免暗图上文字不清 |

前三处可叠极淡颗粒，1px 白边不透明度 75%，阴影为 `inset 0 1px 0 rgba(255,255,255,.95), 0 10px 32px -14px rgba(90,50,25,.22)`。图注白边不透明度 60%，内高光为 `inset 0 1px 0 rgba(255,255,255,.8)`。

四处都用 `backdrop-filter: saturate(160%) blur(18px)` 及 `-webkit-` 前缀，不对模糊半径做动画。用 `@supports` 检查支持情况，不支持时白底提高到 95%（图注 90%）。`prefers-reduced-transparency: reduce` 时取消滤镜，改纯白实底。

## 5. 验收

检查 320、360、390、768、1024、1440px，无横向溢出或遮挡，手机触控热区至少 44px。测最暗照片、最亮背景及无滤镜时的文字对比度，均须达到 4.5:1，不足时增加遮盖或用实色。验证键盘操作、减少动态、减少透明度、切到后台停帧，手机实测覆盖 iOS 和 Android 微信。
