<script setup lang="ts">
// 文章详情与公众号落地页（SPEC 4.3、docs/spec/design/mobile/README.md 5.2）。
// 顺序：标题区、正文、上下篇、相关文章、公众号二维码、评论区；底部固定工具栏（点赞、收藏、评论、分享）。
// 公众号文章：正文区换成封面与摘要，底部工具栏换成「前往公众号阅读原文」，互动按钮移到摘要下方。
// 点赞、收藏、评论只对认证会员开放：前端弹认证面板引导，后端同样拒绝（AGENTS.md 3.2）。
import { computed, nextTick, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Button, Field, Icon, List, showToast, type FieldInstance } from 'vant'
import {
  COMMENT_MAX,
  articleApi,
  visitorId,
  type ArticleComment,
  type ArticleDetail,
} from '@/api/articles'
import { ApiError, ErrorCodes, errorMessage } from '@/api/http'
import ArticleActions from '@/components/article/ArticleActions.vue'
import ArticleCard from '@/components/article/ArticleCard.vue'
import MemberGateSheet from '@/components/article/MemberGateSheet.vue'
import ShareActions from '@/components/article/ShareActions.vue'
import ContentSkeleton from '@/components/ContentSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import MemberAvatar from '@/components/MemberAvatar.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { formatCount, formatDate, formatShortTime } from '@/utils/format'

const DISABLED_MESSAGE = '账号已停用，如有疑问请联系秘书处'

const route = useRoute()
const auth = useAuthStore()

const id = computed(() => Number(route.params.id))
const detail = ref<ArticleDetail | null>(null)
const state = ref<'loading' | 'ready' | 'missing' | 'failed'>('loading')
const busy = ref(false)
const gate = ref(false)
const gateAction = ref('点赞')
const share = ref<InstanceType<typeof ShareActions>>()

const article = computed(() => detail.value?.article ?? null)
const wechat = computed(() => article.value?.type === 'wechat')
const cover = computed(() => article.value?.coverUrl ?? null)

// ---- 加载与阅读计数
let generation = 0
async function load() {
  const current = ++generation
  state.value = 'loading'
  detail.value = null
  resetComments()
  if (!Number.isInteger(id.value) || id.value <= 0) {
    state.value = 'missing'
    return
  }
  try {
    const data = await articleApi.detail(id.value)
    if (current !== generation) return
    detail.value = data
    state.value = 'ready'
    document.title = `${data.article.title} · SGAA 校友会`
    void recordView(data.article.id)
  } catch (e) {
    if (current !== generation) return
    state.value = e instanceof ApiError && e.status === 404 ? 'missing' : 'failed'
  }
}

async function recordView(articleId: number) {
  try {
    const result = await articleApi.view(articleId, auth.loggedIn ? null : visitorId())
    if (detail.value?.article.id === articleId) detail.value.article.viewCount = result.viewCount
  } catch {
    // 计数失败不影响阅读
  }
}

// ---- 互动资格：前端只做引导，后端按会员状态拒绝
function allowed(action: string): boolean {
  if (auth.approved) return true
  if (auth.me?.status === 'disabled') {
    showToast(DISABLED_MESSAGE)
    return false
  }
  gateAction.value = action
  gate.value = true
  return false
}

async function handleDenied(e: unknown, action: string) {
  if (e instanceof ApiError) {
    if (e.code === ErrorCodes.ACCOUNT_DISABLED) {
      showToast(DISABLED_MESSAGE)
      await auth.loadMe().catch(() => {})
      return
    }
    if (e.code === ErrorCodes.UNAUTHORIZED || e.code === ErrorCodes.MEMBER_NOT_APPROVED) {
      if (auth.loggedIn) await auth.loadMe().catch(() => {})
      gateAction.value = action
      gate.value = true
      return
    }
    if (e.status === 404) {
      showToast('文章已下架')
      state.value = 'missing'
      return
    }
  }
  showToast(errorMessage(e))
}

async function toggleLike() {
  const a = detail.value
  if (!a || busy.value || !allowed('点赞')) return
  busy.value = true
  try {
    const r = await articleApi.like(a.article.id, !a.viewer.liked)
    a.viewer.liked = r.active
    a.article.likeCount = r.count
  } catch (e) {
    await handleDenied(e, '点赞')
  } finally {
    busy.value = false
  }
}

async function toggleFavorite() {
  const a = detail.value
  if (!a || busy.value || !allowed('收藏')) return
  busy.value = true
  try {
    const r = await articleApi.favorite(a.article.id, !a.viewer.favorited)
    a.viewer.favorited = r.active
    a.article.favoriteCount = r.count
    showToast(r.active ? '已收藏，可在文章列表的「我的收藏」里找到' : '已取消收藏')
  } catch (e) {
    await handleDenied(e, '收藏')
  } finally {
    busy.value = false
  }
}

// ---- 评论
const comments = ref<ArticleComment[]>([])
const commentPage = ref(0)
const commentsLoading = ref(false)
const commentsFinished = ref(false)
const commentsFailed = ref(false)
const draft = ref('')
const draftError = ref('')
const posting = ref(false)
const commentsSection = ref<HTMLElement>()
const composer = ref<FieldInstance>()

function resetComments() {
  comments.value = []
  commentPage.value = 0
  commentsFinished.value = false
  commentsFailed.value = false
  commentsLoading.value = false
  draft.value = ''
  draftError.value = ''
}

async function loadComments() {
  const articleId = id.value
  commentsLoading.value = true
  try {
    const result = await articleApi.comments(articleId, commentPage.value + 1)
    if (articleId !== id.value) return
    commentPage.value = result.page
    const seen = new Set(comments.value.map((c) => c.id))
    comments.value.push(...result.records.filter((c) => !seen.has(c.id)))
    commentsFinished.value = result.records.length === 0 || result.page * result.size >= result.total
  } catch {
    commentsFailed.value = true
  } finally {
    commentsLoading.value = false
  }
}

async function goToComments() {
  commentsSection.value?.scrollIntoView({ block: 'start' })
  if (auth.approved) {
    await nextTick()
    composer.value?.focus()
  }
}

async function submitComment() {
  const a = detail.value
  if (!a || posting.value || !allowed('评论')) return
  const content = draft.value.trim()
  if (!content) {
    draftError.value = '请填写评论内容'
    return
  }
  posting.value = true
  draftError.value = ''
  try {
    const created = await articleApi.comment(a.article.id, content)
    comments.value.unshift(created)
    a.article.commentCount += 1
    draft.value = ''
    showToast('评论已发布')
  } catch (e) {
    if (e instanceof ApiError && e.status === 400) draftError.value = e.message
    else await handleDenied(e, '评论')
  } finally {
    posting.value = false
  }
}

function openShare() {
  share.value?.open()
}

// 放在最后：load 会用到上面声明的评论状态；从上一篇、下一篇、相关文章跳转时同一组件按新 id 重新加载
watch(id, load, { immediate: true })
</script>

<template>
  <TopBar :title="article?.categoryName || '文章'" />

  <div class="detail-page" :class="{ 'has-bar': state === 'ready' }">
    <div v-if="state === 'loading'" class="container reading">
      <ContentSkeleton layout="detail" />
    </div>
    <EmptyState v-else-if="state === 'missing'" image="error" />
    <EmptyState v-else-if="state === 'failed'" image="network" @retry="load" />

    <article v-else-if="detail && article" class="container reading" :aria-labelledby="`article-title-${article.id}`">
      <header class="head">
        <p class="kicker">
          <span v-if="wechat" class="mark">公众号</span>
          <span v-if="article.categoryName">{{ article.categoryName }}</span>
        </p>
        <h1 :id="`article-title-${article.id}`" :title="article.title">{{ article.title }}</h1>
        <p class="meta">
          <span v-if="article.authorName">{{ article.authorName }}</span>
          <time v-if="article.publishedAt" :datetime="article.publishedAt">{{ formatDate(article.publishedAt) }}</time>
          <span>阅读 {{ formatCount(article.viewCount) }}</span>
          <span v-if="!wechat && article.readMinutes">约 {{ article.readMinutes }} 分钟读完</span>
        </p>
      </header>

      <!-- 站内富文本：后端保存前与输出前都已按白名单清洗（AGENTS.md 3.1），只有这里使用 v-html -->
      <div v-if="!wechat" class="rich-content body" v-html="detail.contentHtml" />

      <section v-else class="landing" aria-label="公众号文章摘要">
        <img v-if="cover" class="landing__cover" :src="cover" alt="" />
        <p v-if="article.summary" class="landing__summary">{{ article.summary }}</p>
        <p class="landing__note">本文发布在校友会公众号，点击下方按钮阅读全文；点赞、收藏和评论留在本站。</p>
        <ArticleActions variant="inline" :liked="detail.viewer.liked" :favorited="detail.viewer.favorited"
          :like-count="article.likeCount" :favorite-count="article.favoriteCount"
          :comment-count="article.commentCount" :busy="busy"
          @like="toggleLike" @favorite="toggleFavorite" @comment="goToComments" @share="openShare" />
      </section>

      <nav v-if="detail.prev || detail.next" class="neighbors" aria-label="上一篇与下一篇">
        <RouterLink v-if="detail.prev" :to="`/articles/${detail.prev.id}`" class="neighbor">
          <span class="neighbor__label"><Icon name="arrow-left" aria-hidden="true" />上一篇</span>
          <span class="neighbor__title">{{ detail.prev.title }}</span>
        </RouterLink>
        <RouterLink v-if="detail.next" :to="`/articles/${detail.next.id}`" class="neighbor neighbor--next">
          <span class="neighbor__label">下一篇<Icon name="arrow" aria-hidden="true" /></span>
          <span class="neighbor__title">{{ detail.next.title }}</span>
        </RouterLink>
      </nav>

      <section v-if="detail.related.length" class="related" aria-labelledby="related-title">
        <h2 id="related-title" class="block-title">相关文章</h2>
        <div class="related__grid">
          <ArticleCard v-for="r in detail.related" :key="r.id" :article="r" :level="3" />
        </div>
      </section>

      <figure v-if="detail.wechatQrUrl" class="qr">
        <img :src="detail.wechatQrUrl" width="120" height="120" alt="校友会公众号二维码" loading="lazy" />
        <figcaption>关注公众号获取最新动态</figcaption>
      </figure>

      <section id="comments" ref="commentsSection" class="comments" aria-labelledby="comments-title">
        <h2 id="comments-title" class="block-title">评论 <span>{{ article.commentCount }}</span></h2>

        <form v-if="auth.approved" class="composer" @submit.prevent="submitComment">
          <Field ref="composer" v-model="draft" type="textarea" rows="3" autosize :maxlength="COMMENT_MAX"
            show-word-limit placeholder="说说你的看法，发布后立即公开" aria-label="评论内容" :error-message="draftError"
            @update:model-value="draftError = ''" />
          <Button type="primary" native-type="submit" :loading="posting" loading-text="发布中..."
            :disabled="!draft.trim()">发布评论</Button>
        </form>
        <div v-else class="composer-gate">
          <p v-if="auth.me?.status === 'disabled'">{{ DISABLED_MESSAGE }}</p>
          <template v-else>
            <p>认证校友可以发表评论。</p>
            <button type="button" class="text-button" @click="allowed('评论')">
              {{ auth.loggedIn ? '了解认证状态' : '登录或申请认证' }}
            </button>
          </template>
        </div>

        <List v-model:loading="commentsLoading" v-model:error="commentsFailed" :finished="commentsFinished"
          :finished-text="comments.length ? '没有更多评论了' : ''" error-text="评论加载失败，点击重试"
          loading-text="加载中..." @load="loadComments">
          <ol class="comment-list">
            <li v-for="c in comments" :key="c.id" class="comment">
              <p class="comment__head">
                <MemberAvatar :src="c.authorAvatarUrl" :name="c.authorName" :size="28" />
                <strong>{{ c.authorName }}</strong>
                <span v-if="c.staff" class="mark">管理员</span>
                <span v-if="c.mine" class="mine">我</span>
                <time :datetime="c.createTime">{{ formatShortTime(c.createTime) }}</time>
              </p>
              <!-- 纯文本：插值输出，由 Vue 转义 -->
              <p class="comment__body">{{ c.content }}</p>
            </li>
          </ol>
          <p v-if="commentsFinished && !comments.length" class="no-comments">还没有评论。</p>
        </List>
      </section>
    </article>
  </div>

  <template v-if="state === 'ready' && detail && article">
    <div v-if="wechat" class="wechat-bar">
      <div class="wechat-bar__inner">
        <Button block type="primary" :url="detail.wechatUrl ?? undefined" target="_blank" rel="noopener noreferrer"
          icon="link-o" tag="a">
          前往公众号阅读原文
        </Button>
      </div>
    </div>
    <ArticleActions v-else :liked="detail.viewer.liked" :favorited="detail.viewer.favorited"
      :like-count="article.likeCount" :favorite-count="article.favoriteCount"
      :comment-count="article.commentCount" :busy="busy"
      @like="toggleLike" @favorite="toggleFavorite" @comment="goToComments" @share="openShare" />

    <ShareActions ref="share" :path="`/articles/${article.id}`" :title="article.title" :summary="article.summary"
      :cover="article.coverThumbUrl || article.coverUrl" />
    <MemberGateSheet v-model:show="gate" :action="gateAction" />
  </template>
</template>

<style scoped>
.detail-page {
  padding-bottom: 32px;
}

.detail-page.has-bar {
  padding-bottom: calc(52px + 32px + env(safe-area-inset-bottom));
}

.reading {
  max-width: 720px;
  padding-top: 20px;
}

.head h1 {
  display: -webkit-box;
  margin: 0;
  overflow: hidden;
  font: 700 var(--fs-xl)/1.4 var(--serif);
  color: var(--ink);
  -webkit-line-clamp: 4;
  -webkit-box-orient: vertical;
}

.kicker, .meta {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 12px;
}

.comment__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
}

.kicker {
  margin: 0 0 8px;
  color: var(--ochre);
  font-size: var(--fs-sm);
  font-weight: 600;
}

.mark {
  color: var(--accent);
  font-weight: 600;
}

.meta {
  margin: 12px 0 0;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.body {
  margin-top: 24px;
}

/* 编辑器允许的标签：H2、H3、段落、加粗、斜体、下划线、引用、列表、分隔线、图片、链接（SPEC 4.3） */
.rich-content :deep(h2) {
  margin: 1.6em 0 .6em;
  font: 700 var(--fs-lg)/1.45 var(--serif);
}

.rich-content :deep(h3) {
  margin: 1.4em 0 .5em;
  font-size: var(--fs-md);
  font-weight: 700;
  line-height: 1.5;
}

.rich-content :deep(p) {
  margin: 0 0 1em;
}

.rich-content :deep(blockquote) {
  margin: 1.2em 0;
  padding: 4px 0 4px 16px;
  border-left: 3px solid var(--accent);
  color: var(--ink2);
}

.rich-content :deep(blockquote p:last-child) {
  margin-bottom: 0;
}

.rich-content :deep(ul), .rich-content :deep(ol) {
  margin: 0 0 1em;
  padding-left: 1.4em;
}

/* Vant 的基础样式去掉了列表符号，正文里要恢复 */
.rich-content :deep(ul) {
  list-style: disc;
}

.rich-content :deep(ol) {
  list-style: decimal;
}

.rich-content :deep(hr) {
  margin: 2em auto;
  width: 40%;
  border: 0;
  border-top: 1px solid var(--line2);
}

.rich-content :deep(img) {
  display: block;
  margin: 1.2em auto .4em;
  border-radius: var(--r-md);
}

.rich-content :deep(img + em), .rich-content :deep(img + br + em) {
  display: block;
  color: var(--muted);
  font-size: var(--fs-xs);
  font-style: normal;
  text-align: center;
}

.rich-content :deep(a) {
  color: var(--accent);
  text-underline-offset: 3px;
}

.landing {
  margin-top: 20px;
}

.landing__cover {
  display: block;
  width: 100%;
  aspect-ratio: 16 / 9;
  object-fit: cover;
  border-radius: var(--r-lg);
  background: var(--bg);
}

.landing__summary {
  margin: 16px 0 0;
  font-size: var(--fs-md);
  line-height: 1.75;
}

.landing__note {
  margin: 12px 0 0;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.neighbors {
  display: grid;
  gap: 12px;
  margin-top: 32px;
  padding-top: 20px;
  border-top: 1px solid var(--line);
}

/* 公众号落地页的互动按钮行已经有下边线 */
.landing + .neighbors {
  margin-top: 24px;
  padding-top: 0;
  border-top: 0;
}

.neighbor {
  display: flex;
  flex-direction: column;
  gap: 4px;
  min-height: 44px;
  padding: 12px 16px;
  color: var(--ink);
  text-decoration: none;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  transition: border-color .2s;
}

.neighbor--next {
  text-align: right;
}

.neighbor__label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.neighbor--next .neighbor__label {
  align-self: flex-end;
}

.neighbor__title {
  display: -webkit-box;
  overflow: hidden;
  font-weight: 600;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
}

.block-title {
  margin: 0 0 16px;
  font: 700 var(--fs-lg)/1.4 var(--serif);
}

.block-title span {
  color: var(--muted);
  font: 600 var(--fs-base) var(--sans);
}

.related {
  margin-top: 40px;
}

.related__grid {
  display: grid;
  gap: 12px;
}

.qr {
  display: flex;
  flex-direction: column;
  align-items: center;
  margin: 40px 0 0;
  padding: 20px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.qr img {
  display: block;
}

.qr figcaption {
  margin-top: 8px;
  color: var(--ink2);
  font-size: var(--fs-sm);
}

.comments {
  margin-top: 40px;
  scroll-margin-top: calc(var(--top-bar) + var(--safe-top) + 12px);
}

.composer {
  display: grid;
  gap: 12px;
  justify-items: end;
}

.composer .van-field {
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
}

.composer .van-field::after {
  display: none;
}

.composer :deep(textarea) {
  font-size: 16px;
}

.composer-gate {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 4px 12px;
  padding: 8px 16px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-md);
}

.composer-gate p {
  margin: 0;
  color: var(--ink2);
  font-size: var(--fs-sm);
}

.text-button {
  min-height: 44px;
  padding: 0;
  border: none;
  background: none;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 600;
  cursor: pointer;
}

.comment-list {
  margin: 16px 0 0;
  padding: 0;
  list-style: none;
}

.comment {
  padding: 14px 0;
  border-bottom: 1px solid var(--line);
}

.comment__head {
  margin: 0;
  font-size: var(--fs-sm);
}

.comment__head time {
  margin-left: auto;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.mine {
  color: var(--ochre);
  font-size: var(--fs-xs);
}

.comment__body {
  margin: 6px 0 0;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.no-comments {
  margin: 16px 0 0;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.wechat-bar {
  position: fixed;
  inset: auto 0 0;
  z-index: 20;
  padding: 6px var(--gutter) calc(6px + env(safe-area-inset-bottom));
  background: var(--paper);
  box-shadow: 0 -1px var(--line);
}

.wechat-bar__inner {
  max-width: 720px;
  margin-inline: auto;
}

.wechat-bar .van-button {
  height: 44px;
}

@media (hover: hover) {
  .neighbor:hover {
    border-color: var(--accent);
  }

  .text-button:hover {
    color: var(--accent-d);
  }
}

@media (min-width: 681px) {
  .neighbors {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .neighbor--next:only-child {
    grid-column: 2;
  }

  .related__grid {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }

  .head h1 {
    font-size: 30px;
  }
}

@media (min-width: 1024px) {
  .reading {
    padding-top: 40px;
  }
}
</style>
