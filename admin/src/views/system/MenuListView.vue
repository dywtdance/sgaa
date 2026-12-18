<script setup lang="ts">
// 菜单管理（菜单 MenuList）。菜单与权限由开发随代码登记，这里只调整名称、图标、分组、排序、是否显示、是否启用。
// 管理账号、角色、菜单的三个页面及其所在目录不能停用或隐藏，防止后台被改到无法恢复（后端同样校验）。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { menuApi, type MenuItem, type Status } from '@/api/system'
import { menuIcon, menuIcons } from '@/components/menuIcons'
import StatusTag from '@/components/StatusTag.vue'
import { useAuthStore } from '@/stores/auth'
import { permissionLabels } from '@/utils/labels'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'

const auth = useAuthStore()
const canEdit = computed(() => auth.can('menu:edit'))

function formatPermissions(codes: string[]): string {
  const names = codes.map((code) => permissionLabels[code]).filter((v): v is string => Boolean(v))
  return names.length ? names.join('、') : '—'
}

const rows = ref<MenuItem[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    rows.value = await menuApi.tree()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

const dirs = computed(() => rows.value.filter((m) => m.type === 'dir'))
const iconNames = Object.keys(menuIcons)

const editing = ref<MenuItem | null>(null)
const formRef = ref<FormInstance>()
const form = reactive({
  name: '',
  icon: '' as string,
  sort: 0,
  visible: true,
  status: 'enabled' as Status,
  parentId: 0,
  remark: '',
})
const saving = ref(false)

const formRules: FormRules = {
  name: [{ required: true, message: '请填写菜单名称', trigger: 'blur' }, { max: 32, message: '最多 32 个字', trigger: 'blur' }],
  remark: [{ max: 255, message: '最多 255 个字', trigger: 'blur' }],
}

function openEdit(row: MenuItem) {
  editing.value = row
  Object.assign(form, {
    name: row.name,
    icon: row.icon ?? '',
    sort: row.sort,
    visible: row.visible,
    status: row.status,
    parentId: row.parentId,
    remark: row.remark ?? '',
  })
}

async function save() {
  if (!editing.value || !formRef.value || saving.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  saving.value = true
  try {
    await menuApi.update(editing.value.id, {
      name: form.name.trim(),
      icon: form.icon || null,
      sort: form.sort,
      visible: form.visible,
      status: form.status,
      parentId: editing.value.type === 'dir' ? 0 : form.parentId,
      remark: form.remark.trim() || null,
    })
    ElMessage.success('已保存，刷新页面后侧边栏生效')
    editing.value = null
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="菜单管理" description="调整菜单名称、分组、排序和侧边栏显示；停用的菜单对所有账号隐藏。" />

  <div class="panel">
    <el-table v-loading="loading" :data="rows" row-key="id" default-expand-all>
      <template #empty><EmptyState description="还没有菜单" compact /></template>
      <el-table-column label="名称" min-width="180">
        <template #default="{ row }">
          <span class="menu-name">
            <el-icon v-if="row.type === 'dir'"><component :is="menuIcon(row.icon)" /></el-icon>
            {{ row.name }}
          </span>
        </template>
      </el-table-column>
      <el-table-column label="排序" prop="sort" width="70" />
      <el-table-column label="侧边栏" width="90">
        <template #default="{ row }">{{ row.visible ? '显示' : '隐藏' }}</template>
      </el-table-column>
      <el-table-column label="状态" width="100">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="包含的权限" min-width="260">
        <template #default="{ row }">
          <span class="muted perm-codes">{{ row.type === 'dir' ? '—' : formatPermissions(row.permissions) }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="canEdit" label="操作" width="80">
        <template #default="{ row }">
          <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
        </template>
      </el-table-column>
    </el-table>
  </div>

  <el-dialog :model-value="editing !== null" :title="`编辑菜单 · ${editing?.name ?? ''}`" width="min(480px, 92vw)" @close="editing = null">
    <el-alert v-if="editing?.locked" type="info" :closable="false" show-icon title="这个菜单用于管理账号、角色和菜单，不能停用或隐藏。" class="lock-alert" />
    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
      <el-form-item label="名称" prop="name">
        <el-input v-model="form.name" maxlength="32" />
      </el-form-item>
      <el-form-item v-if="editing?.type === 'dir'" label="图标">
        <el-select v-model="form.icon" placeholder="默认" clearable>
          <el-option v-for="name in iconNames" :key="name" :label="name" :value="name">
            <span class="icon-option"><el-icon><component :is="menuIcon(name)" /></el-icon>{{ name }}</span>
          </el-option>
        </el-select>
      </el-form-item>
      <el-form-item v-else label="所在目录">
        <el-select v-model="form.parentId">
          <el-option label="（第一级）" :value="0" />
          <el-option v-for="d in dirs" :key="d.id" :label="d.name" :value="d.id" />
        </el-select>
      </el-form-item>
      <el-form-item label="排序（越小越靠前）">
        <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" />
      </el-form-item>
      <el-form-item label="在侧边栏显示">
        <el-switch v-model="form.visible" :disabled="editing?.locked" />
      </el-form-item>
      <el-form-item label="状态">
        <el-switch v-model="form.status" active-value="enabled" inactive-value="disabled" active-text="启用" inactive-text="停用" :disabled="editing?.locked" />
      </el-form-item>
      <el-form-item label="备注" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="editing = null">取消</el-button>
      <el-button type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-dialog>
</template>

<style scoped>

.menu-name {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
}

.perm-codes {
  font-size: var(--fs-xs);
}

.lock-alert {
  margin-bottom: var(--space-4);
}

.icon-option {
  display: inline-flex;
  align-items: center;
  gap: var(--space-2);
}
</style>
