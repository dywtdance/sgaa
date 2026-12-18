<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { siteApi, type SiteFooter } from '@/api/site'

// 备案信息整个会话只取一次：后端缓存 5 分钟，后台改了以后刷新页面即可看到。
// 取不到（接口出错、还没备案）时整块不渲染，不占位、不报错。
let cached: Promise<SiteFooter | null> | null = null

function loadFooter(): Promise<SiteFooter | null> {
  cached ??= siteApi.footer().catch(() => {
    cached = null
    return null
  })
  return cached
}

const footer = ref<SiteFooter | null>(null)
const icp = computed(() => footer.value?.icpNumber.trim() ?? '')
const psb = computed(() => footer.value?.psbNumber.trim() ?? '')

onMounted(async () => {
  footer.value = await loadFooter()
})
</script>

<template>
  <footer v-if="icp || psb" class="site-footer" aria-label="网站备案信息">
    <div class="container site-footer__inner">
      <template v-if="icp">
        <a v-if="footer?.icpLink" class="site-footer__item" :href="footer.icpLink" target="_blank" rel="noopener noreferrer">{{ icp }}</a>
        <span v-else class="site-footer__item">{{ icp }}</span>
      </template>
      <template v-if="psb">
        <a v-if="footer?.psbLink" class="site-footer__item" :href="footer.psbLink" target="_blank" rel="noopener noreferrer">{{ psb }}</a>
        <span v-else class="site-footer__item">{{ psb }}</span>
      </template>
    </div>
  </footer>
</template>

<style scoped>
.site-footer {
  margin-top: auto;
  padding-block: var(--space-4) var(--space-2);
}

.site-footer__inner {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  column-gap: var(--space-6);
  border-top: 1px solid var(--line);
  padding-top: var(--space-2);
}

/* 13px 辅助文字；链接整行高 44px，满足手机触控热区 */
.site-footer__item {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-size: var(--fs-xs);
  line-height: 1.5;
  color: var(--muted);
  text-align: center;
  overflow-wrap: anywhere;
}

a.site-footer__item {
  text-decoration: none;
  transition: color 0.2s var(--ease-out);
}

a.site-footer__item:hover {
  color: var(--accent-d);
  text-decoration: underline;
}

@media (max-width: 680px) {
  .site-footer__inner {
    flex-direction: column;
    align-items: center;
  }

  .site-footer__item {
    min-height: 36px;
  }

  a.site-footer__item {
    min-height: 44px;
  }
}

@media (prefers-reduced-motion: reduce) {
  a.site-footer__item {
    transition: none;
  }
}
</style>
