<script setup lang="ts">
// 显示临时密码（新建账号、重置密码后）。只显示这一次，关闭后无法再查看。
import { ElMessage } from 'element-plus'
import type { TempPassword } from '@/api/system'
import { formatTime } from '@/utils/labels'

const props = defineProps<{
  value: TempPassword | null
  title: string
  /** 提示文字；不传时用默认的“只显示这一次” */
  note?: string
}>()
const emit = defineEmits<{ close: [] }>()

async function copy() {
  if (!props.value) return
  try {
    await navigator.clipboard.writeText(props.value.tempPassword)
    ElMessage.success('已复制')
  } catch {
    ElMessage.warning('复制失败，请手动选中复制')
  }
}
</script>

<template>
  <el-dialog
    :model-value="value !== null"
    :title="title"
    width="min(440px, 92vw)"
    :close-on-click-modal="false"
    @close="emit('close')"
  >
    <template v-if="value">
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        :title="note ?? '临时密码只显示这一次，请当面或通过可靠渠道告知本人。'"
      />
      <dl class="temp">
        <dt>登录名</dt>
        <dd>{{ value.username }}</dd>
        <dt>临时密码</dt>
        <dd class="temp__password">
          <code>{{ value.tempPassword }}</code>
          <el-button size="small" @click="copy">复制</el-button>
        </dd>
        <dt>有效期至</dt>
        <dd>{{ formatTime(value.expiresAt) }}（登录后须修改密码）</dd>
      </dl>
    </template>
    <template #footer>
      <el-button type="primary" @click="emit('close')">我已记下</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>
.temp {
  display: grid;
  grid-template-columns: auto 1fr;
  gap: var(--space-3) var(--space-4);
  margin: var(--space-4) 0 0;
}

.temp dt {
  color: var(--text-muted);
}

.temp dd {
  margin: 0;
  color: var(--text-primary);
}

.temp__password {
  display: flex;
  align-items: center;
  gap: var(--space-3);
  flex-wrap: wrap;
}

.temp__password code {
  font-family: var(--font-num), monospace;
  font-size: var(--fs-md);
  letter-spacing: 0.05em;
  user-select: all;
}
</style>
