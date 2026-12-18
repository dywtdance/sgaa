<script setup lang="ts">
// 关于我们（SPEC 4.9）：校友会简介、使命、组织架构、大事记，全部取自站点设置。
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

onMounted(load)
</script>

<template>
  <TopBar title="关于我们" />
  <article class="container brand-page">
    <div v-if="loading" class="brand-skeleton">
      <Skeleton :row="6" :animate="!reducedMotion" />
    </div>

    <EmptyState v-else-if="failed" image="network" @retry="load" />

    <template v-else-if="brand">
      <section class="brand-hero">
        <SectionHeading page :eyebrow="brand.siteName" :title="brand.slogan || '关于我们'" />
        <p class="brand-lead">
          {{ brand.intro || '校友会简介待秘书处在站点设置中补充。' }}
        </p>
      </section>

      <section class="brand-section" aria-labelledby="about-mission-title">
        <p class="eyebrow">使命与宗旨</p>
        <h2 id="about-mission-title" class="section-title">校友会使命</h2>
        <div class="solid-panel">
          <p class="panel-text">
            {{ brand.about.mission || '校友会使命内容待秘书处补充。' }}
          </p>
        </div>
      </section>

      <section class="brand-section" aria-labelledby="about-org-title">
        <p class="eyebrow">组织运行</p>
        <h2 id="about-org-title" class="section-title">组织架构</h2>
        <ul v-if="brand.about.orgStructure.length > 0" class="org-grid">
          <li v-for="(item, idx) in brand.about.orgStructure" :key="`org-${idx}`" class="solid-panel org-card">
            <h3 class="org-card__name">{{ item.name }}</h3>
            <p class="org-card__desc">{{ item.desc || '职责说明待补充。' }}</p>
          </li>
        </ul>
        <p v-else class="empty-note">组织架构信息待秘书处补充。</p>
      </section>

      <section class="brand-section" aria-labelledby="about-milestones-title">
        <p class="eyebrow">发展足迹</p>
        <h2 id="about-milestones-title" class="section-title">大事记</h2>
        <ol v-if="brand.about.milestones.length > 0" class="timeline">
          <li v-for="(item, idx) in brand.about.milestones" :key="`ms-${idx}`" class="timeline__item">
            <span class="timeline__year">{{ item.year }}</span>
            <p class="timeline__text">{{ item.text }}</p>
          </li>
        </ol>
        <p v-else class="empty-note">大事记记录待秘书处补充。</p>
      </section>

      <section class="brand-cta" aria-label="延伸入口">
        <Button type="primary" to="/join">了解如何加入</Button>
        <Button plain to="/contact">联系我们</Button>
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
  margin-bottom: var(--space-7);
}

.brand-lead {
  margin: 0;
  max-width: 68ch;
  font-size: var(--fs-md);
  line-height: 1.75;
  color: var(--ink2);
  white-space: pre-line;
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

.panel-text {
  margin: 0;
  font-size: var(--fs-base);
  line-height: 1.8;
  color: var(--ink2);
  white-space: pre-line;
}

.org-grid {
  display: grid;
  gap: var(--space-4);
  margin: 0;
  padding: 0;
  list-style: none;
}

.org-card__name {
  margin: 0 0 var(--space-2);
  font-size: var(--fs-md);
  font-weight: 700;
  color: var(--ink);
}

.org-card__desc {
  margin: 0;
  font-size: var(--fs-sm);
  line-height: 1.7;
  color: var(--ink2);
}

.timeline {
  display: grid;
  gap: var(--space-3);
  margin: 0;
  padding: 0;
  list-style: none;
}

.timeline__item {
  display: grid;
  grid-template-columns: minmax(72px, auto) minmax(0, 1fr);
  gap: var(--space-4);
  align-items: baseline;
  padding: var(--space-4) var(--space-5);
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-lg);
}

.timeline__year {
  font: 700 var(--fs-md)/1.4 var(--serif);
  color: var(--accent);
}

.timeline__text {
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

.brand-cta {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-3);
  margin-top: var(--space-8);
}

@media (min-width: 681px) {
  .org-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 420px) {
  .timeline__item {
    grid-template-columns: 1fr;
    gap: var(--space-1);
  }
}
</style>
