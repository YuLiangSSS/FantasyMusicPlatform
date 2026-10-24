import { onBeforeUnmount, ref } from 'vue'
import { authApi } from '@/api/user'
import { useToastStore } from '@/stores/toast'

const PHONE_RE = /^1[3-9]\d{9}$/

/**
 * 登录/注册页共用的短信验证码逻辑：手机号、验证码、发送倒计时、测试号码回显
 */
export function useSmsCode(scene = 'LOGIN') {
  const toast = useToastStore()
  const phone = ref('')
  const code = ref('')
  const sending = ref(false)
  const countdown = ref(0)
  const hint = ref('')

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
    const target = phone.value.trim()
    if (!PHONE_RE.test(target)) {
      toast.error('请输入 11 位手机号')
      return false
    }
    sending.value = true
    try {
      const data = await authApi.sendSmsCode({ phone: target, scene })
      if (data?.devCode) {
        code.value = data.devCode
        hint.value = `测试号码验证码 ${data.devCode} 已自动填入（不会真正发短信）`
      } else {
        hint.value = `验证码已发送至 ${data?.phone || target}，5 分钟内有效`
      }
      startCountdown(data?.resendAfter || 60)
      toast.success('验证码已发送')
      return true
    } catch (e) {
      toast.error(e.message || '验证码发送失败')
      return false
    } finally {
      sending.value = false
    }
  }

  onBeforeUnmount(() => {
    if (timer) clearInterval(timer)
  })

  return { phone, code, sending, countdown, hint, send }
}
