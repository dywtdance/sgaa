<script setup lang="ts">
// 隐私政策页（PHASE1_REQUIREMENTS 3.4、3.6；第 10 步任务单）：
// 不代写正式隐私条款。未确认正文时明确标示「待补充」；经校友会确认发布后，展示版本号、生效日期与后端白名单清洗后的正文。
import { onMounted, ref } from 'vue'
import { Button, Skeleton, showToast } from 'vant'
import { errorMessage } from '@/api/http'
import { siteApi, type PrivacyPolicy } from '@/api/site'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'

const reducedMotion = window.matchMedia('(prefers-reduced-motion: reduce)').matches

const loading = ref(true)
const failed = ref(false)
const policy = ref<PrivacyPolicy | null>(null)

async function load() {
  loading.value = true
  failed.value = false
  try {
    policy.value = await siteApi.privacy()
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
  <TopBar title="隐私政策" />
  <article class="container privacy-page">
    <div v-if="loading" class="privacy-skeleton">
      <Skeleton :row="6" :animate="!reducedMotion" />
    </div>

    <EmptyState v-else-if="failed" image="network" @retry="load" />

    <template v-else-if="policy">
      <SectionHeading page eyebrow="个人信息与隐私" title="隐私政策">
        <span v-if="policy.published && policy.version" class="status-pill status-pill--ok">
          版本 {{ policy.version }}
        </span>
      </SectionHeading>

      <template v-if="policy.published">
        <p v-if="policy.effectiveDate" class="privacy-meta">生效日期：{{ policy.effectiveDate }}</p>
        <!-- 正文在后端经 FileUrlCodec 与 RichTextSanitizer 白名单清洗，允许 v-html -->
        <div class="solid-panel rich-content privacy-body" v-html="policy.contentHtml" />
      </template>

      <section v-else class="solid-panel pending-box" role="status">
        <p class="pending-box__text">隐私政策正在完善中，如有疑问请联系秘书处。</p>
        <p v-if="policy.secretaryEmail" class="pending-box__contact">
          秘书处邮箱：
          <a :href="`mailto:${policy.secretaryEmail}`" class="contact-link">{{ policy.secretaryEmail }}</a>
        </p>
      </section>

      <div class="privacy-actions">
        <Button type="primary" to="/">返回首页</Button>
        <Button plain to="/contact">联系我们</Button>
      </div>
    </template>
  </article>
</template>

<style scoped>
.privacy-page {
  max-width: 820px;
  padding-block: var(--space-6) var(--space-8);
}

.privacy-skeleton {
  padding: var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 4px 12px;
  border-radius: var(--radius-pill);
  font-size: var(--fs-xs);
  font-weight: 600;
}

.status-pill--ok {
  color: var(--ok-text);
  background: var(--ok-bg);
}

.privacy-meta {
  margin: 0 0 var(--space-4);
  font-size: var(--fs-sm);
  color: var(--muted);
}

.solid-panel {
  padding: var(--space-6);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
  box-shadow: var(--sh1);
}

.privacy-body {
  max-width: none;
}

.pending-box {
  border-left: 3px solid var(--accent);
}

.pending-box__text {
  margin: 0;
  font-size: var(--fs-base);
  line-height: 1.8;
  color: var(--ink2);
}

.pending-box__contact {
  margin: var(--space-3) 0 0;
  font-size: var(--fs-sm);
  line-height: 1.7;
  color: var(--muted);
}

.contact-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--accent);
  font-weight: 600;
  text-decoration: none;
}

.contact-link:hover {
  color: var(--accent-d);
  text-decoration: underline;
}

.privacy-actions {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  margin-top: var(--space-6);
}
</style>
