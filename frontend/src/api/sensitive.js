import http from './http'

/** 敏感词库管理（SRS BR-08，管理员） */
export const sensitiveApi = {
  words: () => http.get('/library/sensitive/words'),
  addWord: (word) => http.post('/library/sensitive/words', { word }),
  removeWord: (id) => http.delete(`/library/sensitive/words/${id}`),
  hits: (params) => http.get('/library/sensitive/hits', { params })
}
