<script setup lang="ts">
// 正式页脚（SPEC 第 1 节；一期需求 5.1；走查第一幕）：
// 展示品牌标识、校友会名称、关于我们/加入我们/联系我们/隐私政策链接、秘书处邮箱、公众号二维码（配置时）、版权行，
// 以及已配置的 ICP / 公安联网备案号（没有备案信息时不渲染备案行）。
import { computed, onMounted, ref } from 'vue'
import { siteApi, type SiteBrand, type SiteFooter } from '@/api/site'

let footerPromise: Promise<SiteFooter | null> | null = null

function loadFooter(): Promise<SiteFooter | null> {
  footerPromise ??= siteApi.footer().catch(() => {
    footerPromise = null
    return null
  })
  return footerPromise
}

const footer = ref<SiteFooter | null>(null)
const brand = ref<SiteBrand | null>(null)

const siteName = computed(() => brand.value?.siteName || 'SGAA 校友会')
const secretaryEmail = computed(() => brand.value?.secretaryEmail || '')
const qrUrl = computed(() => brand.value?.wechatQrUrl || null)
const icp = computed(() => footer.value?.icpNumber.trim() ?? '')
const psb = computed(() => footer.value?.psbNumber.trim() ?? '')
const year = new Date().getFullYear()

onMounted(async () => {
  const [f, b] = await Promise.all([
    loadFooter(),
    siteApi.brandCached().catch(() => null),
  ])
  footer.value = f
  brand.value = b
})
</script>

<template>
  <footer class="site-footer" aria-label="网站页脚">
    <div class="container site-footer__inner">
      <div class="site-footer__top">
        <div class="site-footer__brand">
          <img src="/rings.svg" alt="" width="28" height="28" />
          <div>
            <p class="site-footer__name">{{ siteName }}</p>
            <p v-if="secretaryEmail" class="site-footer__email">
              秘书处：
              <a :href="`mailto:${secretaryEmail}`">{{ secretaryEmail }}</a>
            </p>
          </div>
        </div>

        <nav class="site-footer__nav" aria-label="关于与条款">
          <RouterLink to="/about">关于我们</RouterLink>
          <RouterLink to="/join">加入我们</RouterLink>
          <RouterLink to="/contact">联系我们</RouterLink>
          <RouterLink to="/privacy">隐私政策</RouterLink>
        </nav>

        <div v-if="qrUrl" class="site-footer__qr">
          <img :src="qrUrl" :alt="`${siteName}公众号二维码`" width="64" height="64" loading="lazy" />
          <span>关注公众号</span>
        </div>
      </div>

      <div class="site-footer__bottom">
        <span class="site-footer__copy">© {{ year }} {{ siteName }}</span>
        <div v-if="icp || psb" class="site-footer__filing" aria-label="网站备案信息">
          <template v-if="icp">
            <a v-if="footer?.icpLink" class="site-footer__item" :href="footer.icpLink" target="_blank" rel="noopener noreferrer">{{ icp }}</a>
            <span v-else class="site-footer__item">{{ icp }}</span>
          </template>
          <template v-if="psb">
            <a v-if="footer?.psbLink" class="site-footer__item" :href="footer.psbLink" target="_blank" rel="noopener noreferrer">{{ psb }}</a>
            <span v-else class="site-footer__item">{{ psb }}</span>
          </template>
        </div>
      </div>
    </div>
  </footer>
</template>

<style scoped>
.site-footer {
  margin-top: auto;
  padding-block: var(--space-5) var(--space-3);
}

.site-footer__inner {
  border-top: 1px solid var(--line);
  padding-top: var(--space-5);
}

.site-footer__top {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-4);
}

.site-footer__brand {
  display: flex;
  align-items: center;
  gap: var(--space-3);
}

.site-footer__name {
  margin: 0;
  font-size: var(--fs-base);
  font-weight: 700;
  color: var(--ink);
}

.site-footer__email {
  margin: 2px 0 0;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.site-footer__email a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--ink2);
  text-decoration: none;
}

.site-footer__email a:hover {
  color: var(--accent-d);
  text-decoration: underline;
}

.site-footer__nav {
  display: flex;
  flex-wrap: wrap;
  gap: var(--space-1) var(--space-4);
}

.site-footer__nav a {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  font-size: var(--fs-sm);
  color: var(--ink2);
  text-decoration: none;
  transition: color 0.2s var(--ease-out);
}

.site-footer__nav a:hover {
  color: var(--accent-d);
  text-decoration: underline;
}

.site-footer__qr {
  display: flex;
  align-items: center;
  gap: var(--space-2);
  font-size: var(--fs-xs);
  color: var(--muted);
}

.site-footer__qr img {
  display: block;
  width: 64px;
  height: 64px;
  object-fit: contain;
  border: 1px solid var(--line);
  border-radius: 8px;
  background: var(--paper);
}

.site-footer__bottom {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: var(--space-1) var(--space-5);
  margin-top: var(--space-3);
  padding-top: var(--space-2);
  border-top: 1px solid var(--line);
}

.site-footer__copy {
  font-size: var(--fs-xs);
  color: var(--muted);
}

.site-footer__filing {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  column-gap: var(--space-5);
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
  .site-footer__top,
  .site-footer__bottom {
    flex-direction: column;
    align-items: flex-start;
  }

  .site-footer__filing {
    flex-direction: column;
    align-items: flex-start;
  }

  .site-footer__item {
    min-height: 36px;
    text-align: left;
  }

  a.site-footer__item {
    min-height: 44px;
  }
}

@media (prefers-reduced-motion: reduce) {
  .site-footer__nav a,
  a.site-footer__item {
    transition: none;
  }
}
</style>
