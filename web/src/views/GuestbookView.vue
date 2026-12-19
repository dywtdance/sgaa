<script setup lang="ts">
// 校友留言板（SPEC 4.5、4.6，docs/spec/design/mobile/README.md 第 4、10 节）。
// 底部固定输入框同时支持发主留言和回复指定留言；敏感词拦截保留输入文本并内联提示；
// 游客、待审核、已驳回按权限矩阵弹认证面板，已停用提示联系秘书处（后端同样拦截）。
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { Button, Field, Icon, List, showToast, type FieldInstance } from 'vant'
import {
  GUESTBOOK_MAX,
  guestbookApi,
  type GuestbookCategory,
  type GuestbookPost,
} from '@/api/guestbook'
import { ApiError, ErrorCodes, errorMessage } from '@/api/http'
import MemberGateSheet from '@/components/article/MemberGateSheet.vue'
import ContentSkeleton from '@/components/ContentSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import MemberAvatar from '@/components/MemberAvatar.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { formatShortTime } from '@/utils/format'

const DISABLED_MESSAGE = '账号已停用，如有疑问请联系秘书处'

const auth = useAuthStore()

// ---- 主题标签与筛选
const categories = ref<GuestbookCategory[]>([])
const activeCategory = ref<number | null>(null)
const selectedPostCategory = ref<number | null>(null)

async function loadCategories() {
  try {
    categories.value = await guestbookApi.categories()
    if (selectedPostCategory.value === null && categories.value.length > 0) {
      selectedPostCategory.value = categories.value[0]!.id
    }
  } catch {
    // 标签加载失败不阻断留言列表
  }
}

// ---- 主留言列表
const posts = ref<GuestbookPost[]>([])
const page = ref(0)
const loading = ref(false)
const finished = ref(false)
const failed = ref(false)
const initialFailed = ref(false)
const expandingPostIds = ref<Set<number>>(new Set())
let generation = 0

function resetList() {
  generation += 1
  posts.value = []
  page.value = 0
  loading.value = false
  finished.value = false
  failed.value = false
  initialFailed.value = false
}

function selectFilter(categoryId: number | null) {
  if (activeCategory.value === categoryId) return
  activeCategory.value = categoryId
  if (categoryId !== null) {
    selectedPostCategory.value = categoryId
  }
  resetList()
  void loadMore()
}

async function loadMore() {
  const current = generation
  loading.value = true
  failed.value = false
  initialFailed.value = false
  try {
    const result = await guestbookApi.page({
      categoryId: activeCategory.value,
      page: page.value + 1,
      size: 15,
    })
    if (current !== generation) return
    page.value = result.page
    const seen = new Set(posts.value.map((p) => p.id))
    posts.value.push(...result.records.filter((p) => !seen.has(p.id)))
    finished.value = result.records.length === 0 || result.page * result.size >= result.total
  } catch {
    if (current !== generation) return
    if (posts.value.length === 0) {
      initialFailed.value = true
      finished.value = true
    } else {
      failed.value = true
    }
  } finally {
    if (current === generation) loading.value = false
  }
}

async function loadAllComments(post: GuestbookPost) {
  if (expandingPostIds.value.has(post.id)) return
  expandingPostIds.value = new Set(expandingPostIds.value).add(post.id)
  try {
    const collected = [...post.comments]
    const seen = new Set(collected.map((c) => c.id))
    let nextPage = 1
    while (collected.length < post.commentCount) {
      const res = await guestbookApi.comments(post.id, nextPage, 50)
      for (const item of res.records) {
        if (!seen.has(item.id)) {
          seen.add(item.id)
          collected.push(item)
        }
      }
      if (res.records.length === 0 || res.page * res.size >= res.total) break
      nextPage += 1
    }
    post.comments = collected
  } catch (e) {
    if (e instanceof ApiError && e.status === 404) {
      posts.value = posts.value.filter((p) => p.id !== post.id)
      showToast('该留言已下架')
    } else {
      showToast(errorMessage(e))
    }
  } finally {
    const next = new Set(expandingPostIds.value)
    next.delete(post.id)
    expandingPostIds.value = next
  }
}

// ---- 底部输入：发表主留言 / 回复指定留言
const replyTarget = ref<GuestbookPost | null>(null)
const draft = ref('')
const draftError = ref('')
const posting = ref(false)
const composer = ref<FieldInstance>()
const gate = ref(false)
const gateAction = ref('留言')

const composerPlaceholder = computed(() =>
  replyTarget.value
    ? `回复 ${replyTarget.value.authorName}，发布后立即公开`
    : '写下想对校友们说的话，发布后立即公开',
)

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
    if (e.status === 404 && replyTarget.value) {
      const missingId = replyTarget.value.id
      posts.value = posts.value.filter((p) => p.id !== missingId)
      replyTarget.value = null
      showToast('原留言已下架，无法回复')
      return
    }
  }
  showToast(errorMessage(e))
}

async function startReply(post: GuestbookPost) {
  if (!allowed('回复留言')) return
  replyTarget.value = post
  draftError.value = ''
  await nextTick()
  composer.value?.focus()
}

function cancelReply() {
  replyTarget.value = null
  draftError.value = ''
}

async function submit() {
  const action = replyTarget.value ? '回复留言' : '发表留言'
  if (posting.value || !allowed(action)) return
  const content = draft.value.trim()
  if (!content) {
    draftError.value = replyTarget.value ? '请填写回复内容' : '请填写留言内容'
    return
  }
  posting.value = true
  draftError.value = ''
  try {
    if (replyTarget.value) {
      const target = replyTarget.value
      const created = await guestbookApi.createComment(target.id, content)
      target.comments.push(created)
      target.commentCount += 1
      draft.value = ''
      replyTarget.value = null
      showToast('回复已发布')
    } else {
      const catId = selectedPostCategory.value
      const created = await guestbookApi.createPost(catId, content)
      if (activeCategory.value === null || activeCategory.value === created.categoryId) {
        posts.value.unshift(created)
      } else {
        activeCategory.value = null
        resetList()
        void loadMore()
      }
      draft.value = ''
      showToast('留言已发布')
    }
  } catch (e) {
    // 敏感词拦截或内容校验不通过时保留输入框文字并在输入栏内提示
    if (e instanceof ApiError && e.status === 400) {
      draftError.value = e.message
    } else {
      await handleDenied(e, action)
    }
  } finally {
    posting.value = false
  }
}

// ---- 移动端键盘弹起适配（docs/spec/design/mobile/README.md 第 4 节：监听 visualViewport）
const keyboardOffset = ref(0)

function syncViewport() {
  const vv = window.visualViewport
  if (!vv) return
  const gap = Math.max(0, window.innerHeight - vv.height - vv.offsetTop)
  keyboardOffset.value = gap > 80 ? Math.round(gap) : 0
}

onMounted(() => {
  void loadCategories()
  window.visualViewport?.addEventListener('resize', syncViewport)
  window.visualViewport?.addEventListener('scroll', syncViewport)
})

onBeforeUnmount(() => {
  window.visualViewport?.removeEventListener('resize', syncViewport)
  window.visualViewport?.removeEventListener('scroll', syncViewport)
})
</script>

<template>
  <TopBar title="留言板" />

  <div class="guestbook-page">
    <div class="container board">
      <SectionHeading eyebrow="校友互动" title="校友留言板" page />
      <p class="board__lead">在这里给母校和校友们留一句话，分享近况、活动建议或校园回忆。</p>

      <div v-if="categories.length" class="filters" role="tablist" aria-label="按主题标签筛选">
        <button
          type="button"
          class="pill"
          role="tab"
          :aria-selected="activeCategory === null"
          :class="{ 'pill--active': activeCategory === null }"
          @click="selectFilter(null)"
        >
          全部主题
        </button>
        <button
          v-for="cat in categories"
          :key="cat.id"
          type="button"
          class="pill"
          role="tab"
          :aria-selected="activeCategory === cat.id"
          :class="{ 'pill--active': activeCategory === cat.id }"
          @click="selectFilter(cat.id)"
        >
          {{ cat.name }}
        </button>
      </div>

      <ContentSkeleton v-if="loading && posts.length === 0" layout="list" />
      <EmptyState
        v-else-if="initialFailed"
        image="network"
        description="留言加载失败，请检查网络后重试"
        @retry="resetList(); loadMore()"
      />
      <List
        v-else
        v-model:loading="loading"
        v-model:error="failed"
        :finished="finished"
        :finished-text="posts.length ? '没有更多留言了' : ''"
        loading-text="加载中..."
        error-text="加载失败，点击重试"
        @load="loadMore"
      >
        <div v-if="posts.length" class="post-list">
          <article
            v-for="post in posts"
            :key="post.id"
            class="post"
            :class="{ 'post--replying': replyTarget?.id === post.id }"
          >
            <header class="post__head">
              <MemberAvatar :src="post.authorAvatarUrl" :name="post.authorName" :size="32" />
              <strong class="post__author">{{ post.authorName }}</strong>
              <span v-if="post.staff" class="mark">管理员</span>
              <span v-if="post.mine" class="mine">我</span>
              <span v-if="post.categoryName" class="post__tag">{{ post.categoryName }}</span>
              <time class="post__time" :datetime="post.createTime">{{ formatShortTime(post.createTime) }}</time>
            </header>

            <!-- 纯文本：插值输出，由 Vue 自动转义 -->
            <p class="post__body">{{ post.content }}</p>

            <div class="post__actions">
              <button
                type="button"
                class="reply-trigger"
                :aria-label="`回复 ${post.authorName} 的留言`"
                @click="startReply(post)"
              >
                <Icon name="chat-o" aria-hidden="true" />
                <span>{{ post.commentCount > 0 ? `回复 · ${post.commentCount}` : '回复' }}</span>
              </button>
            </div>

            <section v-if="post.comments.length" class="replies" aria-label="留言回复">
              <ol class="reply-list">
                <li v-for="reply in post.comments" :key="reply.id" class="reply">
                  <p class="reply__head">
                    <MemberAvatar :src="reply.authorAvatarUrl" :name="reply.authorName" :size="24" />
                    <strong>{{ reply.authorName }}</strong>
                    <span v-if="reply.staff" class="mark">管理员</span>
                    <span v-if="reply.mine" class="mine">我</span>
                    <time :datetime="reply.createTime">{{ formatShortTime(reply.createTime) }}</time>
                  </p>
                  <p class="reply__body">{{ reply.content }}</p>
                </li>
              </ol>
              <button
                v-if="post.commentCount > post.comments.length"
                type="button"
                class="more-replies"
                :disabled="expandingPostIds.has(post.id)"
                @click="loadAllComments(post)"
              >
                {{ expandingPostIds.has(post.id) ? '加载中...' : `展开其余 ${post.commentCount - post.comments.length} 条回复` }}
              </button>
            </section>
          </article>
        </div>

        <EmptyState
          v-else-if="finished"
          image="default"
          :description="activeCategory !== null ? '这个主题下还没有留言。' : '还没有校友留言，来写下第一条吧。'"
        >
          <Button v-if="activeCategory !== null" plain @click="selectFilter(null)">查看全部留言</Button>
        </EmptyState>
      </List>
    </div>
  </div>

  <!-- 底部固定输入栏：支持发表新留言与回复单条留言 -->
  <section
    class="dock"
    aria-label="发表留言或回复"
    :style="keyboardOffset ? { bottom: `${keyboardOffset}px` } : undefined"
  >
    <div class="dock__inner">
      <template v-if="auth.approved">
        <div v-if="replyTarget" class="dock__reply-banner">
          <p class="dock__reply-text">
            回复 <strong>{{ replyTarget.authorName }}</strong>：「{{ replyTarget.content }}」
          </p>
          <button type="button" class="dock__cancel" @click="cancelReply">取消回复</button>
        </div>

        <div v-else-if="categories.length" class="dock__tags" role="group" aria-label="选择留言主题">
          <span class="dock__tags-label">主题</span>
          <button
            v-for="cat in categories"
            :key="cat.id"
            type="button"
            class="dock__tag"
            :aria-pressed="selectedPostCategory === cat.id"
            :class="{ 'dock__tag--active': selectedPostCategory === cat.id }"
            @click="selectedPostCategory = cat.id"
          >
            {{ cat.name }}
          </button>
        </div>

        <form class="dock__form" @submit.prevent="submit">
          <div class="dock__field-wrap">
            <Field
              ref="composer"
              v-model="draft"
              type="textarea"
              rows="1"
              :autosize="{ minHeight: 24, maxHeight: 112 }"
              :maxlength="GUESTBOOK_MAX"
              show-word-limit
              :placeholder="composerPlaceholder"
              aria-label="留言或回复内容"
              :error-message="draftError"
              @update:model-value="draftError = ''"
            />
          </div>
          <Button
            class="dock__submit"
            type="primary"
            native-type="submit"
            :loading="posting"
            loading-text="发送中"
            :disabled="!draft.trim()"
          >
            {{ replyTarget ? '发送回复' : '发布留言' }}
          </Button>
        </form>
      </template>

      <div v-else-if="auth.me?.status === 'disabled'" class="dock__gate dock__gate--disabled" role="status">
        <p>{{ DISABLED_MESSAGE }}</p>
      </div>

      <div v-else class="dock__gate">
        <button
          type="button"
          class="dock__gate-input"
          @click="allowed('留言')"
        >
          {{ auth.loggedIn ? '认证审核通过后可发布留言与回复' : '登录后发表留言或参与回复…' }}
        </button>
        <Button class="dock__submit" type="primary" @click="allowed('留言')">
          {{ auth.loggedIn ? '认证状态' : '登录 / 认证' }}
        </Button>
      </div>
    </div>
  </section>

  <MemberGateSheet v-model:show="gate" :action="gateAction" />
</template>

<style scoped>
.guestbook-page {
  padding-bottom: calc(168px + env(safe-area-inset-bottom));
}

.board {
  max-width: 760px;
  padding-top: 20px;
}

.board__lead {
  margin: -14px 0 0;
  color: var(--ink2);
  font-size: var(--fs-sm);
}

.filters {
  display: flex;
  gap: 8px;
  margin: 20px 0 16px;
  padding: 4px 0;
  overflow-x: auto;
  scrollbar-width: none;
}

.filters::-webkit-scrollbar {
  display: none;
}

.pill {
  position: relative;
  flex: 0 0 auto;
  min-height: 36px;
  padding: 0 14px;
  border: 1px solid var(--line2);
  border-radius: var(--radius-pill);
  background: var(--paper);
  color: var(--ink2);
  font-size: var(--fs-sm);
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.2s, border-color 0.2s, color 0.2s;
}

/* 补足 44px 触控热区（docs/spec/design/mobile/README.md 第 3 节） */
.pill::after {
  content: "";
  position: absolute;
  inset: -4px 0;
}

.pill--active {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
  font-weight: 600;
}

.post-list {
  display: grid;
  gap: 12px;
}

.post {
  padding: 16px;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
  transition: border-color 0.2s, box-shadow 0.28s var(--ease-out), transform 0.28s var(--ease-out);
}

.post--replying {
  border-color: var(--accent);
}

.post__head,
.reply__head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 8px;
  margin: 0;
  font-size: var(--fs-sm);
}

.post__author {
  color: var(--ink);
  font-weight: 600;
}

.mark {
  color: var(--accent);
  font-size: var(--fs-xs);
  font-weight: 600;
}

.mine {
  color: var(--ochre);
  font-size: var(--fs-xs);
  font-weight: 600;
}

.post__tag {
  color: var(--ochre);
  font-size: var(--fs-xs);
  font-weight: 600;
}

.post__time,
.reply__head time {
  margin-left: auto;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.post__body {
  margin: 10px 0 0;
  color: var(--ink);
  font-size: var(--fs-base);
  line-height: 1.7;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.post__actions {
  display: flex;
  justify-content: flex-end;
  margin-top: 6px;
}

.reply-trigger {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-height: 44px;
  padding: 0 8px;
  border: none;
  background: none;
  color: var(--ink2);
  font-size: var(--fs-sm);
  font-weight: 500;
  cursor: pointer;
  transition: color 0.2s;
}

.reply-trigger .van-icon {
  font-size: 16px;
}

.replies {
  margin-top: 6px;
  padding: 10px 0 2px 14px;
  border-top: 1px solid var(--line);
  border-left: 2px solid var(--line2);
}

.reply-list {
  display: grid;
  gap: 10px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.reply__body {
  margin: 4px 0 0;
  color: var(--ink2);
  font-size: var(--fs-sm);
  line-height: 1.65;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}

.more-replies {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  margin-top: 4px;
  padding: 0;
  border: none;
  background: none;
  color: var(--accent);
  font-size: var(--fs-sm);
  font-weight: 600;
  cursor: pointer;
}

/* ---- 底部固定输入区 ---- */
.dock {
  position: fixed;
  inset: auto 0 0;
  z-index: 20;
  padding: 10px var(--gutter) calc(10px + env(safe-area-inset-bottom));
  background: var(--paper);
  border-top: 1px solid var(--line);
  box-shadow: 0 -4px 18px rgba(70, 45, 25, 0.06);
}

.dock__inner {
  max-width: 760px;
  margin-inline: auto;
}

.dock__reply-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 8px;
  padding: 4px 10px;
  border-radius: var(--r-md);
  background: var(--accent-soft);
}

.dock__reply-text {
  min-width: 0;
  margin: 0;
  overflow: hidden;
  color: var(--ink2);
  font-size: var(--fs-xs);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.dock__cancel {
  flex: none;
  min-height: 36px;
  padding: 0 8px;
  border: none;
  background: none;
  color: var(--accent);
  font-size: var(--fs-xs);
  font-weight: 600;
  cursor: pointer;
}

.dock__tags {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 8px;
  overflow-x: auto;
  scrollbar-width: none;
}

.dock__tags::-webkit-scrollbar {
  display: none;
}

.dock__tags-label {
  flex: none;
  color: var(--muted);
  font-size: var(--fs-xs);
}

.dock__tag {
  position: relative;
  flex: 0 0 auto;
  min-height: 30px;
  padding: 0 10px;
  border: 1px solid var(--line2);
  border-radius: var(--radius-pill);
  background: var(--paper);
  color: var(--ink2);
  font-size: var(--fs-xs);
  white-space: nowrap;
  cursor: pointer;
  transition: background-color 0.2s, border-color 0.2s, color 0.2s;
}

.dock__tag::after {
  content: "";
  position: absolute;
  inset: -7px 0;
}

.dock__tag--active {
  background: var(--accent);
  border-color: var(--accent);
  color: #fff;
  font-weight: 600;
}

.dock__form {
  display: flex;
  align-items: flex-end;
  gap: 10px;
}

.dock__field-wrap {
  flex: 1 1 auto;
  min-width: 0;
}

.dock__field-wrap :deep(.van-field) {
  padding: 8px 12px;
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
  background: var(--bg);
}

.dock__field-wrap :deep(.van-field::after) {
  display: none;
}

.dock__field-wrap :deep(textarea) {
  font-size: 16px;
  line-height: 1.5;
  color: var(--ink);
}

.dock__submit {
  flex: none;
  min-height: 44px;
  padding-inline: 16px;
}

.dock__gate {
  display: flex;
  align-items: center;
  gap: 10px;
}

.dock__gate--disabled {
  justify-content: center;
  min-height: 44px;
}

.dock__gate--disabled p {
  margin: 0;
  color: var(--muted);
  font-size: var(--fs-sm);
}

.dock__gate-input {
  flex: 1 1 auto;
  min-width: 0;
  min-height: 44px;
  padding: 0 14px;
  border: 1px solid var(--line2);
  border-radius: var(--r-md);
  background: var(--bg);
  color: var(--muted);
  font-size: var(--fs-sm);
  text-align: left;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  cursor: pointer;
}

@media (hover: hover) {
  .pill:not(.pill--active):hover,
  .dock__tag:not(.dock__tag--active):hover {
    border-color: var(--accent);
    color: var(--accent);
  }

  .post:hover {
    border-color: var(--line2);
    box-shadow: 0 8px 24px -12px rgba(70, 45, 25, 0.18);
  }

  .reply-trigger:hover {
    color: var(--accent);
  }

  .more-replies:hover,
  .dock__cancel:hover {
    color: var(--accent-d);
  }
}

@media (hover: hover) and (prefers-reduced-motion: no-preference) {
  .post:hover {
    transform: translateY(-2px);
  }
}

@media (min-width: 681px) {
  .post {
    padding: 20px 22px;
  }
}

@media (min-width: 1024px) {
  .board {
    padding-top: 32px;
  }
}
</style>
