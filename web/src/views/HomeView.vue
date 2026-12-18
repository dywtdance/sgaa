<script setup lang="ts">
import { Button, Icon } from 'vant'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
</script>

<template>
  <section class="container home">
    <div class="glass-hero">
      <p class="eyebrow">欢迎回家 · 韶关学院校友会</p>
      <h1>北江由此出发，<br />你也是。<em>欢迎回家。</em></h1>
      <p class="lead">浈江与武江在韶关汇成北江。<br />一届届校友从丹霞山下走向各地。</p>
      <div class="actions">
        <template v-if="auth.loggedIn">
          <Button type="primary" to="/me">我的主页</Button>
          <Button to="/guestbook">校友留言板</Button>
        </template>
        <template v-else>
          <Button type="primary" to="/apply">
            申请校友认证 <Icon name="arrow" aria-hidden="true" />
          </Button>
          <Button to="/login">账号登录</Button>
          <Button to="/guestbook">校友留言板</Button>
        </template>
      </div>
    </div>
  </section>
</template>

<style scoped>
.home {
  display: flex;
  align-items: center;
  padding-block: var(--section-gap);
  min-height: min(840px, 100svh - var(--top-bar) - var(--safe-top) - var(--tab-bar) - env(safe-area-inset-bottom) - 16px);
}

.glass-hero {
  max-width: 700px;
  padding: 28px 24px;
}

h1 {
  margin: 0;
  font: 700 clamp(36px, 6vw, 64px)/1.18 var(--serif);
}

em {
  font-style: normal;
  color: var(--accent);
  white-space: nowrap;
}

.lead {
  max-width: 30em;
  text-wrap: pretty;
  margin: 22px 0 26px;
  font-size: var(--fs-md);
  color: var(--ink2);
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

@media (max-width: 380px) {
  .glass-hero {
    padding: 24px 16px;
  }
}

@media (max-width: 340px) {
  .lead br {
    display: none;
  }
}

@media (max-width: 360px) {
  .actions .van-button {
    padding-inline: 12px;
  }
}

@media (min-width: 681px) {
  .glass-hero {
    padding: 44px 44px 36px;
  }

  .actions .van-button {
    padding-inline: 22px;
  }
}
</style>
