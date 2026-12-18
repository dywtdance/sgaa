<script setup lang="ts">
// 认证提示面板（SPEC 4.3、AGENTS.md 3.2）：游客、待审核、已驳回的会员点点赞、收藏、评论时弹出，
// 给出登录与校友认证入口。已停用的账号不弹面板，只提示联系秘书处（由调用方处理）。
// 前端只负责引导，真正的拒绝在后端（401 / 40301 / 40302）。
import { computed } from 'vue'
import { Button } from 'vant'
import { useRoute } from 'vue-router'
import BottomSheet from '@/components/BottomSheet.vue'
import { useAuthStore } from '@/stores/auth'

defineProps<{ action: string }>()
const show = defineModel<boolean>('show', { required: true })
const auth = useAuthStore()
const route = useRoute()
const status = computed(() => auth.me?.status ?? null)
</script>

<template>
  <BottomSheet v-model:show="show" title="认证校友可用">
    <p v-if="status === 'pending'" class="text">
      你的认证申请正在审核，秘书处审核通过后即可{{ action }}。结果会通过站内通知告诉你。
    </p>
    <p v-else-if="status === 'rejected'" class="text">
      你的认证申请未通过，修改资料重新提交，审核通过后即可{{ action }}。
    </p>
    <p v-else class="text">{{ action }}仅对认证校友开放。已有账号请登录；还没有账号，可以直接申请校友认证。</p>
    <div class="actions">
      <template v-if="status === 'pending'">
        <Button block type="primary" to="/me" @click="show = false">查看认证进度</Button>
      </template>
      <template v-else-if="status === 'rejected'">
        <Button block type="primary" to="/apply" @click="show = false">修改资料重新提交</Button>
      </template>
      <template v-else>
        <Button block type="primary" to="/apply" @click="show = false">申请校友认证</Button>
        <Button block :to="{ name: 'login', query: { redirect: route.fullPath } }" @click="show = false">
          已有账号，去登录
        </Button>
      </template>
    </div>
  </BottomSheet>
</template>

<style scoped>
.text {
  margin: 0 0 16px;
  color: var(--ink2);
}

.actions {
  display: grid;
  gap: 12px;
}
</style>
