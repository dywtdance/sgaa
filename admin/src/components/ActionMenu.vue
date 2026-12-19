<script setup lang="ts">
// 表格操作列的「更多 ▾」下拉：低频操作收进菜单，危险操作（下架、删除、停用）标红并与常规操作分隔。
// 二次确认仍由各页面的处理函数负责（ElMessageBox.confirm），这里只负责派发 command。
import { computed } from 'vue'
import { ArrowDown } from '@element-plus/icons-vue'

export interface ActionItem {
  key: string
  label: string
  /** 危险操作：标红，并自动与前面的常规操作分隔 */
  danger?: boolean
  disabled?: boolean
  /** 为 false 时不显示（便于按权限、状态内联过滤） */
  show?: boolean
}

const props = withDefaults(defineProps<{ items: ActionItem[]; label?: string; disabled?: boolean }>(), {
  label: '更多',
  disabled: false,
})
const emit = defineEmits<{ select: [key: string] }>()

const visible = computed(() => props.items.filter((i) => i.show !== false))
const firstDanger = computed(() => visible.value.findIndex((i) => i.danger))
</script>

<template>
  <el-dropdown v-if="visible.length" trigger="click" placement="bottom-end" :disabled="disabled"
    @command="(key: string) => emit('select', key)">
    <el-button link class="action-menu__trigger" :disabled="disabled">
      {{ label }}<el-icon class="action-menu__caret"><ArrowDown /></el-icon>
    </el-button>
    <template #dropdown>
      <el-dropdown-menu class="action-menu">
        <el-dropdown-item
          v-for="(item, index) in visible"
          :key="item.key"
          :command="item.key"
          :disabled="item.disabled"
          :divided="item.danger && index === firstDanger && index > 0"
          :class="{ 'action-menu__item--danger': item.danger }"
        >
          {{ item.label }}
        </el-dropdown-item>
      </el-dropdown-menu>
    </template>
  </el-dropdown>
</template>

<style scoped>
.action-menu__trigger {
  color: var(--ink2);
}

.action-menu__trigger:hover,
.action-menu__trigger:focus-visible {
  color: var(--accent);
}

.action-menu__caret {
  margin-left: 2px;
  font-size: 13px;
}
</style>

<style>
/* 下拉菜单挂在 body 下，不能用 scoped */
.action-menu {
  min-width: 132px;
}

.action-menu .action-menu__item--danger:not(.is-disabled) {
  color: var(--danger-text);
}

.action-menu .action-menu__item--danger:not(.is-disabled):hover,
.action-menu .action-menu__item--danger:not(.is-disabled):focus {
  background: var(--danger-bg);
  color: var(--danger-text);
}
</style>
