import http from './http'

/**
 * AI 能力（歌词生成；歌曲审核由后端在「提交审核」时自动完成）。
 *
 * 后端是 fantasy-ai-service（网关 /api/ai/**，需要登录）：未配置大模型时歌词生成会走模板兜底。
 */
export const aiApi = {
  health: () => http.get('/ai/health'),
  /** 生成 LRC 歌词：{ title, genre, mood, duration } → { lyrics, fallback, model } */
  generateLyrics: (data) => http.post('/ai/lyrics', data)
}

export default aiApi
