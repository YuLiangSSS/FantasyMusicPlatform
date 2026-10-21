export function formatTime(seconds) {
  const s = Number(seconds)
  if (!Number.isFinite(s) || s < 0) return '00:00'
  const total = Math.floor(s)
  const m = Math.floor(total / 60)
  const sec = total % 60
  return `${String(m).padStart(2, '0')}:${String(sec).padStart(2, '0')}`
}

export function formatCount(value) {
  const n = Number(value) || 0
  if (n >= 100000000) return (n / 100000000).toFixed(1).replace(/\.0$/, '') + '亿'
  if (n >= 10000) return (n / 10000).toFixed(1).replace(/\.0$/, '') + '万'
  return String(n)
}

export function formatDate(value) {
  if (!value) return ''
  const str = String(value)
  if (str.length >= 10) return str.slice(0, 10)
  return str
}

export function initialOf(name) {
  if (!name) return '幻'
  return String(name).trim().slice(0, 1).toUpperCase()
}

export function maskPhone(phone) {
  if (!phone || phone.length < 7) return phone || ''
  return phone.slice(0, 3) + '****' + phone.slice(-4)
}

export function greeting() {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
}
