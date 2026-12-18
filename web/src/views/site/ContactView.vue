<script setup lang="ts">
// 联系我们（SPEC 4.9）：秘书处邮箱、公众号二维码、各分会联系人列表，取自站点设置。
import { onMounted, ref } from 'vue'
import { Button, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { siteApi, type SiteBrand } from '@/api/site'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'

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

async function copyEmail(email: string) {
  try {
    await navigator.clipboard.writeText(email)
    showToast('秘书处邮箱已复制')
  } catch {
    showToast(`请手动复制：${email}`)
  }
}

onMounted(load)
</script>

<template>
  <TopBar title="联系我们" />
  <article class="container brand-page">
    <div v-if="loading" class="brand-skeleton">
      <Skeleton :row="6" :animate="!reducedMotion" />
    </div>

    <EmptyState v-else-if="failed" image="network" @retry="load" />

    <template v-else-if="brand">
      <section class="brand-hero">
        <SectionHeading page title="联系我们" />
        <p class="brand-lead">
          如需修改认证姓名或毕业年份、咨询活动与分会联络，或对账号状态有疑问，欢迎通过以下方式联系秘书处。
        </p>
      </section>

      <div
        v-if="brand.secretaryEmail || brand.wechatQrUrl"
        class="contact-grid"
        :class="{ 'contact-grid--single': !brand.secretaryEmail || !brand.wechatQrUrl }"
      >
        <section v-if="brand.secretaryEmail" class="solid-panel" aria-labelledby="contact-sec-title">
          <h2 id="contact-sec-title" class="card-title">秘书处邮箱</h2>
          <p class="email-value">
            <a :href="`mailto:${brand.secretaryEmail}`" class="email-link">{{ brand.secretaryEmail }}</a>
          </p>
          <div class="card-actions">
            <Button size="small" plain @click="copyEmail(brand.secretaryEmail)">复制邮箱</Button>
          </div>
          <p class="card-tip">{{ brand.reviewEtaText || '一般在 1–2 个工作日内回复处理。' }}</p>
        </section>

        <section v-if="brand.wechatQrUrl" class="solid-panel qr-panel" aria-labelledby="contact-qr-title">
          <h2 id="contact-qr-title" class="card-title">校友会公众号</h2>
          <img :src="brand.wechatQrUrl" :alt="`${brand.siteName}公众号二维码`" class="qr-img" width="168" height="168" />
          <p class="card-tip">微信扫码或长按识别，关注公众号获取最新活动与通知。</p>
        </section>
      </div>

      <section v-if="brand.contact.chapters.length > 0" class="brand-section" aria-labelledby="contact-chapters-title">
        <h2 id="contact-chapters-title" class="section-title">各分会联系人</h2>
        <ul class="chapter-grid">
          <li v-for="(item, idx) in brand.contact.chapters" :key="`ch-${idx}`" class="solid-panel chapter-card">
            <h3 class="chapter-card__name">{{ item.name }}</h3>
            <p class="chapter-card__info">{{ item.contact }}</p>
          </li>
        </ul>
      </section>

      <div v-if="!brand.secretaryEmail && !brand.wechatQrUrl && brand.contact.chapters.length === 0" class="solid-panel">
        <EmptyState description="联络方式正在完善中，欢迎前往留言板与我们取得联系。">
          <Button type="primary" to="/guestbook">去校友留言板</Button>
        </EmptyState>
      </div>

      <section class="brand-cta" aria-label="相关页面">
        <Button plain to="/about">关于我们</Button>
        <Button plain to="/join">加入我们</Button>
        <Button plain to="/privacy">隐私政策</Button>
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
  margin: 0;
  max-width: 68ch;
  font-size: var(--fs-base);
  line-height: 1.75;
  color: var(--ink2);
}

.contact-grid {
  display: grid;
  gap: var(--space-4);
}

.solid-panel {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.card-title {
  margin: 0 0 var(--space-3);
  font: 700 var(--fs-lg)/1.35 var(--serif);
  color: var(--ink);
}

.email-value {
  margin: 0 0 var(--space-3);
}

.email-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-size: var(--fs-md);
  font-weight: 600;
  color: var(--accent);
  text-decoration: none;
  overflow-wrap: anywhere;
}

.email-link:hover {
  color: var(--accent-d);
  text-decoration: underline;
}

.card-actions {
  margin-bottom: var(--space-3);
}

.card-tip {
  margin: var(--space-2) 0 0;
  font-size: var(--fs-sm);
  color: var(--muted);
}

.qr-panel {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
}

.qr-img {
  display: block;
  width: 168px;
  height: 168px;
  object-fit: contain;
  border: 1px solid var(--line);
  border-radius: var(--r-md);
  background: var(--paper);
}

.brand-section {
  margin-top: var(--space-7);
}

.section-title {
  margin: 0 0 var(--space-4);
  font: 700 clamp(22px, 2.8vw, 30px)/1.3 var(--serif);
  color: var(--ink);
}

.chapter-grid {
  display: grid;
  gap: var(--space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.chapter-card__name {
  margin: 0 0 var(--space-2);
  font-size: var(--fs-md);
  font-weight: 700;
  color: var(--ink);
}

.chapter-card__info {
  margin: 0;
  font-size: var(--fs-sm);
  line-height: 1.7;
  color: var(--ink2);
  overflow-wrap: anywhere;
}

.brand-cta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  margin-top: var(--space-8);
}

@media (min-width: 681px) {
  .contact-grid,
  .chapter-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .contact-grid--single {
    grid-template-columns: minmax(0, 1fr);
  }
}
</style>
