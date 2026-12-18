<script setup lang="ts">
// 只在 Vite 开发环境注册，所有样例均为虚构数据。
import { ref } from 'vue'
import { Button } from 'vant'
import BaseCard from '@/components/BaseCard.vue'
import BottomSheet from '@/components/BottomSheet.vue'
import ContentList from '@/components/ContentList.vue'
import ContentSkeleton from '@/components/ContentSkeleton.vue'
import EmptyState from '@/components/EmptyState.vue'
import SectionHeading from '@/components/SectionHeading.vue'
import TopBar from '@/components/TopBar.vue'

const open = ref(false)
const states = ['列表', '详情', '活动', '空白', '断网', '分页'] as const
const state = ref<typeof states[number]>('列表')
const loading = ref(false)
const error = ref(false)
const page = ref(0)

function select(item: typeof states[number]) {
  if (state.value === item) return
  state.value = item
  page.value = 0
  error.value = false
}

function load() {
  // 第二页首次失败，供检查分页重试时首屏内容是否保留。
  page.value++
  error.value = page.value === 2
  loading.value = false
}
</script>

<template>
  <TopBar title="组件样例" />
  <div class="container samples">
    <SectionHeading eyebrow="虚构数据 · 样例" title="校友重逢" page />
    <div class="cards">
      <BaseCard action @click="open = true">
        <strong>慢慢走过木棉路</strong>
        春日来信 · 林小样
      </BaseCard>
      <BaseCard action event featured @click="open = true">
        <template #date>04 月<b>18</b></template>
        <strong>春日校园漫步</strong>
        上午九点 · 木棉广场
      </BaseCard>
      <BaseCard class="photo">
        <template #caption>暮色中的北江 · 练习插图</template>
      </BaseCard>
    </div>
    <div class="buttons">
      <Button type="primary" @click="open = true">打开面板</Button>
      <Button disabled>暂不可用</Button>
    </div>

    <SectionHeading title="加载与反馈" />
    <div class="buttons states">
      <Button v-for="item in states" :key="item" :aria-pressed="state === item"
        :type="state === item ? 'primary' : 'default'" @click="select(item)">
        {{ item }}
      </Button>
    </div>
    <ContentSkeleton v-if="state === '列表'" />
    <ContentSkeleton v-else-if="state === '详情'" layout="detail" />
    <ContentSkeleton v-else-if="state === '活动'" layout="event" />
    <EmptyState v-else-if="state === '空白'" />
    <EmptyState v-else-if="state === '断网'" image="network" @retry="state = '列表'" />
    <ContentList v-else v-model:loading="loading" v-model:error="error" :empty="!page" :finished="page === 3" @load="load">
      <BaseCard v-if="page">第一封来信</BaseCard>
      <BaseCard v-if="page === 3">第二封来信</BaseCard>
    </ContentList>
    <BottomSheet v-model:show="open" title="组件样例">
      <p>这里展示的是虚构的校友故事和活动。</p>
      <template #footer><Button block type="primary" @click="open = false">返回样例</Button></template>
    </BottomSheet>
  </div>
</template>

<style scoped>
.samples {
  padding-block: 32px;
}

.cards {
  display: grid;
  gap: 16px;
  grid-template-columns: repeat(auto-fit, minmax(min(100%, 280px), 1fr));
}

@media (min-width: 681px) and (max-width: 1023px) {
  .cards {
    grid-template-columns: repeat(2, 1fr);
  }

  .photo {
    grid-column: 1 / -1;
  }
}

.buttons {
  display: flex;
  gap: 10px;
  flex-wrap: wrap;
  margin: 20px 0 32px;
}

@media (max-width: 680px) {
  .states {
    display: grid;
    grid-template-columns: repeat(3, 1fr);
  }
}

strong, b {
  display: block;
  font: 700 var(--fs-xl)/1.4 var(--serif);
}

strong {
  margin-bottom: 6px;
  font-size: var(--fs-lg);
}

.photo {
  min-height: 164px;
  background:
    radial-gradient(ellipse at 0 145%, #291f23 0 60%, transparent 61%),
    radial-gradient(ellipse at 96% 120%, #78422e 0 58%, transparent 59%),
    radial-gradient(circle at 35% 34%, #ffedbf 0 20px, transparent 21px),
    linear-gradient(#e49d73, #ffe4b0);
}
</style>
