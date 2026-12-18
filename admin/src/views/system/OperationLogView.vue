<script setup lang="ts">
// 操作日志（菜单 OperationLog）：后台账号的登录、改密，以及改变他人数据或权限的操作。
import { onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { errorMessage } from '@/api/http'
import { operationLogApi, type OperationLog } from '@/api/system'
import { actionLabels, formatTime, label, moduleLabels } from '@/utils/labels'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'

const query = reactive({ module: '', action: '', range: null as [string, string] | null, page: 1, size: 20 })
const rows = ref<OperationLog[]>([])
const total = ref(0)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const result = await operationLogApi.page({
      module: query.module || undefined,
      action: query.action || undefined,
      from: query.range?.[0],
      to: query.range?.[1],
      page: query.page,
      size: query.size,
    })
    rows.value = result.records
    total.value = result.total
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

function search() {
  query.page = 1
  void load()
}

function prettyDetail(detail: string | null): string {
  if (!detail) return ''
  try {
    return JSON.stringify(JSON.parse(detail), null, 2)
  } catch {
    return detail
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="操作日志" description="后台每一次新建、修改、审核与上下架都会留痕，可按模块、动作和时间查询。" />

  <form class="filter-bar" @submit.prevent="search">
    <el-select v-model="query.module" placeholder="全部模块" clearable style="width: 150px" @change="search">
      <el-option v-for="(text, code) in moduleLabels" :key="code" :label="text" :value="code" />
    </el-select>
    <el-select v-model="query.action" placeholder="全部动作" clearable style="width: 150px" @change="search">
      <el-option v-for="(text, code) in actionLabels" :key="code" :label="text" :value="code" />
    </el-select>
    <el-date-picker
      v-model="query.range"
      type="daterange"
      value-format="YYYY-MM-DD"
      start-placeholder="开始日期"
      end-placeholder="结束日期"
      style="width: 260px"
      @change="search"
    />
  </form>

  <div class="panel">
    <el-table v-loading="loading" :data="rows" row-key="id">
      <template #empty><EmptyState description="没有符合条件的操作记录" compact /></template>
      <el-table-column label="时间" width="150">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作人" min-width="130">
        <template #default="{ row }">
          {{ row.realName ?? `#${row.userId}` }}
          <span v-if="row.username" class="muted">{{ row.username }}</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" min-width="150">
        <template #default="{ row }">{{ label(moduleLabels, row.module) }} · {{ label(actionLabels, row.action) }}</template>
      </el-table-column>
      <el-table-column label="对象" min-width="120">
        <template #default="{ row }">
          <span v-if="row.targetType" class="muted">{{ row.targetType }} #{{ row.targetId }}</span>
        </template>
      </el-table-column>
      <el-table-column label="详情" min-width="100">
        <template #default="{ row }">
          <el-popover v-if="row.detail" trigger="click" width="360" placement="left">
            <template #reference>
              <el-button link type="primary">查看</el-button>
            </template>
            <pre class="detail">{{ prettyDetail(row.detail) }}</pre>
          </el-popover>
        </template>
      </el-table-column>
      <el-table-column label="IP" prop="ip" min-width="130" />
    </el-table>
    <div class="pager">
      <el-pagination
        v-model:current-page="query.page"
        v-model:page-size="query.size"
        :total="total"
        :page-sizes="[20, 50, 100]"
        layout="total, sizes, prev, pager, next"
        background
        @current-change="load"
        @size-change="search"
      />
    </div>
  </div>
</template>

<style scoped>
.detail {
  margin: 0;
  max-height: 320px;
  overflow: auto;
  font-size: var(--fs-xs);
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
