<script setup>
import { useRoute } from 'vue-router'
import AppIcon from './AppIcon.vue'

const route = useRoute()
</script>

<template>
  <nav class="admin-nav">
    <router-link to="/admin/dashboard" class="admin-link" :class="{ active: route.name === 'admin-dashboard' }">
      <AppIcon name="chart" :size="14" />
      经营看板
    </router-link>
    <router-link to="/admin/appeals" class="admin-link" :class="{ active: route.name === 'admin-appeals' }">
      <AppIcon name="shield" :size="14" />
      申诉管理
    </router-link>
    <router-link to="/admin/users" class="admin-link" :class="{ active: route.name === 'admin-users' }">
      <AppIcon name="user" :size="14" />
      用户管理
    </router-link>
    <router-link to="/admin/promotions" class="admin-link" :class="{ active: route.name === 'admin-promotions' }">
      <AppIcon name="sparkles" :size="14" />
      推广审核
    </router-link>
    <router-link to="/admin/sensitive" class="admin-link" :class="{ active: route.name === 'admin-sensitive' }">
      <AppIcon name="shield" :size="14" />
      敏感词
    </router-link>
    <router-link to="/admin/ads" class="admin-link" :class="{ active: route.name === 'admin-ads' }">
      <AppIcon name="gem" :size="14" />
      广告管理
    </router-link>
    <router-link to="/admin/ad-stats" class="admin-link" :class="{ active: route.name === 'admin-ad-stats' }">
      <AppIcon name="chart" :size="14" />
      广告数据
    </router-link>
    <router-link to="/admin/notices" class="admin-link" :class="{ active: route.name === 'admin-notices' }">
      <AppIcon name="bell" :size="14" />
      公告管理
    </router-link>
    <router-link to="/admin/withdrawals" class="admin-link" :class="{ active: route.name === 'admin-withdrawals' }">
      <AppIcon name="gem" :size="14" />
      提现审核
    </router-link>
    <router-link to="/admin/reports" class="admin-link" :class="{ active: route.name === 'admin-reports' }">
      <AppIcon name="flag" :size="14" />
      举报处理
    </router-link>
    <router-link to="/admin/audits" class="admin-link" :class="{ active: route.name === 'admin-audits' }">
      <AppIcon name="clock" :size="14" />
      审计日志
    </router-link>
    <router-link to="/admin/catalog" class="admin-link" :class="{ active: route.name === 'admin-catalog' }">
      <AppIcon name="music" :size="14" />
      曲库内容
    </router-link>
    <router-link to="/admin/singers" class="admin-link" :class="{ active: route.name === 'admin-singers' }">
      <AppIcon name="star" :size="14" />
      歌手内容
    </router-link>
    <router-link to="/admin/albums" class="admin-link" :class="{ active: route.name === 'admin-albums' }">
      <AppIcon name="disc" :size="14" />
      专辑管理
    </router-link>
    <router-link to="/admin/recommend" class="admin-link" :class="{ active: route.name === 'admin-recommend' }">
      <AppIcon name="sparkles" :size="14" />
      推荐效果
    </router-link>
  </nav>
</template>

<style scoped>
.admin-nav {
  display: flex;
  gap: 10px;
  margin-bottom: 18px;
  flex-wrap: wrap;
}

.admin-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 16px;
  border-radius: 99px;
  font-size: 13px;
  color: var(--text-dim);
  background: rgba(255, 255, 255, 0.04);
  border: 1px solid var(--line);
  transition: all 0.2s var(--ease);
}

.admin-link:hover {
  color: var(--text);
  background: rgba(255, 255, 255, 0.07);
}

.admin-link.active {
  color: var(--text);
  background: var(--accent-gradient);
  border-color: transparent;
  font-weight: 700;
}
</style>
