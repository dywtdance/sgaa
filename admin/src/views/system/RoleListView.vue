<script setup lang="ts">
// 角色管理（菜单 RoleList）。角色决定能看到哪些页面（菜单）和能做哪些操作（权限）。
// 勾选页面时自动带上它的“查看”权限；勾选某个操作时自动勾选所在页面；取消页面时一并取消它的操作。
// 内置角色（超级管理员）拥有全部菜单与权限，不可修改、不可删除。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { roleApi, type PermissionItem, type PermissionNode, type Role, type Status } from '@/api/system'
import StatusTag from '@/components/StatusTag.vue'
import { useAuthStore } from '@/stores/auth'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'

const auth = useAuthStore()
const canEdit = computed(() => auth.can('role:edit'))

const rows = ref<Role[]>([])
const loading = ref(false)
const tree = ref<PermissionNode[]>([])

async function load() {
  loading.value = true
  try {
    rows.value = await roleApi.list()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    loading.value = false
  }
}

// ---------------------------------------------------------------- 编辑抽屉

const drawerOpen = ref(false)
const editingId = ref<number | null>(null)
const builtin = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ code: '', name: '', remark: '', sort: 0, status: 'enabled' as Status })
const checkedMenus = reactive(new Set<number>())
const checkedPermissions = reactive(new Set<number>())
const saving = ref(false)
const readOnly = computed(() => builtin.value || !canEdit.value)

const formRules: FormRules = {
  name: [{ required: true, message: '请填写角色名称', trigger: 'blur' }, { max: 32, message: '最多 32 个字', trigger: 'blur' }],
  remark: [{ max: 255, message: '最多 255 个字', trigger: 'blur' }],
}

/** 自动生成满足后端规则（^[a-z][a-z0-9_]{1,31}$）的唯一角色编码，避免向运营人员暴露内部英文标识。 */
function generateRoleCode(): string {
  const ts = Date.now().toString(36).replace(/[^a-z0-9]/g, '')
  const rand = Math.random().toString(36).slice(2, 8).replace(/[^a-z0-9]/g, '').padEnd(6, '0')
  return `role_${ts}_${rand}`.slice(0, 32)
}

/** 一级目录分组；第一级就是页面的放进“其他” */
const groups = computed(() => {
  const dirs = tree.value.filter((n) => n.type === 'dir')
  const loosePages = tree.value.filter((n) => n.type === 'menu')
  return loosePages.length
    ? [...dirs, { id: 0, type: 'dir', name: '其他', routeName: null, enabled: true, permissions: [], children: loosePages } as PermissionNode]
    : dirs
})

function resetChecks(menuIds: number[] = [], permissionIds: number[] = []) {
  checkedMenus.clear()
  checkedPermissions.clear()
  menuIds.forEach((id) => checkedMenus.add(id))
  permissionIds.forEach((id) => checkedPermissions.add(id))
}

async function ensureTree() {
  if (!tree.value.length) tree.value = await roleApi.permissionTree()
}

async function openCreate() {
  try {
    await ensureTree()
  } catch (e) {
    ElMessage.error(errorMessage(e))
    return
  }
  editingId.value = null
  builtin.value = false
  Object.assign(form, { code: '', name: '', remark: '', sort: 0, status: 'enabled' })
  resetChecks()
  drawerOpen.value = true
}

async function openEdit(row: Role) {
  try {
    await ensureTree()
    const detail = await roleApi.detail(row.id)
    editingId.value = row.id
    builtin.value = detail.builtin
    Object.assign(form, { code: detail.code, name: detail.name, remark: detail.remark ?? '', sort: detail.sort, status: detail.status })
    resetChecks(detail.menuIds, detail.permissionIds)
    drawerOpen.value = true
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

const isView = (p: PermissionItem) => p.code.endsWith(':view')

function syncDir(dir: PermissionNode) {
  if (dir.id === 0) return
  if (dir.children.some((page) => checkedMenus.has(page.id))) checkedMenus.add(dir.id)
  else checkedMenus.delete(dir.id)
}

function setPage(dir: PermissionNode, page: PermissionNode, checked: boolean) {
  if (checked) {
    checkedMenus.add(page.id)
    page.permissions.filter(isView).forEach((p) => checkedPermissions.add(p.id))
  } else {
    checkedMenus.delete(page.id)
    // 同一个操作可能挂在多个页面下（如首页轮播），其他已勾选页面还需要它时保留
    const stillNeeded = new Set(
      groups.value.flatMap((d) => d.children).filter((pg) => checkedMenus.has(pg.id)).flatMap((pg) => pg.permissions.map((p) => p.id)),
    )
    page.permissions.forEach((p) => {
      if (!stillNeeded.has(p.id)) checkedPermissions.delete(p.id)
    })
  }
  syncDir(dir)
}

function setPermission(dir: PermissionNode, page: PermissionNode, permission: PermissionItem, checked: boolean) {
  if (checked) {
    checkedPermissions.add(permission.id)
    if (!checkedMenus.has(page.id)) setPage(dir, page, true)
  } else if (isView(permission)) {
    setPage(dir, page, false)
  } else {
    checkedPermissions.delete(permission.id)
  }
}

function dirState(dir: PermissionNode): { all: boolean; some: boolean } {
  const ids = dir.children.flatMap((page) => [page.id, ...page.permissions.map((p) => -p.id)])
  const checked = ids.filter((id) => (id > 0 ? checkedMenus.has(id) : checkedPermissions.has(-id))).length
  return { all: checked === ids.length && ids.length > 0, some: checked > 0 && checked < ids.length }
}

function setDir(dir: PermissionNode, checked: boolean) {
  dir.children.forEach((page) => {
    setPage(dir, page, checked)
    if (checked) page.permissions.forEach((p) => checkedPermissions.add(p.id))
  })
}

async function save() {
  if (!formRef.value || saving.value || !canEdit.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  saving.value = true
  const body = {
    code: editingId.value === null ? generateRoleCode() : undefined,
    name: form.name.trim(),
    remark: form.remark.trim() || null,
    sort: form.sort,
    status: form.status,
    menuIds: [...checkedMenus],
    permissionIds: [...checkedPermissions],
  }
  try {
    if (editingId.value === null) await roleApi.create(body)
    else await roleApi.update(editingId.value, body)
    ElMessage.success('已保存，相关账号刷新页面后生效')
    drawerOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

async function remove(row: Role) {
  try {
    await ElMessageBox.confirm(`删除角色「${row.name}」？`, '删除角色', {
      type: 'warning',
      confirmButtonText: '删除',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    await roleApi.remove(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

onMounted(load)
</script>

<template>
  <PageHeader title="角色管理" description="为不同岗位配置可用的菜单与操作，再把角色分配给后台账号。">
    <el-button v-perm="'role:edit'" type="primary" @click="openCreate">新建角色</el-button>
  </PageHeader>

  <div class="panel">
    <el-table v-loading="loading" :data="rows" row-key="id" >
      <template #empty><EmptyState description="还没有角色" compact /></template>
      <el-table-column label="名称" min-width="140">
        <template #default="{ row }">
          {{ row.name }}
          <span v-if="row.builtin" class="muted">（内置）</span>
        </template>
      </el-table-column>
      <el-table-column label="说明" min-width="220">
        <template #default="{ row }">
          <span :class="{ muted: !row.remark }">{{ row.remark || '—' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="账号数" prop="userCount" width="90" />
      <el-table-column label="状态" width="104">
        <template #default="{ row }"><StatusTag :status="row.status" /></template>
      </el-table-column>
      <el-table-column label="操作" width="140">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button link type="primary" @click="openEdit(row)">{{ canEdit ? '编辑' : '查看' }}</el-button>
            <el-button v-if="canEdit && !row.builtin" link type="danger" @click="remove(row)">删除</el-button>
          </div>
        </template>
      </el-table-column>
    </el-table>
  </div>

  <el-drawer v-model="drawerOpen" :title="editingId === null ? '新建角色' : form.name" size="min(720px, 100vw)" :close-on-click-modal="false">
    <el-alert v-if="builtin" type="info" :closable="false" show-icon title="内置角色拥有全部菜单与权限，不可修改；只能改名称、说明和排序。" class="role-alert" />
    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top" :disabled="!canEdit">
      <div class="role-form-grid">
        <el-form-item label="角色名称" prop="name">
          <el-input v-model="form.name" maxlength="32" placeholder="如：内容编辑" />
        </el-form-item>
        <el-form-item label="排序">
          <el-input-number v-model="form.sort" :min="0" :max="9999" controls-position="right" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="form.status" active-value="enabled" inactive-value="disabled" active-text="启用" inactive-text="停用" :disabled="builtin" />
        </el-form-item>
      </div>
      <el-form-item label="说明" prop="remark">
        <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="255" show-word-limit />
      </el-form-item>
    </el-form>

    <h2 class="perm-title">菜单与权限</h2>
    <p class="muted perm-hint">勾选页面即可看到它；页面下的操作决定能做什么。</p>
    <section v-for="dir in groups" :key="dir.id" class="perm-group">
      <el-checkbox
        class="perm-group__head"
        :model-value="dirState(dir).all"
        :indeterminate="dirState(dir).some"
        :disabled="readOnly"
        @change="(v: unknown) => setDir(dir, v === true)"
      >
        {{ dir.name }}<span v-if="!dir.enabled" class="muted">（已停用）</span>
      </el-checkbox>
      <div v-for="page in dir.children" :key="page.id" class="perm-page">
        <el-checkbox
          class="perm-page__name"
          :model-value="checkedMenus.has(page.id)"
          :disabled="readOnly"
          @change="(v: unknown) => setPage(dir, page, v === true)"
        >
          {{ page.name }}<span v-if="!page.enabled" class="muted">（已停用）</span>
        </el-checkbox>
        <div class="perm-page__ops">
          <el-tooltip
            v-for="p in page.permissions"
            :key="p.id"
            :content="p.remark ?? ''"
            :disabled="!p.remark"
            placement="top"
            :show-after="400"
          >
            <el-checkbox
              :model-value="checkedPermissions.has(p.id)"
              :disabled="readOnly"
              @change="(v: unknown) => setPermission(dir, page, p, v === true)"
            >
              {{ p.name }}
            </el-checkbox>
          </el-tooltip>
        </div>
      </div>
    </section>

    <template #footer>
      <el-button @click="drawerOpen = false">{{ canEdit ? '取消' : '关闭' }}</el-button>
      <el-button v-if="canEdit" type="primary" :loading="saving" @click="save">保存</el-button>
    </template>
  </el-drawer>
</template>

<style scoped>
.role-alert {
  margin-bottom: var(--space-4);
}

.role-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 0 var(--space-4);
}

.perm-title {
  margin: var(--space-4) 0 var(--space-1);
  font-size: var(--fs-base);
  color: var(--text-strong);
}

.perm-hint {
  margin: 0 0 var(--space-3);
}

.perm-group {
  padding: var(--space-3) 0;
  border-top: 1px solid var(--border-hairline);
}

.perm-group__head {
  font-weight: 600;
}

.perm-page {
  display: grid;
  grid-template-columns: 150px minmax(0, 1fr);
  gap: var(--space-2);
  padding: var(--space-1) 0 var(--space-1) var(--space-5);
}

.perm-page__ops {
  display: flex;
  flex-wrap: wrap;
  gap: 0 var(--space-4);
}

.perm-page__ops .el-checkbox {
  margin-right: 0;
}

@media (max-width: 680px) {
  .role-form-grid,
  .perm-page {
    grid-template-columns: minmax(0, 1fr);
  }

  .perm-page__ops {
    padding-left: var(--space-5);
  }
}
</style>
