<script setup lang="ts">
// 运营工作台：顶部 4 张核心指标卡（点击直达对应页面），下方左栏待处理事项与快捷审核入口，右栏按权限分组的常用功能。
// 数字复用各列表接口的 total（只取 1 条或少量记录），没有对应页面权限的卡片不显示、不发请求；
// 单个接口失败只把该卡显示为“—”，不弹错误提示。
import { computed, onMounted, reactive, ref, type Component } from 'vue'
import { useRouter, type RouteLocationRaw } from 'vue-router'
import { ArrowRight, Calendar, ChatDotRound, Document, User } from '@element-plus/icons-vue'
import type { MenuNode } from '@/api/auth'
import { articleApi } from '@/api/articles'
import { eventsApi } from '@/api/events'
import { memberApi, type MemberItem } from '@/api/members'
import { moderationApi, SOURCE_LABELS, type ModerationItem } from '@/api/moderation'
import EmptyState from '@/components/EmptyState.vue'
import { routeIcon } from '@/components/menuIcons'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'

const auth = useAuthStore()
const router = useRouter()

// ---------------------------------------------------------------- 问候
const now = new Date()
const greeting = (() => {
  const h = now.getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 13) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})()
const today = `${now.getFullYear()} 年 ${now.getMonth() + 1} 月 ${now.getDate()} 日 · 星期${'日一二三四五六'[now.getDay()]}`

// ---------------------------------------------------------------- 指标卡
type KpiKey = 'members' | 'moderation' | 'articles' | 'events'

interface Kpi {
  key: KpiKey
  label: string
  routeName: string
  to: RouteLocationRaw
  icon: Component
  /** 需要至少其中一个权限才发请求 */
  perm: string
  tone: 'accent' | 'ochre' | 'ink'
}

const KPIS: Kpi[] = [
  { key: 'members', label: '待审核会员', routeName: 'MemberList', to: { name: 'MemberList', query: { status: 'pending' } }, icon: User, perm: 'member:view', tone: 'accent' },
  { key: 'moderation', label: '待复核留言与评论', routeName: 'ModerationCenter', to: { name: 'ModerationCenter', query: { review: 'pending' } }, icon: ChatDotRound, perm: 'comment:view', tone: 'ochre' },
  { key: 'articles', label: '已上架文章', routeName: 'ArticleList', to: { name: 'ArticleList' }, icon: Document, perm: 'article:view', tone: 'ink' },
  { key: 'events', label: '上架中活动', routeName: 'EventList', to: { name: 'EventList' }, icon: Calendar, perm: 'event:view', tone: 'ink' },
]

const visibleKpis = computed(() => KPIS.filter((k) => auth.canRoute(k.routeName) && auth.can(k.perm)))

interface KpiState {
  loading: boolean
  value: number | null
  hint: string
}
const state = reactive<Record<KpiKey, KpiState>>({
  members: { loading: true, value: null, hint: '' },
  moderation: { loading: true, value: null, hint: '' },
  articles: { loading: true, value: null, hint: '' },
  events: { loading: true, value: null, hint: '' },
})

const pendingMembers = ref<MemberItem[]>([])
const pendingItems = ref<ModerationItem[]>([])

async function track(key: KpiKey, job: () => Promise<void>) {
  try {
    await job()
  } catch {
    state[key].value = null
    state[key].hint = '暂时无法获取'
  } finally {
    state[key].loading = false
  }
}

function loadAll() {
  const jobs: Promise<void>[] = []
  const has = (key: KpiKey) => visibleKpis.value.some((k) => k.key === key)
  if (has('members')) {
    jobs.push(track('members', async () => {
      const r = await memberApi.page({ status: 'pending', page: 1, size: 5 })
      state.members.value = r.total
      state.members.hint = r.total ? '点击进入审核' : '暂无新的认证申请'
      pendingMembers.value = r.records
    }))
  }
  if (has('moderation')) {
    jobs.push(track('moderation', async () => {
      const r = await moderationApi.items({ reviewStatus: 'pending', page: 1, size: 4 })
      state.moderation.value = r.pendingCount
      state.moderation.hint = r.pendingCount ? '先发后管，建议当天复核' : '已全部复核'
      pendingItems.value = r.records
    }))
  }
  if (has('articles')) {
    jobs.push(track('articles', async () => {
      const [published, all] = await Promise.all([
        articleApi.page({ status: 'published', page: 1, size: 1 }),
        articleApi.page({ page: 1, size: 1 }),
      ])
      state.articles.value = published.total
      state.articles.hint = `全部 ${all.total} 篇，${all.total - published.total} 篇未上架`
    }))
  }
  if (has('events')) {
    jobs.push(track('events', async () => {
      const r = await eventsApi.page({ page: 1, keyword: '', status: 'published' })
      const open = r.records.filter((e) => e.phase === 'open').length
      state.events.value = r.total
      state.events.hint = open ? `其中 ${open} 场正在报名` : '目前没有报名中的活动'
    }))
  }
  return Promise.allSettled(jobs)
}

// ---------------------------------------------------------------- 待处理
const showMemberTodo = computed(() => visibleKpis.value.some((k) => k.key === 'members'))
const showModerationTodo = computed(() => visibleKpis.value.some((k) => k.key === 'moderation'))
const todosLoading = computed(() => (showMemberTodo.value && state.members.loading) || (showModerationTodo.value && state.moderation.loading))
const nothingPending = computed(() => !pendingMembers.value.length && !pendingItems.value.length)

function snippet(text: string, max = 46): string {
  const t = text.replace(/\s+/g, ' ').trim()
  return t.length > max ? t.slice(0, max) + '…' : t
}

// ---------------------------------------------------------------- 常用功能
const DESCRIPTIONS: Record<string, string> = {
  MemberList: '审核认证申请、停用与恢复会员',
  ArticleList: '撰写、编辑与上下架文章',
  PhotoList: '上传照片、调整排序与上下架',
  EventList: '发布活动、查看报名与签到',
  CategoryList: '维护各板块的筛选分类',
  ModerationCenter: '复核留言与评论、维护敏感词',
  SiteSetting: '站点资料、首页轮播与品牌页',
  SysUserList: '管理后台工作人员账号',
  RoleList: '配置角色可用的菜单与操作',
  MenuList: '调整后台菜单的显示与排序',
  OperationLog: '查看后台操作留痕',
  ServerMonitor: '服务器与各项服务的运行状况',
  WechatConfig: '公众号接入参数',
}

interface Shortcut { routeName: string; name: string; icon: Component; desc: string }
interface ShortcutGroup { key: string; name: string; items: Shortcut[] }

const shortcutGroups = computed<ShortcutGroup[]>(() => {
  const result: ShortcutGroup[] = []
  const collect = (nodes: MenuNode[], icon: string | null): Shortcut[] =>
    nodes.flatMap((n) =>
      n.type === 'dir'
        ? collect(n.children, n.icon ?? icon)
        : n.routeName && router.hasRoute(n.routeName)
          ? [{ routeName: n.routeName, name: n.name, icon: routeIcon(n.routeName, n.icon ?? icon), desc: DESCRIPTIONS[n.routeName] ?? '' }]
          : [],
    )
  for (const node of auth.me?.menus ?? []) {
    const items = collect(node.type === 'dir' ? node.children : [node], node.icon)
    if (items.length) result.push({ key: `g-${node.id}`, name: node.type === 'dir' ? node.name : '常用', items })
  }
  return result
})

const todoCount = computed(() => (state.members.value ?? 0) + (state.moderation.value ?? 0))

onMounted(() => {
  void loadAll()
})
</script>

<template>
  <section class="hero" aria-labelledby="home-title">
    <p class="hero__date">{{ today }}</p>
    <h1 id="home-title" class="hero__title">{{ greeting }}，{{ auth.me?.realName }}</h1>
    <p class="hero__desc">
      <template v-if="!visibleKpis.length">欢迎回到校友会运营工作台。</template>
      <template v-else-if="todosLoading">正在汇总今天的待办…</template>
      <template v-else-if="todoCount > 0">今天有 <strong class="num">{{ todoCount }}</strong> 项内容等待处理。</template>
      <template v-else>待办已清空，可以去看看内容与活动。</template>
    </p>
  </section>

  <section v-if="visibleKpis.length" class="kpis" aria-label="核心指标">
    <RouterLink v-for="kpi in visibleKpis" :key="kpi.key" :to="kpi.to" class="kpi" :class="`kpi--${kpi.tone}`">
      <span class="kpi__icon" aria-hidden="true"><el-icon :size="18"><component :is="kpi.icon" /></el-icon></span>
      <span class="kpi__label">{{ kpi.label }}</span>
      <span class="kpi__value num">
        <el-skeleton v-if="state[kpi.key].loading" animated :rows="0" class="kpi__skeleton">
          <template #template><el-skeleton-item variant="h1" style="width: 64px; height: 34px" /></template>
        </el-skeleton>
        <template v-else>{{ state[kpi.key].value ?? '—' }}</template>
      </span>
      <span class="kpi__hint">{{ state[kpi.key].loading ? ' ' : state[kpi.key].hint }}</span>
      <el-icon class="kpi__arrow" aria-hidden="true"><ArrowRight /></el-icon>
    </RouterLink>
  </section>

  <div class="columns">
    <!-- 待处理事项 -->
    <section v-if="showMemberTodo || showModerationTodo" class="card" aria-labelledby="todo-title">
      <header class="card__head">
        <h2 id="todo-title" class="card__title">待处理事项</h2>
        <span class="card__sub">按提交时间排列</span>
      </header>

      <el-skeleton v-if="todosLoading" animated :rows="5" class="card__skeleton" />
      <EmptyState v-else-if="nothingPending" description="暂无待处理事项，认证申请与留言评论都已处理完毕。" compact />
      <template v-else>
        <div v-if="pendingMembers.length" class="todo">
          <div class="todo__head">
            <h3 class="todo__title">认证申请 <span class="todo__count num">{{ state.members.value }}</span></h3>
            <RouterLink :to="{ name: 'MemberList', query: { status: 'pending' } }" class="todo__more">去审核</RouterLink>
          </div>
          <ul class="todo__list">
            <li v-for="m in pendingMembers" :key="m.id">
              <RouterLink :to="{ name: 'MemberList', query: { status: 'pending' } }" class="todo__item">
                <span class="todo__avatar" aria-hidden="true">{{ m.realName.charAt(0) }}</span>
                <span class="todo__main">
                  <strong>{{ m.realName }}</strong>
                  <span class="muted">{{ m.gradYear }} 届 · {{ m.major }}</span>
                </span>
                <time class="todo__time">{{ formatTime(m.submittedAt) }}</time>
              </RouterLink>
            </li>
          </ul>
        </div>

        <div v-if="pendingItems.length" class="todo">
          <div class="todo__head">
            <h3 class="todo__title">待复核留言与评论 <span class="todo__count num">{{ state.moderation.value }}</span></h3>
            <RouterLink :to="{ name: 'ModerationCenter', query: { review: 'pending' } }" class="todo__more">去复核</RouterLink>
          </div>
          <ul class="todo__list">
            <li v-for="item in pendingItems" :key="`${item.itemType}-${item.id}`">
              <RouterLink :to="{ name: 'ModerationCenter', query: { review: 'pending' } }" class="todo__item">
                <span class="todo__badge">{{ SOURCE_LABELS[item.source] }}</span>
                <span class="todo__main">
                  <span class="todo__text">{{ snippet(item.content) }}</span>
                  <span class="muted">{{ item.authorDisplayName || item.authorRealName }}</span>
                </span>
                <time class="todo__time">{{ formatTime(item.createTime) }}</time>
              </RouterLink>
            </li>
          </ul>
        </div>
      </template>
    </section>

    <!-- 常用功能 -->
    <section class="card" :class="{ 'card--wide': !(showMemberTodo || showModerationTodo) }" aria-labelledby="entry-title">
      <header class="card__head">
        <h2 id="entry-title" class="card__title">常用功能</h2>
        <span class="card__sub">按当前账号权限显示</span>
      </header>
      <EmptyState v-if="!shortcutGroups.length" image="lock" description="当前账号还没有分配任何页面，请联系超级管理员分配角色。" compact />
      <div v-for="group in shortcutGroups" :key="group.key" class="entry-group">
        <h3 class="entry-group__title">{{ group.name }}</h3>
        <div class="entries">
          <RouterLink v-for="item in group.items" :key="item.routeName" :to="{ name: item.routeName }" class="entry">
            <span class="entry__icon" aria-hidden="true"><el-icon :size="18"><component :is="item.icon" /></el-icon></span>
            <span class="entry__text">
              <strong>{{ item.name }}</strong>
              <span v-if="item.desc">{{ item.desc }}</span>
            </span>
          </RouterLink>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
/* ---------------------------------------------------------------- 问候 */
.hero {
  margin-bottom: var(--space-6);
}

.hero__date {
  margin: 0 0 6px;
  color: var(--ochre);
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.06em;
}

.hero__title {
  margin: 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: 30px;
  font-weight: 700;
  line-height: 1.3;
}

.hero__desc {
  margin: 8px 0 0;
  color: var(--ink2);
  font-size: var(--fs-base);
}

.hero__desc strong {
  color: var(--accent);
  font-size: var(--fs-md);
}

/* ---------------------------------------------------------------- 指标卡 */
.kpis {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: var(--space-4);
  margin-bottom: var(--space-6);
}

.kpi {
  position: relative;
  display: grid;
  grid-template-columns: auto 1fr;
  grid-template-areas:
    'icon label'
    'value value'
    'hint hint';
  align-items: center;
  column-gap: 10px;
  padding: 18px 20px 16px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  color: var(--ink);
  text-decoration: none;
  overflow: hidden;
  transition: box-shadow 0.35s var(--ease-out), transform 0.35s var(--ease-out), border-color 0.35s var(--ease-out);
}

.kpi::after {
  content: '';
  position: absolute;
  top: 0;
  left: 0;
  right: 0;
  height: 3px;
  background: var(--kpi-color);
  opacity: 0.85;
}

.kpi--accent { --kpi-color: var(--accent); --kpi-soft: var(--accent-soft); }
.kpi--ochre { --kpi-color: var(--ochre); --kpi-soft: var(--ochre-soft); }
.kpi--ink { --kpi-color: #8b7f70; --kpi-soft: #f1ece3; }

@media (hover: hover) {
  .kpi:hover {
    border-color: var(--line2);
    box-shadow: var(--sh2);
    transform: translateY(-3px);
  }

  .kpi:hover .kpi__arrow {
    color: var(--accent);
    transform: translateX(2px);
  }
}

.kpi__icon {
  grid-area: icon;
  display: inline-grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border-radius: 10px;
  background: var(--kpi-soft);
  color: var(--kpi-color);
}

.kpi--ink .kpi__icon {
  color: var(--ink2);
}

.kpi__label {
  grid-area: label;
  color: var(--ink2);
  font-size: var(--fs-sm);
  font-weight: 500;
}

.kpi__value {
  grid-area: value;
  display: flex;
  align-items: center;
  min-height: 46px;
  margin-top: 10px;
  color: var(--ink);
  font-size: 34px;
  font-weight: 700;
  line-height: 1.2;
}

.kpi--accent .kpi__value {
  color: var(--accent);
}

.kpi__skeleton {
  width: auto;
}

.kpi__hint {
  grid-area: hint;
  min-height: 1.6em;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.kpi__arrow {
  position: absolute;
  top: 22px;
  right: 18px;
  color: var(--line2);
  transition: color 0.2s var(--ease-out), transform 0.2s var(--ease-out);
}

/* ---------------------------------------------------------------- 两栏 */
.columns {
  display: grid;
  grid-template-columns: minmax(0, 1.08fr) minmax(0, 1fr);
  gap: var(--space-5);
  align-items: start;
}

.card {
  padding: 20px 22px 22px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.card--wide {
  grid-column: 1 / -1;
}

.card__head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--space-3);
  margin-bottom: var(--space-4);
  padding-bottom: 12px;
  border-bottom: 1px solid var(--line-soft);
}

.card__title {
  margin: 0;
  color: var(--ink);
  font-family: var(--serif);
  font-size: var(--fs-md);
  font-weight: 700;
}

.card__sub {
  color: var(--muted);
  font-size: var(--fs-xs);
}

.card__skeleton {
  padding: 4px 0;
}

/* 待处理 */
.todo + .todo {
  margin-top: var(--space-5);
}

.todo__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: 6px;
}

.todo__title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  color: var(--ink2);
  font-size: var(--fs-sm);
  font-weight: 600;
}

.todo__count {
  display: inline-grid;
  place-items: center;
  min-width: 22px;
  height: 22px;
  padding: 0 7px;
  box-sizing: border-box;
  border-radius: 999px;
  background: var(--accent-soft);
  color: var(--accent-d);
  font-size: var(--fs-xs);
}

.todo__more {
  display: inline-flex;
  align-items: center;
  min-height: 32px;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 500;
  text-decoration: none;
}

.todo__more:hover {
  color: var(--accent-d);
  text-decoration: underline;
  text-underline-offset: 3px;
}

.todo__list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.todo__item {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 56px;
  padding: 8px 10px;
  margin: 0 -10px;
  border-radius: 10px;
  color: var(--ink);
  text-decoration: none;
  transition: background-color 0.15s var(--ease-out);
}

.todo__item:hover {
  background: #faf5ec;
}

.todo__list li + li .todo__item {
  border-top: 1px solid var(--line-soft);
  border-radius: 0 0 10px 10px;
}

.todo__avatar {
  flex: none;
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: var(--accent-soft);
  color: var(--accent-d);
  font-family: var(--serif);
  font-weight: 700;
}

.todo__badge {
  flex: none;
  padding: 3px 8px;
  border-radius: 6px;
  background: var(--ochre-soft);
  color: var(--ochre);
  font-size: var(--fs-xs);
  white-space: nowrap;
}

.todo__main {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  font-size: var(--fs-sm);
  line-height: 1.5;
}

.todo__main > * {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.todo__main .muted {
  font-size: var(--fs-xs);
}

.todo__time {
  flex: none;
  color: var(--muted);
  font-family: var(--num);
  font-size: var(--fs-xs);
  font-variant-numeric: tabular-nums;
}

/* 常用功能 */
.entry-group + .entry-group {
  margin-top: var(--space-5);
}

.entry-group__title {
  margin: 0 0 10px;
  color: var(--muted);
  font-size: var(--fs-xs);
  font-weight: 600;
  letter-spacing: 0.08em;
}

.entries {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(min(200px, 100%), 1fr));
  gap: 10px;
}

.entry {
  display: flex;
  align-items: flex-start;
  gap: 12px;
  min-height: 64px;
  padding: 12px 14px;
  box-sizing: border-box;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--paper-2);
  color: var(--ink);
  text-decoration: none;
  transition: border-color 0.2s var(--ease-out), background-color 0.2s var(--ease-out), box-shadow 0.2s var(--ease-out);
}

.entry:hover {
  border-color: #e3c9bd;
  background: var(--paper);
  box-shadow: var(--sh1);
}

.entry:hover .entry__icon {
  background: var(--accent);
  color: #fff;
}

.entry__icon {
  flex: none;
  display: inline-grid;
  place-items: center;
  width: 34px;
  height: 34px;
  border-radius: 10px;
  background: var(--accent-soft);
  color: var(--accent);
  transition: background-color 0.2s var(--ease-out), color 0.2s var(--ease-out);
}

.entry__text {
  display: flex;
  flex-direction: column;
  min-width: 0;
  line-height: 1.45;
}

.entry__text strong {
  font-size: var(--fs-sm);
  font-weight: 600;
}

.entry__text span {
  margin-top: 2px;
  color: var(--muted);
  font-size: var(--fs-xs);
}

@media (max-width: 1150px) {
  .columns {
    grid-template-columns: minmax(0, 1fr);
  }
}

@media (max-width: 680px) {
  .hero__title {
    font-size: 24px;
  }

  .kpis {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: var(--space-3);
  }

  .kpi {
    padding: 14px 14px 12px;
  }

  .kpi__value {
    font-size: 28px;
  }

  .kpi__arrow {
    display: none;
  }

  .card {
    padding: 16px;
  }

  .todo__time {
    display: none;
  }
}
</style>
