<script setup lang="ts">
import { useRouter } from 'vue-router'

const router = useRouter()
</script>

<template>
  <el-result icon="info" title="页面不存在" sub-title="链接可能已失效，或页面已被移除。">
    <template #extra>
      <el-button type="primary" @click="router.push('/')">回到工作台</el-button>
    </template>
  </el-result>
</template>
