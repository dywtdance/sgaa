<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<template>
  <el-result icon="warning" title="没有权限" sub-title="当前账号不能访问这个页面。如需开通，请联系超级管理员。">
    <template #extra>
      <el-button type="primary" @click="router.push('/')">回到工作台</el-button>
    </template>
  </el-result>
</template>
