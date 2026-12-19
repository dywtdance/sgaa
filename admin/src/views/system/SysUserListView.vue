<script setup lang="ts">
// 后台账号（菜单 SysUserList）。新建账号与重置密码都会生成临时密码，只显示一次；对方首次登录必须改密。
// 不能停用自己、改自己的角色；超级管理员只能由超级管理员操作；最后一名超级管理员不能停用或撤销（后端校验）。
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox, type FormInstance, type FormRules } from 'element-plus'
import { errorMessage } from '@/api/http'
import { roleApi, sysUserApi, type RoleOption, type SysUser, type TempPassword } from '@/api/system'
import StatusTag from '@/components/StatusTag.vue'
import TempPasswordDialog from '@/components/TempPasswordDialog.vue'
import { useAuthStore } from '@/stores/auth'
import { formatTime } from '@/utils/labels'
import PageHeader from '@/components/PageHeader.vue'
import EmptyState from '@/components/EmptyState.vue'
import ActionMenu from '@/components/ActionMenu.vue'

const auth = useAuthStore()

const query = reactive({ keyword: '', status: '', page: 1, size: 20 })
const rows = ref<SysUser[]>([])
const total = ref(0)
const loading = ref(false)
const roleOptions = ref<RoleOption[]>([])

async function load() {
  loading.value = true
  try {
    const result = await sysUserApi.page({ ...query, keyword: query.keyword.trim() })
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

async function loadRoleOptions() {
  try {
    roleOptions.value = await roleApi.options()
  } catch {
    roleOptions.value = []
  }
}

// ---------------------------------------------------------------- 新建与编辑

const editing = ref<SysUser | null>(null)
const formOpen = ref(false)
const formRef = ref<FormInstance>()
const form = reactive({ username: '', realName: '', phone: '', roleIds: [] as number[] })
const saving = ref(false)
const tempPassword = ref<TempPassword | null>(null)
const tempTitle = ref('')

const formRules: FormRules = {
  username: [
    { required: true, message: '请填写登录名', trigger: 'blur' },
    { pattern: /^[A-Za-z][A-Za-z0-9_]{3,31}$/, message: '字母开头，4–32 位字母、数字或下划线', trigger: 'blur' },
  ],
  realName: [{ required: true, message: '请填写姓名', trigger: 'blur' }, { max: 20, message: '最多 20 个字', trigger: 'blur' }],
  phone: [{ pattern: /^1[3-9]\d{9}$/, message: '请输入 11 位中国大陆手机号', trigger: 'blur' }],
}

function openCreate() {
  editing.value = null
  Object.assign(form, { username: '', realName: '', phone: '', roleIds: [] })
  formOpen.value = true
}

function openEdit(row: SysUser) {
  editing.value = row
  Object.assign(form, { username: row.username, realName: row.realName, phone: row.phone ?? '', roleIds: [] })
  formOpen.value = true
}

async function submitForm() {
  if (!formRef.value || saving.value) return
  if (!(await formRef.value.validate().catch(() => false))) return
  saving.value = true
  try {
    const phone = form.phone.trim() || null
    if (editing.value) {
      await sysUserApi.update(editing.value.id, { realName: form.realName.trim(), phone, memberId: editing.value.memberId })
      ElMessage.success('已保存')
    } else {
      tempPassword.value = await sysUserApi.create({
        username: form.username.trim(),
        realName: form.realName.trim(),
        phone,
        memberId: null,
        roleIds: form.roleIds,
      })
      tempTitle.value = '账号已创建'
    }
    formOpen.value = false
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 角色

const rolesTarget = ref<SysUser | null>(null)
const selectedRoles = ref<number[]>([])

function openRoles(row: SysUser) {
  rolesTarget.value = row
  selectedRoles.value = row.roles.map((r) => r.id)
}

async function submitRoles() {
  if (!rolesTarget.value) return
  saving.value = true
  try {
    await sysUserApi.assignRoles(rolesTarget.value.id, selectedRoles.value)
    ElMessage.success('角色已更新，对方刷新页面后生效')
    rolesTarget.value = null
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  } finally {
    saving.value = false
  }
}

// ---------------------------------------------------------------- 停用、重置密码

async function toggleStatus(row: SysUser) {
  const disabling = row.status === 'enabled'
  try {
    await ElMessageBox.confirm(
      disabling ? `停用后「${row.realName}」将立即退出登录，且无法再登录后台。` : `启用后「${row.realName}」可以重新登录后台。`,
      disabling ? '停用账号' : '启用账号',
      { type: 'warning', confirmButtonText: disabling ? '停用' : '启用', cancelButtonText: '取消' },
    )
  } catch {
    return
  }
  try {
    await (disabling ? sysUserApi.disable(row.id) : sysUserApi.enable(row.id))
    ElMessage.success(disabling ? '已停用' : '已启用')
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

async function resetPassword(row: SysUser) {
  try {
    await ElMessageBox.confirm(`将为「${row.realName}」生成新的临时密码，原密码立即失效，已登录的设备会退出。`, '重置密码', {
      type: 'warning',
      confirmButtonText: '重置',
      cancelButtonText: '取消',
    })
  } catch {
    return
  }
  try {
    tempPassword.value = await sysUserApi.resetPassword(row.id)
    tempTitle.value = '密码已重置'
    await load()
  } catch (e) {
    ElMessage.error(errorMessage(e))
  }
}

const isSelf = (row: SysUser) => row.id === auth.me?.id
const canAssign = computed(() => auth.can('role:assign'))

/** 编辑之外的操作收进「更多」；停用标红，处理函数里仍有二次确认 */
function moreActions(row: SysUser) {
  return [
    { key: 'roles', label: '分配角色', show: canAssign.value },
    { key: 'reset', label: '重置密码', show: auth.can('sys-user:reset-password') },
    { key: 'status', label: row.status === 'enabled' ? '停用' : '启用', danger: row.status === 'enabled', show: auth.can('sys-user:disable') },
  ]
}

function onMore(row: SysUser, key: string) {
  if (key === 'roles') openRoles(row)
  else if (key === 'reset') void resetPassword(row)
  else if (key === 'status') void toggleStatus(row)
}

onMounted(() => {
  void load()
  if (auth.can(['role:assign', 'role:view', 'sys-user:view'])) void loadRoleOptions()
})
</script>

<template>
  <PageHeader title="后台账号" description="管理校友会工作人员的后台账号、角色与登录状态。">
    <el-button v-perm="'sys-user:edit'" type="primary" @click="openCreate">新建账号</el-button>
  </PageHeader>

  <form class="filter-bar" @submit.prevent="search">
    <el-input v-model="query.keyword" placeholder="登录名或姓名" clearable style="width: 220px" @clear="search" />
    <el-select v-model="query.status" placeholder="全部状态" clearable style="width: 140px" @change="search">
      <el-option label="启用" value="enabled" />
      <el-option label="已停用" value="disabled" />
    </el-select>
    <el-button native-type="submit">查询</el-button>
  </form>

  <div class="panel">
    <el-table v-loading="loading" :data="rows" row-key="id" >
      <template #empty><EmptyState description="没有符合条件的账号" compact /></template>
      <el-table-column label="登录名" prop="username" min-width="120" />
      <el-table-column label="姓名" min-width="110">
        <template #default="{ row }">
          {{ row.realName }}
          <span v-if="isSelf(row)" class="muted">（我）</span>
        </template>
      </el-table-column>
      <el-table-column label="角色" min-width="160">
        <template #default="{ row }">
          <span v-if="!row.roles.length" class="muted">未分配</span>
          <span v-else>{{ row.roles.map((r: { name: string }) => r.name).join('、') }}</span>
        </template>
      </el-table-column>
      <el-table-column label="状态" width="110">
        <template #default="{ row }">
          <StatusTag :status="row.status" />
          <div v-if="row.mustChangePassword" class="muted">待改密</div>
        </template>
      </el-table-column>
      <el-table-column label="最近登录" min-width="150">
        <template #default="{ row }">
          <span v-if="row.lastLoginTime">{{ formatTime(row.lastLoginTime) }}</span>
          <span v-else class="muted">从未登录</span>
        </template>
      </el-table-column>
      <el-table-column label="操作" width="168">
        <template #default="{ row }">
          <div class="row-actions">
            <el-button v-if="auth.can('sys-user:edit')" link type="primary" @click="openEdit(row)">编辑</el-button>
            <ActionMenu v-if="!isSelf(row)" :items="moreActions(row)" @select="onMore(row, $event)" />
          </div>
        </template>
      </el-table-column>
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

  <el-dialog v-model="formOpen" :title="editing ? '编辑账号' : '新建账号'" width="min(480px, 92vw)" :close-on-click-modal="false">
    <el-form ref="formRef" :model="form" :rules="formRules" label-position="top">
      <el-form-item label="登录名" prop="username">
        <el-input v-model="form.username" :disabled="editing !== null" maxlength="32" autocomplete="off" />
      </el-form-item>
      <el-form-item label="姓名" prop="realName">
        <el-input v-model="form.realName" maxlength="20" />
      </el-form-item>
      <el-form-item label="手机号（选填）" prop="phone">
        <el-input v-model="form.phone" maxlength="11" inputmode="numeric" />
      </el-form-item>
      <el-form-item v-if="!editing && canAssign" label="角色">
        <el-checkbox-group v-model="form.roleIds">
          <el-checkbox v-for="r in roleOptions" :key="r.id" :value="r.id">{{ r.name }}</el-checkbox>
        </el-checkbox-group>
      </el-form-item>
      <p v-if="!editing" class="muted">创建后会生成临时密码，72 小时内有效，对方首次登录须修改密码。</p>
    </el-form>
    <template #footer>
      <el-button @click="formOpen = false">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submitForm">保存</el-button>
    </template>
  </el-dialog>

  <el-dialog
    :model-value="rolesTarget !== null"
    :title="`分配角色 · ${rolesTarget?.realName ?? ''}`"
    width="min(440px, 92vw)"
    @close="rolesTarget = null"
  >
    <el-checkbox-group v-model="selectedRoles" class="role-list">
      <el-checkbox v-for="r in roleOptions" :key="r.id" :value="r.id">{{ r.name }}</el-checkbox>
    </el-checkbox-group>
    <p class="muted">账号的权限是所选角色权限的合集。只能分配自己拥有的权限范围内的角色。</p>
    <template #footer>
      <el-button @click="rolesTarget = null">取消</el-button>
      <el-button type="primary" :loading="saving" @click="submitRoles">保存</el-button>
    </template>
  </el-dialog>

  <TempPasswordDialog :value="tempPassword" :title="tempTitle" @close="tempPassword = null" />
</template>

<style scoped>
.role-list {
  display: flex;
  flex-direction: column;
  gap: var(--space-2);
}
</style>
