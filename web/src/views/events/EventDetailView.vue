<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { Button, Icon, showConfirmDialog, showToast } from 'vant'
import { eventsApi, type EventDetail } from '@/api/events'
import { ApiError, ErrorCodes, errorMessage } from '@/api/http'
import MemberGateSheet from '@/components/article/MemberGateSheet.vue'
import ShareActions from '@/components/article/ShareActions.vue'
import BottomSheet from '@/components/BottomSheet.vue'
import ContentSkeleton from '@/components/ContentSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import PhotoLightbox from '@/components/PhotoLightbox.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'
import { useNotificationStore } from '@/stores/notifications'

const auth = useAuthStore()
const notifications = useNotificationStore()
const route = useRoute()
const detail = ref<EventDetail>()
const event = computed(() => detail.value?.event)
const receipt = computed(() => detail.value?.registration)
const remaining = computed(() => event.value?.capacity ? event.value.capacity - event.value.registeredCount : null)
const canCancel = computed(() => receipt.value && !receipt.value.checkedIn && event.value?.phase !== 'ended')
const gate = ref(false)
const sheet = ref(false)
const busy = ref(false)
const failure = ref<'network' | 'error'>()
const photo = ref(0)
const lightbox = ref(false)
const share = ref<InstanceType<typeof ShareActions>>()
const form = reactive({ name: '', phone: '', attendees: '1', remark: '' })
const issue = ref('')
let generation = 0

function time(value: string) {
  return value.slice(0, 16).replace('T', ' ')
}

async function load() {
  const current = ++generation
  failure.value = undefined
  try {
    const result = await eventsApi.detail(Number(route.params.id))
    if (current === generation) detail.value = result
  } catch (e) {
    if (current !== generation) return
    detail.value = undefined
    failure.value = e instanceof ApiError && e.status === 404 ? 'error' : 'network'
  }
}

watch([() => route.params.id, () => auth.me?.id], () => {
  detail.value = undefined
  sheet.value = gate.value = lightbox.value = false
  void load()
}, { immediate: true })

function begin() {
  if (auth.me?.status === 'disabled') {
    showToast('账号已停用，请联系秘书处')
  } else if (!auth.approved) {
    gate.value = true
  } else {
    Object.assign(form, { name: auth.me?.realName ?? '', phone: '', attendees: '1', remark: '' })
    issue.value = ''
    sheet.value = true
  }
}

function submit() {
  if (form.name.trim().length < 2) issue.value = '请填写 2–20 字的报名人姓名'
  else if (!/^1[3-9]\d{9}$/.test(form.phone.trim())) issue.value = '请输入 11 位中国大陆手机号'
  else if (!/^[1-5]$/.test(form.attendees)) issue.value = '报名人数需为 1–5 的整数'
  else if (remaining.value !== null && Number(form.attendees) > remaining.value) {
    issue.value = '仅剩 ' + remaining.value + ' 席，请调整人数'
  } else void change(false)
}

async function change(cancel: boolean) {
  if (!event.value || busy.value) return
  const id = event.value.id
  if (cancel && !(await showConfirmDialog({
    title: '取消报名',
    message: '将释放本次报名的 ' + receipt.value?.attendees + ' 个名额，重新报名时需有余位。',
    confirmButtonText: '确认取消报名',
    cancelButtonText: '保留报名',
  }).catch(() => false))) return
  if (id !== event.value?.id) return
  busy.value = true
  issue.value = ''
  try {
    if (cancel) await eventsApi.cancel(id)
    else await eventsApi.register(id, { ...form, attendees: Number(form.attendees) })
    sheet.value = false
    showToast(cancel ? '已取消报名' : '报名成功')
    void notifications.refresh(true)
    await load()
  } catch (e) {
    if (e instanceof ApiError && (e.status === 401 || e.code === ErrorCodes.MEMBER_NOT_APPROVED)) {
      sheet.value = false
      gate.value = true
    } else if (e instanceof ApiError && [403, 404, 409].includes(e.status)) {
      sheet.value = false
      showToast(errorMessage(e))
      await load()
    } else if (cancel) showToast(errorMessage(e))
    else issue.value = errorMessage(e)
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <template v-if="detail && event">
    <TopBar title="活动详情" :cover-height="190">
      <template #right>
        <button class="icon-button" type="button" aria-label="分享" @click="share?.open()">
          <Icon name="share-o" />
        </button>
      </template>
    </TopBar>
    <div class="cover">
      <img v-if="detail.cover" :src="detail.cover.url" alt="" />
      <span v-else aria-hidden="true">{{ event.startTime.slice(5, 10).replace('-', ' · ') }}</span>
    </div>
    <article class="container event-body">
      <p class="eyebrow">
        {{ event.categoryName || '校友活动' }} · {{ event.phaseText }}
        <span v-if="event.phase !== 'ended'"> · {{ event.started ? '活动进行中' : '活动未开始' }}</span>
      </p>
      <h2>{{ event.title }}</h2>
      <ul>
        <li><Icon name="clock-o" />{{ time(event.startTime) }} 至
          {{ event.startTime.slice(0, 10) === event.endTime.slice(0, 10) ? event.endTime.slice(11, 16) : time(event.endTime) }}</li>
        <li><Icon name="location-o" />{{ event.location || '地点待定' }}</li>
        <li><Icon name="friends-o" />
          <div class="seats">
            已报名 {{ event.registeredCount }} 人 · {{ event.capacity ? '限 ' + event.capacity + ' 人' : '不限名额' }}
            <progress v-if="event.capacity" :value="event.registeredCount" :max="event.capacity" aria-label="名额使用情况" />
          </div>
        </li>
        <li><Icon name="calendar-o" />报名截止 {{ time(event.regDeadline) }}</li>
      </ul>
      <div v-if="receipt" class="receipt" role="status">
        <strong>报名凭证 · {{ receipt.attendees }} 人 · {{ receipt.checkedIn ? '已签到' : '已报名' }}</strong>
        <div>编号 {{ receipt.id }}　{{ time(receipt.createTime) }}</div>
      </div>
      <div v-if="event.summary || detail.content" class="rich-content">
        <h3>活动介绍</h3>
        <p v-if="event.summary">{{ event.summary }}</p>
        <p v-if="detail.content">{{ detail.content }}</p>
      </div>
      <template v-if="detail.photos.length || detail.articles.length">
        <h3>活动回顾</h3>
        <div class="photos">
          <button v-for="(p, i) in detail.photos" :key="p.id" type="button" @click="photo = i; lightbox = true">
            <img :src="p.thumbUrl" :alt="p.title" loading="lazy" />
          </button>
        </div>
        <PhotoLightbox v-model:index="photo" :photos="detail.photos" :open="lightbox" @close="lightbox = false" />
        <RouterLink v-for="a in detail.articles" :key="a.id" class="article-link" :to="'/articles/' + a.id">
          {{ a.title }} <Icon name="arrow" />
        </RouterLink>
      </template>
    </article>
    <footer>
      <div class="container actions">
        <div>
          <strong>{{ remaining === null ? '不限名额' : '剩余 ' + remaining + ' 席' }}</strong>
          <div>{{ receipt ? (receipt.checkedIn ? '已签到' : '已报名 ' + receipt.attendees + ' 人') :
            event.phase === 'open' ? '每次最多 5 人' : event.phaseText }}</div>
        </div>
        <Button v-if="canCancel" :loading="busy" @click="change(true)">已报名 · 取消报名</Button>
        <Button v-else-if="receipt" disabled>{{ receipt.checkedIn ? '已签到' : event.phaseText }}</Button>
        <Button v-else type="primary" :disabled="event.phase !== 'open'" :loading="busy" @click="begin">
          {{ event.phase === 'open' ? '立即报名' : event.phaseText }}
        </Button>
      </div>
    </footer>
    <BottomSheet v-model:show="sheet" title="活动报名">
      <form id="event-register" @submit.prevent="submit">
        <label>报名人姓名<input v-model.trim="form.name" maxlength="20" autocomplete="name" /></label>
        <label>联系电话<input v-model.trim="form.phone" type="tel" maxlength="11" autocomplete="tel" placeholder="11 位中国大陆手机号" /></label>
        <label>报名人数<input v-model="form.attendees" inputmode="numeric" placeholder="1–5 人" /></label>
        <label>备注（选填）<textarea v-model="form.remark" maxlength="200" rows="2" /></label>
        <p v-if="issue" role="alert">{{ issue }}</p>
      </form>
      <template #footer>
        <Button block type="primary" form="event-register" native-type="submit" :loading="busy">确认提交报名</Button>
      </template>
    </BottomSheet>
    <MemberGateSheet v-model:show="gate" action="报名活动" />
    <ShareActions ref="share" :path="'/event/' + event.id" :title="event.title" :summary="event.summary"
      :cover="detail.cover?.url" />
  </template>
  <template v-else>
    <TopBar title="活动详情" />
    <EmptyState v-if="failure" :image="failure" @retry="load" />
    <ContentSkeleton v-else layout="event" />
  </template>
</template>

<style scoped>
.cover {
  height: 190px;
  display: grid;
  place-items: center;
  background: linear-gradient(115deg, var(--accent-d), var(--accent) 55%, var(--ochre));
  color: var(--paper);
  font: 700 48px/1 var(--serif);
}
.cover span { padding-top: 36px; letter-spacing: .08em; }
.cover img, .photos img { display: block; width: 100%; height: 100%; object-fit: cover; }
.cover img { height: 190px; }
.event-body, .actions { max-width: 720px; }
.event-body { padding: 24px 0 calc(120px + env(safe-area-inset-bottom)); }
.eyebrow { flex-wrap: wrap; letter-spacing: normal; gap: 6px; }
h2, h3 { margin: 0; font: 700 clamp(26px, 3.4vw, 38px)/1.3 var(--serif); }
h3 { margin-block: 24px 12px; font-size: var(--fs-lg); }
ul { display: grid; gap: 14px; padding-block: 22px; border-bottom: 1px solid var(--line2); }
li { display: flex; gap: 12px; color: var(--ink2); }
li .van-icon { color: var(--accent); font-size: 20px; margin-top: 3px; }
.seats { flex: 1; }
progress { display: block; appearance: none; margin-top: 8px; height: 6px; width: 100%; border: 0;
  background: var(--line); border-radius: 4px; overflow: hidden; }
progress::-webkit-progress-bar { background: var(--line); }
progress::-webkit-progress-value { background: var(--accent); }
progress::-moz-progress-bar { background: var(--accent); }
.rich-content p { white-space: pre-wrap; margin: 12px 0; }
.receipt { margin-top: 20px; padding: 14px 16px; border-left: 3px solid var(--accent); background: var(--accent-soft); }
.photos { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: 8px; }
.photos button { aspect-ratio: 1.4; padding: 0; border: none; cursor: pointer; overflow: hidden; border-radius: var(--r-md); }
.article-link { display: flex; justify-content: space-between; align-items: center; padding: 14px;
  margin-top: 12px; border-radius: var(--r-md); background: var(--paper); color: var(--ink); box-shadow: var(--sh1); }
footer { position: fixed; z-index: 9; inset: auto 0 0; background: var(--paper); border-top: 1px solid var(--line);
  padding: 10px 0 calc(10px + env(safe-area-inset-bottom)); }
.actions { display: flex; align-items: center; justify-content: space-between; gap: 8px; color: var(--muted); font-size: var(--fs-sm); }
.actions strong { color: var(--accent); font-size: var(--fs-md); }
.actions .van-button { min-width: 44%; }
form, label { display: grid; gap: 6px; }
form { gap: 12px; }
input, textarea { width: 100%; padding: 8px 12px; min-height: 44px; border: 1px solid var(--line2);
  border-radius: var(--r-md); background: var(--paper); font-size: 16px; color: var(--ink);
  transition: border-color .2s, box-shadow .2s; }
input:focus-visible, textarea:focus-visible { outline: none; border-color: var(--accent);
  box-shadow: 0 0 0 3px rgba(179, 54, 31, .15); }
[role="alert"] { color: var(--accent); margin: 0; }
</style>
