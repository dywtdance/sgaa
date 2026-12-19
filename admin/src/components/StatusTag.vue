<script setup lang="ts">
// 全后台统一的业务状态胶囊：低饱和暖色底 + 6px 状态圆点（DESIGN.md 2.2：状态徽章只用于会变化的状态）。
// 用法：<StatusTag :status="row.status" />；同一编码在不同业务里叫法不同时传 label 覆盖文字，
// 需要换色调时传 tone。未登记的编码按中性灰显示原文。
import { computed } from 'vue'

export type StatusTone = 'ok' | 'warn' | 'danger' | 'info' | 'off' | 'brand'

const props = defineProps<{
  status: string
  label?: string
  tone?: StatusTone
}>()

const PRESETS: Record<string, [StatusTone, string]> = {
  enabled: ['ok', '启用'],
  disabled: ['off', '已停用'],
  published: ['ok', '已上架'],
  unpublished: ['off', '未上架'],
  draft: ['off', '草稿'],
  pending: ['warn', '待审核'],
  approved: ['ok', '已通过'],
  rejected: ['danger', '已驳回'],
  hidden: ['danger', '已下架'],
  reviewed: ['off', '已复核'],
  open: ['ok', '报名中'],
  full: ['warn', '名额已满'],
  deadline: ['info', '报名已截止'],
  closed: ['warn', '手动截止'],
  ended: ['off', '已结束'],
  pinned: ['brand', '置顶'],
}

const preset = computed(() => PRESETS[props.status])
const tone = computed<StatusTone>(() => props.tone ?? preset.value?.[0] ?? 'off')
const text = computed(() => props.label ?? preset.value?.[1] ?? props.status)
</script>

<template>
  <span class="status-tag" :class="`status-tag--${tone}`">
    <span class="status-tag__dot" aria-hidden="true" />{{ text }}
  </span>
</template>

<style scoped>
.status-tag {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 10px 0 8px;
  border-radius: 999px;
  font-size: var(--fs-xs);
  font-weight: 500;
  line-height: 1;
  white-space: nowrap;
  vertical-align: middle;
}

.status-tag__dot {
  flex: none;
  width: 6px;
  height: 6px;
  border-radius: 50%;
}

.status-tag--ok { color: var(--ok-text); background: var(--ok-bg); }
.status-tag--ok .status-tag__dot { background: var(--ok-dot); }
.status-tag--warn { color: var(--warn-text); background: var(--warn-bg); }
.status-tag--warn .status-tag__dot { background: var(--warn-dot); }
.status-tag--danger { color: var(--danger-text); background: var(--danger-bg); }
.status-tag--danger .status-tag__dot { background: var(--danger-dot); }
.status-tag--info { color: var(--info-text); background: var(--info-bg); }
.status-tag--info .status-tag__dot { background: var(--info-dot); }
.status-tag--off { color: var(--off-text); background: var(--off-bg); }
.status-tag--off .status-tag__dot { background: var(--off-dot); }
.status-tag--brand { color: var(--accent-d); background: var(--accent-soft); }
.status-tag--brand .status-tag__dot { background: var(--accent); }
</style>
