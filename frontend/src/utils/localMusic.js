/**
 * 本地导入歌曲（纯前端 IndexedDB 存储）
 *
 * 设计约定：
 * - 数据库 fantasy_local_music / 对象仓库 songs（keyPath = id）；
 * - 本地歌曲 id 使用负数 -Date.now()，避免与平台歌曲 ID 冲突；
 * - 音频二进制（blob）只保存在本机浏览器/App 内，绝不上传服务器；
 * - 本地歌曲没有论坛、不参与播放量统计、没有歌词。
 */

const DB_NAME = 'fantasy_local_music'
const DB_VERSION = 1
const STORE_NAME = 'songs'

const AUDIO_EXT_RE = /\.(mp3|wav|flac|m4a|aac|ogg|oga|opus|weba|webm|wma|aiff?|ape)$/i
const AUDIO_MIME_RE = /^audio\//i

let dbPromise = null

/** 当前环境是否支持 IndexedDB 本地音乐存储 */
export function isLocalMusicSupported() {
  try {
    return typeof indexedDB !== 'undefined' && indexedDB !== null
  } catch {
    return false
  }
}

function openDB() {
  if (dbPromise) return dbPromise
  dbPromise = new Promise((resolve, reject) => {
    if (!isLocalMusicSupported()) {
      reject(new Error('当前环境不支持本地音乐存储'))
      return
    }
    let request
    try {
      request = indexedDB.open(DB_NAME, DB_VERSION)
    } catch (e) {
      reject(e || new Error('打开本地音乐数据库失败'))
      return
    }
    request.onupgradeneeded = () => {
      const db = request.result
      if (!db.objectStoreNames.contains(STORE_NAME)) {
        db.createObjectStore(STORE_NAME, { keyPath: 'id' })
      }
    }
    request.onsuccess = () => resolve(request.result)
    request.onerror = () => reject(request.error || new Error('打开本地音乐数据库失败'))
    request.onblocked = () => reject(new Error('本地音乐数据库被其他页面占用，请关闭其他标签页后重试'))
  })
  return dbPromise
}

/** 读取全部本地歌曲记录（按导入时间倒序） */
export async function listLocalSongs() {
  const db = await openDB()
  const records = await new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readonly')
    const request = tx.objectStore(STORE_NAME).getAll()
    request.onsuccess = () => resolve(request.result || [])
    request.onerror = () => reject(request.error || new Error('读取本地音乐失败'))
  })
  return records
    .slice()
    .sort((a, b) => (Number(b.createTime) || 0) - (Number(a.createTime) || 0))
    .map((record) => ({ ...record, isLocal: true }))
}

function putRecord(record) {
  return openDB().then(
    (db) =>
      new Promise((resolve, reject) => {
        const tx = db.transaction(STORE_NAME, 'readwrite')
        const request = tx.objectStore(STORE_NAME).put(record)
        request.onsuccess = () => resolve(request.result)
        request.onerror = () => reject(request.error || new Error('写入本地音乐失败'))
        tx.onabort = () => reject(tx.error || new Error('写入本地音乐被中断'))
      })
  )
}

/** 从本机删除一首本地歌曲 */
export async function deleteLocalSong(id) {
  const db = await openDB()
  return new Promise((resolve, reject) => {
    const tx = db.transaction(STORE_NAME, 'readwrite')
    const request = tx.objectStore(STORE_NAME).delete(id)
    request.onsuccess = () => resolve()
    request.onerror = () => reject(request.error || new Error('删除本地音乐失败'))
    tx.onabort = () => reject(tx.error || new Error('删除本地音乐被中断'))
  })
}

/** 获取（必要时创建）歌曲的 blob objectURL，用于 <audio> 播放 */
export function objectUrlOf(song) {
  if (!song) return ''
  if (song.audioUrl) return song.audioUrl
  if (!song.blob) return ''
  try {
    song.audioUrl = URL.createObjectURL(song.blob)
    return song.audioUrl
  } catch {
    return ''
  }
}

/** 释放 blob objectURL（删除本地歌曲 / 页面卸载时可选调用） */
export function releaseObjectUrl(song) {
  if (!song || !song.audioUrl) return
  const url = String(song.audioUrl)
  if (url.startsWith('blob:')) {
    try {
      URL.revokeObjectURL(url)
    } catch {
      /* 忽略释放失败 */
    }
  }
  try {
    delete song.audioUrl
  } catch {
    song.audioUrl = ''
  }
}

/** 文件是否可能是浏览器可播放的音频 */
export function isAudioFile(file) {
  if (!file) return false
  const type = String(file.type || '')
  if (AUDIO_MIME_RE.test(type)) return true
  return AUDIO_EXT_RE.test(String(file.name || ''))
}

/**
 * 解析文件名「歌手 - 歌名」
 * 支持带空格/不带空格的半角与全角连接符：- – — ｜
 * 解析失败时歌名取文件名，歌手返回空串（由调用方显示「未知歌手」）
 */
export function parseFileName(fileName) {
  const base = String(fileName || '')
    .replace(/\.[^./\\]+$/, '')
    .trim()
  if (!base) return { artist: '', title: '未知音频' }

  let parts = base.split(/\s+[-–—|｜]\s+/)
  if (parts.length < 2) {
    const match = base.match(/^([^-–—|｜]+)[-–—|｜]([^-–—|｜]+)$/)
    if (match) parts = [match[1], match[2]]
  }
  if (parts.length >= 2) {
    const artist = parts.shift().trim()
    const title = parts.join(' - ').trim()
    if (artist && title) return { artist, title }
  }
  return { artist: '', title: base }
}

/** 读取音频时长（秒），失败返回 0；超时 8 秒兜底 */
export function readAudioDuration(blob) {
  return new Promise((resolve) => {
    let url = ''
    let settled = false
    const audio = new Audio()
    let timer = null
    const finish = (value) => {
      if (settled) return
      settled = true
      if (timer) clearTimeout(timer)
      audio.onloadedmetadata = null
      audio.onerror = null
      try {
        audio.removeAttribute('src')
        audio.load()
      } catch {
        /* 忽略清理异常 */
      }
      if (url) {
        try {
          URL.revokeObjectURL(url)
        } catch {
          /* 忽略释放失败 */
        }
      }
      resolve(value)
    }
    try {
      url = URL.createObjectURL(blob)
    } catch {
      finish(0)
      return
    }
    timer = setTimeout(() => finish(0), 8000)
    audio.preload = 'metadata'
    audio.onloadedmetadata = () => {
      const duration = Number(audio.duration)
      finish(Number.isFinite(duration) && duration > 0 ? Math.round(duration) : 0)
    }
    audio.onerror = () => finish(0)
    audio.src = url
  })
}

/** 按歌曲 id 生成内联 SVG 星空渐变封面（data URI） */
export function coverOf(id) {
  const seed = Math.abs(Number(id) || 1)
  const hue = seed % 360
  const hue2 = (hue + 68) % 360
  let rand = seed % 2147483647
  const next = () => {
    rand = (rand * 16807) % 2147483647
    return rand / 2147483647
  }
  let stars = ''
  for (let i = 0; i < 16; i += 1) {
    const x = (next() * 280 + 10).toFixed(1)
    const y = (next() * 210 + 8).toFixed(1)
    const r = (next() * 1.5 + 0.5).toFixed(2)
    const o = (next() * 0.6 + 0.3).toFixed(2)
    stars += `<circle cx="${x}" cy="${y}" r="${r}" fill="#fff" opacity="${o}"/>`
  }
  const svg =
    `<svg xmlns="http://www.w3.org/2000/svg" width="300" height="300" viewBox="0 0 300 300">` +
    `<defs>` +
    `<linearGradient id="bg" x1="0" y1="0" x2="1" y2="1">` +
    `<stop offset="0" stop-color="hsl(${hue}, 68%, 23%)"/>` +
    `<stop offset="0.55" stop-color="hsl(${hue2}, 62%, 15%)"/>` +
    `<stop offset="1" stop-color="#05060d"/>` +
    `</linearGradient>` +
    `<radialGradient id="glow" cx="0.74" cy="0.22" r="0.62">` +
    `<stop offset="0" stop-color="hsl(${hue2}, 92%, 80%)" stop-opacity="0.9"/>` +
    `<stop offset="1" stop-color="hsl(${hue2}, 92%, 80%)" stop-opacity="0"/>` +
    `</radialGradient>` +
    `</defs>` +
    `<rect width="300" height="300" fill="url(#bg)"/>` +
    `<rect width="300" height="300" fill="url(#glow)"/>` +
    stars +
    `<circle cx="236" cy="64" r="40" fill="none" stroke="hsl(${hue2}, 90%, 80%)" stroke-opacity="0.28" stroke-width="1.5"/>` +
    `<circle cx="236" cy="64" r="53" fill="none" stroke="hsl(${hue}, 90%, 80%)" stroke-opacity="0.14" stroke-width="1"/>` +
    `<text x="26" y="276" fill="#ffffff" fill-opacity="0.82" font-family="Inter, PingFang SC, sans-serif" font-size="15" letter-spacing="5">LOCAL</text>` +
    `</svg>`
  // 额外转义括号/单引号，保证 data URI 直接用在 CSS url(...) 中也合法
  const encoded = encodeURIComponent(svg)
    .replace(/\(/g, '%28')
    .replace(/\)/g, '%29')
    .replace(/'/g, '%27')
  return `data:image/svg+xml;charset=utf-8,${encoded}`
}

/** 把数据库记录包装成运行时可播放对象（附 isLocal / audioUrl） */
export function toRuntimeSong(record) {
  if (!record) return null
  const song = { ...record, isLocal: true }
  objectUrlOf(song)
  return song
}

/** 文件大小格式化：1.2 MB / 860 KB / 512 B */
export function formatFileSize(bytes) {
  const n = Number(bytes) || 0
  if (n <= 0) return '未知大小'
  if (n < 1024) return `${n} B`
  if (n < 1024 * 1024) return `${(n / 1024).toFixed(1).replace(/\.0$/, '')} KB`
  if (n < 1024 * 1024 * 1024) return `${(n / 1024 / 1024).toFixed(1).replace(/\.0$/, '')} MB`
  return `${(n / 1024 / 1024 / 1024).toFixed(2).replace(/\.?0+$/, '')} GB`
}

/**
 * 批量导入本地音频文件
 * @param {FileList|File[]} files 用户选择的文件
 * @param {(progress: {done:number,total:number,percent:number,current:string}) => void} [onProgress]
 * @returns {Promise<{total:number, imported:object[], failed:{fileName:string,message:string}[]}>}
 */
export async function importLocalFiles(files, onProgress) {
  const list = Array.from(files || [])
  const total = list.length
  const imported = []
  const failed = []
  let done = 0
  const report = (current) => {
    if (typeof onProgress !== 'function') return
    try {
      onProgress({ done, total, percent: total ? Math.round((done / total) * 100) : 100, current })
    } catch {
      /* 进度回调异常不影响导入 */
    }
  }

  report('')
  for (let index = 0; index < list.length; index += 1) {
    const file = list[index]
    try {
      if (!file || typeof file.size !== 'number') throw new Error('文件无效')
      if (!isAudioFile(file)) throw new Error('不是可识别的音频文件')
      const blob = file instanceof Blob ? file : new Blob([file], { type: file.type || 'audio/mpeg' })
      const { artist, title } = parseFileName(file.name)
      const id = -(Date.now() + index)
      const duration = await readAudioDuration(blob)
      const record = {
        id,
        title,
        artist: artist || '未知歌手',
        album: '本地导入',
        fileName: file.name,
        mimeType: file.type || blob.type || 'audio/mpeg',
        size: Number(file.size) || blob.size || 0,
        duration,
        coverUrl: coverOf(id),
        createTime: Date.now(),
        blob
      }
      await putRecord(record)
      imported.push(toRuntimeSong(record))
    } catch (e) {
      failed.push({ fileName: file?.name || '未知文件', message: e?.message || '导入失败' })
    } finally {
      done += 1
      report(file?.name || '')
    }
  }
  return { total, imported, failed }
}
