/**
 * 解析 LRC 歌词文本
 * 支持：[mm:ss.xx] / [mm:ss.xxx] / 一行多个时间标签 / 元信息标签
 */
export function parseLrc(text) {
  if (!text) return []
  const lines = String(text).split(/\r?\n/)
  const result = []
  const timeReg = /\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?\]/g

  for (const raw of lines) {
    const line = raw.trim()
    if (!line) continue
    timeReg.lastIndex = 0
    const times = []
    let match
    while ((match = timeReg.exec(line)) !== null) {
      const min = parseInt(match[1], 10)
      const sec = parseInt(match[2], 10)
      const ms = match[3] ? parseInt(match[3].padEnd(3, '0'), 10) : 0
      times.push(min * 60 + sec + ms / 1000)
    }
    if (!times.length) continue
    const content = line.replace(timeReg, '').trim()
    for (const time of times) {
      result.push({ time, text: content || '♪' })
    }
  }
  return result.sort((a, b) => a.time - b.time)
}

export function activeLyricIndex(lyrics, currentTime) {
  if (!lyrics || !lyrics.length) return -1
  let index = 0
  for (let i = 0; i < lyrics.length; i++) {
    if (lyrics[i].time <= currentTime + 0.15) index = i
    else break
  }
  return index
}
