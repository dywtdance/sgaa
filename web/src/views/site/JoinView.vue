<script setup lang="ts">
// 加入我们（SPEC 4.9）：认证条件、申请流程步骤、预计审核时长、会员权益和申请校友认证入口。
import { onMounted, ref } from 'vue'
import { Button, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { siteApi, type SiteBrand } from '@/api/site'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const loading = ref(true)
const failed = ref(false)
const brand = ref<SiteBrand | null>(null)

async function load() {
  loading.value = true
  failed.value = false
  try {
    brand.value = await siteApi.brand()
  } catch (e) {
    failed.value = true
    showToast(errorMessage(e))
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <TopBar title="加入我们" />
  <article class="container brand-page">
    <div v-if="loading" class="brand-skeleton">
      <Skeleton :row="6" :animate="!reducedMotion" />
    </div>

    <EmptyState v-else-if="failed" image="network" @retry="load" />

    <template v-else-if="brand">
      <section class="brand-hero">
        <SectionHeading page :eyebrow="brand.siteName" title="加入我们" />
        <p class="brand-lead">
          {{ brand.intro || '欢迎历届校友申请认证，参与校友会活动、文章互动与社区交流。' }}
        </p>
        <p class="eta-bar" role="note">
          <span class="eta-bar__label">预计审核时长</span>
          <span>{{ brand.reviewEtaText || '一般在 1–2 个工作日内完成审核' }}</span>
        </p>
      </section>

      <section class="brand-section" aria-labelledby="join-cond-title">
        <p class="eyebrow">身份要求</p>
        <h2 id="join-cond-title" class="section-title">认证条件</h2>
        <ul v-if="brand.join.conditions.length > 0" class="plain-list solid-panel">
          <li v-for="(item, idx) in brand.join.conditions" :key="`cond-${idx}`">{{ item }}</li>
        </ul>
        <p v-else class="empty-note">认证条件待秘书处补充。</p>
      </section>

      <section class="brand-section" aria-labelledby="join-steps-title">
        <p class="eyebrow">认证指引</p>
        <h2 id="join-steps-title" class="section-title">申请流程</h2>
        <ol v-if="brand.join.steps.length > 0" class="step-grid">
          <li v-for="(step, idx) in brand.join.steps" :key="`step-${idx}`" class="solid-panel step-card">
            <span class="step-card__num">{{ String(idx + 1).padStart(2, '0') }}</span>
            <p class="step-card__text">{{ step }}</p>
          </li>
        </ol>
        <p v-else class="empty-note">申请流程步骤待秘书处补充。</p>
      </section>

      <section class="brand-section" aria-labelledby="join-benefits-title">
        <p class="eyebrow">社区服务</p>
        <h2 id="join-benefits-title" class="section-title">会员权益</h2>
        <ul v-if="brand.join.benefits.length > 0" class="plain-list solid-panel">
          <li v-for="(item, idx) in brand.join.benefits" :key="`ben-${idx}`">{{ item }}</li>
        </ul>
        <p v-else class="empty-note">会员权益说明待秘书处补充。</p>
      </section>

      <section class="solid-panel join-cta" aria-label="校友认证入口">
        <template v-if="!auth.loggedIn">
          <h2 class="join-cta__title">准备好加入校友大家庭了吗？</h2>
          <p class="join-cta__desc">使用网站账号提交认证申请，无需先关联微信，通过审核后即可报名活动并参与互动。</p>
          <div class="join-cta__actions">
            <Button type="primary" to="/apply">申请校友认证</Button>
            <Button plain to="/login">已有账号，去登录</Button>
          </div>
        </template>
        <template v-else-if="auth.me?.status === 'approved'">
          <h2 class="join-cta__title">您已是认证会员</h2>
          <p class="join-cta__desc">可在个人中心查看我的报名、收藏、留言与资料设置。</p>
          <div class="join-cta__actions">
            <Button type="primary" to="/me">进入个人中心</Button>
            <Button plain to="/events">浏览校友活动</Button>
          </div>
        </template>
        <template v-else-if="auth.me?.status === 'rejected'">
          <h2 class="join-cta__title">认证申请未通过</h2>
          <p class="join-cta__desc">{{ auth.me.rejectReason ? `原因：${auth.me.rejectReason}` : '请根据提示完善资料后重新提交。' }}</p>
          <div class="join-cta__actions">
            <Button type="primary" to="/apply">修改后重新提交</Button>
          </div>
        </template>
        <template v-else-if="auth.me?.status === 'disabled'">
          <h2 class="join-cta__title">账号已停用</h2>
          <p class="join-cta__desc">如有疑问请联系秘书处{{ brand.secretaryEmail ? `（${brand.secretaryEmail}）` : '' }}。</p>
          <div class="join-cta__actions">
            <Button plain to="/contact">联系我们</Button>
          </div>
        </template>
        <template v-else>
          <h2 class="join-cta__title">认证申请审核中</h2>
          <p class="join-cta__desc">您的认证资料已提交，秘书处审核完成后会通过站内通知告知结果。</p>
          <div class="join-cta__actions">
            <Button type="primary" to="/me">查看审核进度</Button>
          </div>
        </template>
      </section>
    </template>
  </article>
</template>

<style scoped>
.brand-page {
  max-width: 960px;
  padding-block: var(--space-6) var(--space-8);
}

.brand-skeleton {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.brand-hero {
  margin-bottom: var(--space-6);
}

.brand-lead {
  margin: 0 0 var(--space-4);
  max-width: 68ch;
  font-size: var(--fs-md);
  line-height: 1.75;
  color: var(--ink2);
}

.eta-bar {
  display: inline-flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--space-2) var(--space-3);
  margin: 0;
  padding: var(--space-3) var(--space-4);
  background: var(--paper);
  border: 1px solid var(--line);
  border-left: 3px solid var(--accent);
  border-radius: var(--r-md);
  font-size: var(--fs-sm);
  color: var(--ink2);
}

.eta-bar__label {
  font-weight: 700;
  color: var(--ink);
}

.brand-section {
  margin-top: var(--space-7);
}

.section-title {
  margin: 0 0 var(--space-4);
  font: 700 clamp(22px, 2.8vw, 30px)/1.3 var(--serif);
  color: var(--ink);
}

.solid-panel {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.plain-list {
  display: grid;
  gap: var(--space-3);
  margin: 0;
  padding-left: calc(var(--space-5) + var(--space-4));
  font-size: var(--fs-base);
  line-height: 1.75;
  color: var(--ink2);
}

.step-grid {
  display: grid;
  gap: var(--space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.step-card {
  display: flex;
  align-items: flex-start;
  gap: var(--space-4);
}

.step-card__num {
  flex: none;
  font: 700 var(--fs-lg)/1.2 var(--serif);
  color: var(--accent);
}

.step-card__text {
  margin: 0;
  font-size: var(--fs-base);
  line-height: 1.7;
  color: var(--ink2);
}

.empty-note {
  margin: 0;
  font-size: var(--fs-sm);
  color: var(--muted);
}

.join-cta {
  margin-top: var(--space-8);
}

.join-cta__title {
  margin: 0 0 var(--space-2);
  font: 700 var(--fs-lg)/1.35 var(--serif);
  color: var(--ink);
}

.join-cta__desc {
  margin: 0 0 var(--space-4);
  font-size: var(--fs-sm);
  line-height: 1.7;
  color: var(--ink2);
}

.join-cta__actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
}

@media (min-width: 681px) {
  .step-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
</style>
