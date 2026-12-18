<script setup lang="ts">
// 首页不同身份的状态卡片（SPEC 2.1、4.1）：
// pending（审核进度：已提交 → 审核中 → 结果通知 + 提交时间与预计审核时长）、
// rejected（驳回原因 + 修改后重新提交按钮）、
// disabled（已停用提示 + 秘书处邮箱，与已驳回分开显示）、
// approved（认证会员欢迎卡片与快捷入口）。
import { Button, Icon } from 'vant'
import type { HomeProfile, HomeViewerStatus } from '@/api/home'
import { formatShortTime } from '@/utils/format'

defineProps<{
  viewer: HomeViewerStatus
  profile: HomeProfile
}>()
</script>

<template>
  <div class="glass-hero status-hero" role="region" :aria-label="viewer.role === 'approved' ? '会员欢迎区' : '账号状态说明'">
    <!-- 待审核 -->
    <template v-if="viewer.role === 'pending'">
      <p class="eyebrow">校友认证进度 · 审核中</p>
      <h1 class="status-title">你好，{{ viewer.displayName || '校友' }}</h1>
      <p class="status-lead">
        认证申请已提交，审核通过前可正常浏览公开内容，报名、点赞、收藏和留言将在认证通过后开放。
      </p>
      <ol class="steps" aria-label="审核步骤">
        <li class="step step--done">
          <span class="step__dot" aria-hidden="true" />
          <span>已提交</span>
        </li>
        <li class="step step--current" aria-current="step">
          <span class="step__dot" aria-hidden="true" />
          <span>审核中</span>
        </li>
        <li class="step">
          <span class="step__dot" aria-hidden="true" />
          <span>结果通知</span>
        </li>
      </ol>
      <dl class="facts">
        <div v-if="viewer.submittedAt" class="fact">
          <dt>提交时间</dt>
          <dd>{{ formatShortTime(viewer.submittedAt) }}</dd>
        </div>
        <div v-if="viewer.reviewEtaText" class="fact">
          <dt>预计时长</dt>
          <dd>{{ viewer.reviewEtaText }}</dd>
        </div>
      </dl>
      <div class="actions">
        <Button type="primary" to="/me">查看我的主页</Button>
        <Button to="/me/notifications">查看通知</Button>
      </div>
    </template>

    <!-- 已驳回 -->
    <template v-else-if="viewer.role === 'rejected'">
      <p class="eyebrow">校友认证 · 未通过</p>
      <h1 class="status-title">你好，{{ viewer.displayName || '校友' }}</h1>
      <div class="notice-box notice-box--warn" role="status">
        <strong class="notice-box__label">驳回原因</strong>
        <p class="notice-box__text">{{ viewer.rejectReason || '资料未能核验通过，请补充信息后重新提交。' }}</p>
      </div>
      <p v-if="viewer.submittedAt" class="sub-meta">最近提交时间：{{ formatShortTime(viewer.submittedAt) }}</p>
      <div class="actions">
        <Button type="primary" to="/apply">
          修改后重新提交 <Icon name="arrow" aria-hidden="true" />
        </Button>
        <Button to="/me">查看我的主页</Button>
      </div>
    </template>

    <!-- 已停用 -->
    <template v-else-if="viewer.role === 'disabled'">
      <p class="eyebrow">账号状态 · 已停用</p>
      <h1 class="status-title">你好，{{ viewer.displayName || '校友' }}</h1>
      <div class="notice-box notice-box--off" role="status">
        <p class="notice-box__text">
          账号已停用，当前仅可浏览公开内容。如有疑问请联系秘书处{{ viewer.secretaryEmail ? '：' : '。' }}
        </p>
        <a v-if="viewer.secretaryEmail" :href="`mailto:${viewer.secretaryEmail}`" class="email-link">
          {{ viewer.secretaryEmail }}
        </a>
      </div>
      <div class="actions">
        <Button to="/me/notifications">查看我的通知</Button>
      </div>
    </template>

    <!-- 认证会员 -->
    <template v-else-if="viewer.role === 'approved'">
      <p class="eyebrow">认证校友 · {{ profile.siteName }}</p>
      <h1 class="status-title">
        欢迎回家，<em>{{ viewer.nickname || '校友' }}</em>
      </h1>
      <p class="member-meta">
        <span v-if="viewer.gradYear">{{ viewer.gradYear }} 届</span>
        <span v-if="viewer.major">· {{ viewer.major }}</span>
      </p>
      <p class="status-lead">
        {{ profile.intro || '在这里重温校园光影、参与校友活动、与同窗分享近况。' }}
      </p>
      <div class="actions">
        <Button type="primary" to="/events">
          浏览近期活动 <Icon name="arrow" aria-hidden="true" />
        </Button>
        <Button to="/guestbook">校友留言板</Button>
        <Button to="/me">我的主页</Button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.status-hero {
  height: 100%;
  display: flex;
  flex-direction: column;
  justify-content: center;
  padding: 28px 24px;
}

.status-title {
  margin: 0;
  font: 700 clamp(28px, 4.6vw, 48px)/1.22 var(--serif);
  color: var(--ink);
}

.status-title em {
  font-style: normal;
  color: var(--accent);
}

.member-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin: 10px 0 0;
  color: var(--ochre);
  font-size: var(--fs-sm);
  font-weight: 600;
}

.status-lead {
  max-width: 34em;
  margin: 14px 0 22px;
  font-size: var(--fs-base);
  line-height: 1.7;
  color: var(--ink2);
}

.steps {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px 20px;
  margin: 0 0 18px;
  padding: 12px 14px;
  list-style: none;
  background: var(--paper);
  border: 1px solid var(--line);
  border-radius: var(--r-md);
}

.step {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  font-size: var(--fs-sm);
  color: var(--muted);
}

.step__dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--line2);
}

.step--done {
  color: var(--ok-text);
  font-weight: 600;
}

.step--done .step__dot {
  background: var(--ok-text);
}

.step--current {
  color: var(--accent);
  font-weight: 700;
}

.step--current .step__dot {
  background: var(--accent);
}

.facts {
  display: flex;
  flex-wrap: wrap;
  gap: 10px 24px;
  margin: 0 0 20px;
}

.fact {
  display: flex;
  gap: 8px;
  font-size: var(--fs-sm);
}

.fact dt {
  color: var(--muted);
}

.fact dd {
  margin: 0;
  color: var(--ink);
  font-weight: 600;
}

.notice-box {
  margin: 16px 0 18px;
  padding: 14px 16px;
  border-radius: var(--r-md);
  border-left: 3px solid var(--line2);
  background: var(--paper);
}

.notice-box--warn {
  border-left-color: var(--ochre);
  background: var(--warn-bg);
}

.notice-box--off {
  border-left-color: var(--muted);
  background: var(--paper);
  border: 1px solid var(--line);
  border-left: 3px solid var(--muted);
}

.notice-box__label {
  display: block;
  margin-bottom: 4px;
  font-size: var(--fs-sm);
  color: var(--ochre);
}

.notice-box__text {
  margin: 0;
  font-size: var(--fs-base);
  line-height: 1.6;
  color: var(--ink);
}

.email-link {
  display: inline-flex;
  align-items: center;
  min-height: 44px;
  color: var(--accent-d);
  font-size: var(--fs-base);
  font-weight: 600;
  text-decoration: underline;
  overflow-wrap: anywhere;
}

.sub-meta {
  margin: -6px 0 18px;
  font-size: var(--fs-xs);
  color: var(--muted);
}

.actions {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
}

@media (max-width: 380px) {
  .status-hero {
    padding: 22px 16px;
  }
}

@media (min-width: 681px) {
  .status-hero {
    padding: 36px 40px 32px;
  }
}
</style>
