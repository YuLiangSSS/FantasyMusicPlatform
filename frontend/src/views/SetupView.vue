<script setup>
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { getApiBase, isApiBaseLocked, isNative, setApiBase, testServer } from '@/utils/platform'
import { refreshApiBase } from '@/api/http'
import { useToastStore } from '@/stores/toast'
import AppIcon from '@/components/AppIcon.vue'
import StarField from '@/components/StarField.vue'

const router = useRouter()
const toast = useToastStore()

const base = ref(getApiBase() || 'http://192.168.1.100:8080')
const testing = ref(false)
const saving = ref(false)
const status = ref('')
const statusType = ref('idle')
const serverInfo = ref(null)

const steps = [
  '手机与电脑连接同一个 Wi-Fi（或电脑连接手机热点）',
  '电脑执行 ipconfig，找到「IPv4 地址」，例如 192.168.1.100',
  '确保后端已启动（scripts\\start-backend.ps1），并放行 8080 端口（scripts\\open-firewall.ps1）',
  '在下方填写 http://192.168.1.100:8080，点击「测试连接」'
]

async function doTest(silent = false) {
  testing.value = true
  status.value = ''
  serverInfo.value = null
  try {
    const info = await testServer(base.value)
    serverInfo.value = info
    statusType.value = 'success'
    status.value = `连接成功：${info.platformName || '幻乐'} v${info.version || '1.0.0'}`
    if (!silent) toast.success('服务器连接成功')
    return true
  } catch (e) {
    statusType.value = 'error'
    status.value = e.message
    return false
  } finally {
    testing.value = false
  }
}

async function save() {
  if (saving.value) return
  saving.value = true
  const ok = await doTest(true)
  if (!ok) {
    saving.value = false
    return
  }
  setApiBase(base.value)
  refreshApiBase()
  toast.success('服务器地址已保存')
  router.replace('/')
  saving.value = false
}

onMounted(() => {
  // release 版 APK 内置了服务器地址并锁定，不再走首次配置流程
  if (isApiBaseLocked()) {
    router.replace('/')
    return
  }
  if (isNative() && getApiBase()) {
    doTest(true)
  }
})
</script>

<template>
  <div class="setup-page">
    <StarField :density="0.00024" :shooting="true" />
    <div class="setup-glow" />

    <div class="setup-card glass">
      <div class="setup-brand">
        <span class="mark"><i /></span>
        <span class="brand-text">幻乐<em>FANTASY MUSIC</em></span>
      </div>

      <h1>连接你的幻乐服务器</h1>
      <p class="setup-desc">
        App 已内置全部页面与音频资源，只需要知道电脑在局域网里的地址。<br />
        换 Wi-Fi 或 IP 变了，回到这里改一下即可，无需重新安装。
      </p>

      <div class="field">
        <label class="field-label">服务器地址</label>
        <div class="setup-input">
          <AppIcon name="disc" :size="17" />
          <input
            v-model="base"
            class="input has-icon"
            inputmode="url"
            autocapitalize="off"
            autocorrect="off"
            spellcheck="false"
            placeholder="http://192.168.1.100:8080"
            @keyup.enter="save"
          />
        </div>
      </div>

      <div class="setup-actions">
        <button class="btn btn-ghost" :disabled="testing" @click="doTest(false)">
          {{ testing ? '检测中…' : '测试连接' }}
        </button>
        <button class="btn btn-primary" :disabled="saving || testing" @click="save">
          {{ saving ? '保存中…' : '保存并进入' }}
        </button>
      </div>

      <div v-if="status" class="setup-status" :class="statusType">
        <AppIcon :name="statusType === 'success' ? 'check' : 'close'" :size="15" />
        <span>{{ status }}</span>
      </div>

      <div v-if="serverInfo" class="server-meta">
        <span>{{ serverInfo.appName }}</span>
        <span>JWT {{ serverInfo.jwtExpireHours }}h</span>
        <span>{{ serverInfo.nacosConfigServer }}</span>
      </div>

      <details class="setup-tips">
        <summary>如何获取电脑的局域网地址？</summary>
        <ol>
          <li v-for="(step, index) in steps" :key="index">{{ step }}</li>
        </ol>
        <p class="tip-note">
          提示：地址只需填到端口，例如 <code>http://192.168.1.100:8080</code>，不要加 <code>/api</code>。
          若连接失败，优先检查 Windows 防火墙与「专用网络」配置文件。
        </p>
      </details>

      <p v-if="!isNative()" class="web-note">
        当前在浏览器中打开，Web 版无需配置服务器地址（由 Vite / Nginx 代理）。
        <router-link to="/">返回首页</router-link>
      </p>
    </div>

    <p class="setup-foot">幻乐 Fantasy Music · 移动端</p>
  </div>
</template>

<style scoped>
.setup-page {
  position: relative;
  min-height: 100vh;
  min-height: 100dvh;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: calc(32px + env(safe-area-inset-top, 0px)) 20px calc(28px + env(safe-area-inset-bottom, 0px));
  overflow: hidden;
}

.setup-glow {
  position: absolute;
  width: 760px;
  height: 760px;
  border-radius: 50%;
  background: radial-gradient(circle, rgba(125, 211, 252, 0.18), rgba(167, 139, 250, 0.1) 45%, transparent 68%);
  filter: blur(40px);
  pointer-events: none;
}

.setup-card {
  position: relative;
  z-index: 2;
  width: 100%;
  max-width: 460px;
  padding: 34px 30px 26px;
  background: rgba(10, 13, 24, 0.82);
  border: 1px solid rgba(255, 255, 255, 0.1);
  border-radius: 24px;
  box-shadow: 0 40px 120px -40px rgba(0, 0, 0, 1);
  backdrop-filter: blur(24px);
}

.setup-brand {
  display: flex;
  align-items: center;
  gap: 11px;
}

.mark {
  position: relative;
  width: 30px;
  height: 30px;
  border-radius: 50%;
  background: radial-gradient(circle at 30% 25%, #7dd3fc, #a78bfa 55%, #0b1020);
  box-shadow: 0 0 18px rgba(125, 211, 252, 0.4);
}

.mark i {
  position: absolute;
  inset: 42%;
  border-radius: 50%;
  background: #fff;
  box-shadow: 0 0 8px #fff;
}

.brand-text {
  font-size: 15px;
  font-weight: 700;
  letter-spacing: 0.08em;
}

.brand-text em {
  display: block;
  font-style: normal;
  font-size: 7.5px;
  letter-spacing: 0.3em;
  color: var(--text-faint);
  margin-top: 2px;
}

.setup-card h1 {
  margin-top: 24px;
  font-size: 24px;
  font-weight: 800;
  letter-spacing: -0.02em;
}

.setup-desc {
  margin-top: 12px;
  font-size: 12.5px;
  line-height: 1.85;
  color: var(--text-dim);
}

.field {
  margin-top: 26px;
}

.setup-input {
  position: relative;
  display: flex;
  align-items: center;
  color: var(--text-faint);
}

.setup-input > :deep(svg) {
  position: absolute;
  left: 15px;
  pointer-events: none;
}

.setup-input .input.has-icon {
  padding-left: 42px;
  height: 50px;
  font-size: 14px;
  letter-spacing: 0.01em;
}

.setup-actions {
  display: flex;
  gap: 12px;
  margin-top: 18px;
}

.setup-actions .btn {
  flex: 1;
  height: 46px;
}

.setup-status {
  display: flex;
  align-items: center;
  gap: 9px;
  margin-top: 16px;
  padding: 11px 14px;
  border-radius: 10px;
  font-size: 12.5px;
  line-height: 1.5;
}

.setup-status.success {
  color: #86efac;
  background: rgba(110, 231, 183, 0.08);
  border: 1px solid rgba(110, 231, 183, 0.22);
}

.setup-status.error {
  color: #fca5a5;
  background: rgba(248, 113, 113, 0.08);
  border: 1px solid rgba(248, 113, 113, 0.22);
}

.server-meta {
  display: flex;
  gap: 14px;
  flex-wrap: wrap;
  margin-top: 10px;
  font-size: 11px;
  color: var(--text-faint);
}

.setup-tips {
  margin-top: 26px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
  font-size: 12.5px;
  color: var(--text-dim);
}

.setup-tips summary {
  cursor: pointer;
  color: var(--text-dim);
  font-weight: 500;
}

.setup-tips summary:hover {
  color: var(--cyan);
}

.setup-tips ol {
  margin: 12px 0 0;
  padding-left: 20px;
  list-style: decimal;
  display: flex;
  flex-direction: column;
  gap: 8px;
  line-height: 1.6;
}

.tip-note {
  margin-top: 12px;
  font-size: 11.5px;
  color: var(--text-faint);
  line-height: 1.7;
}

.tip-note code {
  color: var(--cyan);
  font-size: 11px;
}

.web-note {
  margin-top: 18px;
  font-size: 12px;
  color: var(--text-faint);
  text-align: center;
}

.web-note a {
  color: var(--cyan);
}

.setup-foot {
  position: relative;
  z-index: 2;
  margin-top: 22px;
  font-size: 10px;
  letter-spacing: 0.24em;
  color: rgba(255, 255, 255, 0.28);
  text-transform: uppercase;
}
</style>
