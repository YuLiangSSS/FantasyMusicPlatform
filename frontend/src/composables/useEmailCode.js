import { onBeforeUnmount, ref } from 'vue'
import { authApi } from '@/api/user'

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

/**
 * 登录/注册页共用的邮箱验证码逻辑：邮箱、验证码、发送倒计时、错误提示、测试邮箱回显
 */
export function useEmailCode(scene = 'LOGIN') {
  const email = ref('')
  const code = ref('')
  const sending = ref(false)
  const countdown = ref(0)
  const hint = ref('')
  const error = ref('')

  let timer = null

  function startCountdown(seconds) {
    countdown.value = seconds > 0 ? seconds : 60
    if (timer) clearInterval(timer)
    timer = setInterval(() => {
      countdown.value -= 1
      if (countdown.value <= 0) {
        clearInterval(timer)
        timer = null
        countdown.value = 0
      }
    }, 1000)
  }

  async function send() {
    hint.value = ''
    error.value = ''
    const target = email.value.trim()
    if (!EMAIL_RE.test(target)) {
      error.value = '请输入有效邮箱'
      return false
    }
    sending.value = true
    try {
      const data = await authApi.sendEmailCode({ email: target, scene })
      if (data?.devCode) {
        code.value = data.devCode
        hint.value = `测试邮箱验证码 ${data.devCode} 已自动填入（不会真正发邮件）`
      } else {
        hint.value = `验证码已发送至 ${data?.email || target}，5 分钟内有效`
      }
      startCountdown(data?.resendAfter || 60)
      return true
    } catch (e) {
      error.value = e.message || '验证码发送失败'
      return false
    } finally {
      sending.value = false
    }
  }

  onBeforeUnmount(() => {
    if (timer) clearInterval(timer)
  })

  return { email, code, sending, countdown, hint, error, send }
}
