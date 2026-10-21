<script setup>
import { useRouter } from 'vue-router'
import StarField from '@/components/StarField.vue'

const router = useRouter()
</script>

<template>
  <div class="notfound">
    <StarField :density="0.0002" />
    <div class="nf-glow" />
    <div class="nf-content">
      <p class="nf-code">404</p>
      <h1>这个星球还没有被探索</h1>
      <p class="nf-desc">你访问的页面可能已被移出星图，或者从未存在过。</p>
      <button class="btn btn-primary" @click="router.push('/')">返回幻乐首页</button>
    </div>
  </div>
</template>

<style scoped>
.notfound {
  position: relative;
  min-height: 100vh;
  display: grid;
  place-items: center;
  overflow: hidden;
}

.nf-glow {
  position: absolute;
  width: 700px;
  height: 700px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(125, 211, 252, 0.18), transparent 65%);
  filter: blur(60px);
}

.nf-content {
  position: relative;
  z-index: 2;
  text-align: center;
  padding: 0 24px;
}

.nf-code {
  font-size: clamp(100px, 18vw, 200px);
  font-weight: 900;
  line-height: 1;
  letter-spacing: 0.04em;
  background: linear-gradient(180deg, #fff, rgba(167, 139, 250, 0.35));
  -webkit-background-clip: text;
  background-clip: text;
  color: transparent;
  filter: drop-shadow(0 24px 60px rgba(59, 130, 246, 0.4));
}

.nf-content h1 {
  margin-top: 18px;
  font-size: clamp(20px, 2.6vw, 28px);
  font-weight: 700;
}

.nf-desc {
  margin-top: 12px;
  font-size: 13.5px;
  color: var(--text-faint);
}

.nf-content .btn {
  margin-top: 30px;
}
</style>
