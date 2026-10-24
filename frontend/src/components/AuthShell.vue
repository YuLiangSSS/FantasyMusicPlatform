<script setup>
import { useRouter } from 'vue-router'
import StarField from './StarField.vue'
import AppIcon from './AppIcon.vue'

defineProps({
  title: { type: String, default: '' },
  subtitle: { type: String, default: '' },
  badge: { type: String, default: 'FANTASY MUSIC' }
})

const router = useRouter()
</script>

<template>
  <div class="auth">
    <aside class="auth-visual">
      <StarField :density="0.00022" :shooting="true" />
      <div class="visual-orbit orbit-1" />
      <div class="visual-orbit orbit-2" />
      <div class="visual-glow" />
      <div class="visual-content">
        <button class="auth-brand" @click="router.push('/')">
          <span class="brand-mark"><i /></span>
          <span>幻乐 <em>FANTASY MUSIC</em></span>
        </button>

        <h2 class="visual-title">在星海里<br />听见整个宇宙</h2>
        <p class="visual-desc">
          幻乐是一个由微服务驱动的沉浸式音乐平台。<br />
          每一次播放，都是一次星际航行。
        </p>

        <ul class="visual-points">
          <li><AppIcon name="disc" :size="16" /> 星选曲库 · 沉浸式全屏播放器</li>
          <li><AppIcon name="music" :size="16" /> 滚动歌词 · 逐句跟唱</li>
          <li><AppIcon name="heart" :size="16" /> 私人歌单 · 收藏你的宇宙碎片</li>
        </ul>
      </div>
      <p class="visual-foot">Nacos · Spring Cloud · Spring Boot 3 · MySQL · Redis · Vue 3</p>
    </aside>

    <main class="auth-main">
      <div class="auth-card fade-up">
        <p class="auth-badge">{{ badge }}</p>
        <h1 class="auth-title">{{ title }}</h1>
        <p class="auth-subtitle">{{ subtitle }}</p>
        <slot />
      </div>
    </main>
  </div>
</template>

<style scoped>
.auth {
  display: grid;
  grid-template-columns: 1.05fr 1fr;
  min-height: 100vh;
  background: var(--bg);
}

.auth-visual {
  position: relative;
  overflow: hidden;
  padding: 56px 64px;
  display: flex;
  flex-direction: column;
  justify-content: space-between;
  background:
    radial-gradient(900px 700px at 20% 10%, rgba(37, 74, 140, 0.55), transparent 65%),
    radial-gradient(700px 600px at 90% 90%, rgba(94, 45, 120, 0.5), transparent 65%),
    #06080f;
  border-right: 1px solid rgba(255, 255, 255, 0.06);
}

.visual-glow {
  position: absolute;
  width: 620px;
  height: 620px;
  left: -10%;
  bottom: -40%;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(125, 211, 252, 0.22), transparent 65%);
  filter: blur(50px);
}

.visual-orbit {
  position: absolute;
  border: 1px solid rgba(255, 255, 255, 0.07);
  border-radius: 50%;
  transform: rotate(-22deg);
}

.orbit-1 {
  width: 760px;
  height: 300px;
  left: -12%;
  top: 18%;
  animation: float 18s ease-in-out infinite;
}

.orbit-2 {
  width: 900px;
  height: 360px;
  left: -18%;
  top: 42%;
  opacity: 0.6;
  animation: float 24s ease-in-out infinite reverse;
}

.visual-content {
  position: relative;
  z-index: 2;
}

.auth-brand {
  display: inline-flex;
  align-items: center;
  gap: 12px;
  font-size: 17px;
  font-weight: 700;
  letter-spacing: 0.06em;
  color: var(--text);
}

.auth-brand em {
  display: block;
  font-style: normal;
  font-size: 8px;
  letter-spacing: 0.32em;
  color: var(--text-faint);
}

.brand-mark {
  position: relative;
  width: 34px;
  height: 34px;
  border-radius: 50%;
  background: radial-gradient(circle at 30% 25%, rgba(125, 211, 252, 0.95), rgba(167, 139, 250, 0.6) 55%, rgba(5, 6, 13, 0.95));
  box-shadow: 0 0 22px rgba(125, 211, 252, 0.4);
}

.brand-mark i {
  position: absolute;
  inset: 42%;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 10px #fff;
}

.visual-title {
  margin-top: 120px;
  font-size: clamp(38px, 4.6vw, 62px);
  line-height: 1.18;
  font-weight: 900;
  letter-spacing: -0.02em;
  background: linear-gradient(160deg, #ffffff 20%, #c9ddff 60%, rgba(160, 178, 220, 0.55));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
}

.visual-desc {
  margin-top: 22px;
  font-size: 13.5px;
  line-height: 2;
  color: rgba(160, 174, 205, 0.9);
}

.visual-points {
  margin-top: 40px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.visual-points li {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12.5px;
  color: rgba(214, 226, 250, 0.75);
}

.visual-points li :deep(svg) {
  color: var(--cyan);
  opacity: 0.8;
}

.visual-foot {
  position: relative;
  z-index: 2;
  font-size: 10px;
  letter-spacing: 0.24em;
  color: rgba(255, 255, 255, 0.28);
  text-transform: uppercase;
}

.auth-main {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 48px;
}

.auth-card {
  width: 100%;
  max-width: 400px;
}

.auth-badge {
  font-size: 10px;
  letter-spacing: 0.34em;
  color: var(--text-faint);
  text-transform: uppercase;
}

.auth-title {
  margin-top: 16px;
  font-size: 32px;
  font-weight: 800;
  letter-spacing: -0.02em;
}

.auth-subtitle {
  margin-top: 12px;
  font-size: 13px;
  color: var(--text-faint);
  line-height: 1.7;
}

@media (max-width: 1000px) {
  .auth {
    grid-template-columns: 1fr;
  }

  .auth-visual {
    display: none;
  }

  .auth-main {
    min-height: 100vh;
  }
}

/* 手机端：收窄左右留白、加大输入字号（避免 iOS 聚焦缩放），并处理底部安全区 */
@media (max-width: 640px) {
  .auth {
    min-height: 100dvh;
  }

  .auth-main {
    min-height: 100dvh;
    padding: 22px 20px calc(26px + env(safe-area-inset-bottom));
  }

  .auth-card {
    max-width: 100%;
  }

  .auth-title {
    font-size: 28px;
  }

  .auth-subtitle {
    font-size: 12.5px;
    line-height: 1.65;
  }

  .auth-card :deep(.input) {
    font-size: 16px;
  }
}
</style>
