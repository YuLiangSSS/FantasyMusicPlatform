import http from './http'

/**
 * AI 能力（音频审核 / 歌词生成）。
 *
 * 后端是 fantasy-ai-service（网关 /api/ai/**，需要登录）：未配置大模型时会自动降级，
 * 歌词走模板、音频审核只做敏感词扫描，接口本身不会失败。
 */
export const aiApi = {
  health: () => http.get('/ai/health'),
  /** 审核歌曲音频：{ audioUrl, title, lyric } → { level, reason, transcript, ... } */
  moderateAudio: (data) => http.post('/ai/moderate/audio', data),
  /** 生成 LRC 歌词：{ title, genre, mood, duration } → { lyrics, fallback, model } */
  generateLyrics: (data) => http.post('/ai/lyrics', data)
}

export default aiApi
