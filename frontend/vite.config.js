import { defineConfig } from 'vite'
import vue from '@vitejs/plugin-vue'
import { fileURLToPath, URL } from 'node:url'
import os from 'node:os'

const PRIVATE_IPV4 = /^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/
// 虚拟网卡（VMware / VirtualBox / WSL / Hyper-V / Docker 等）通常不是手机能访问的地址
const VIRTUAL_IFACE = /(vmware|virtualbox|vethernet|hyper-v|wsl|docker|loopback|tailscale|zerotier|utun)/i
const PHYSICAL_IFACE = /(wi-?fi|wlan|无线|以太网|ethernet|eth\d|en\d)/i

/** 收集本机可用于手机访问的局域网 IPv4 地址 */
function lanAddresses() {
  const found = []
  for (const [name, entries] of Object.entries(os.networkInterfaces())) {
    for (const entry of entries || []) {
      if (entry.family !== 'IPv4' || entry.internal) continue
      if (!PRIVATE_IPV4.test(entry.address)) continue
      if (VIRTUAL_IFACE.test(name)) continue
      found.push({ name, address: entry.address })
    }
  }
  const physical = found.filter((item) => PHYSICAL_IFACE.test(item.name))
  return (physical.length ? physical : found).slice(0, 3)
}

/**
 * 在 Vite 打印 Local / Network 之后，追加「手机访问」局域网地址，
 * 手机与电脑连同一 Wi-Fi 即可用该地址打开开发站点（/api 仍走 Vite 代理到网关 8080）。
 */
function lanAddressPlugin() {
  return {
    name: 'fantasy-lan-address',
    configureServer(server) {
      const printUrls = server.printUrls.bind(server)
      server.printUrls = () => {
        printUrls()
        const port = server.config.server.port || 5173
        const addresses = lanAddresses()
        if (!addresses.length) {
          server.config.logger.info('  ➜  手机访问:  未检测到局域网 IPv4，请检查 Wi-Fi / 以太网连接')
          return
        }
        addresses.forEach((item, index) => {
          const label = index === 0 ? '手机访问' : '        '
          server.config.logger.info(
            `  ➜  ${label}:  http://${item.address}:${port}/   (${item.name})`
          )
        })
        server.config.logger.info(
          '     手机与电脑连同一 Wi-Fi；打不开时以管理员运行 scripts\\open-firewall.ps1 放行 5173'
        )
      }
    }
  }
}

// 开发环境把 /api、/uploads 代理到 Spring Cloud Gateway（8080）
export default defineConfig({
  plugins: [vue(), lanAddressPlugin()],
  resolve: {
    alias: {
      '@': fileURLToPath(new URL('./src', import.meta.url))
    }
  },
  server: {
    host: '0.0.0.0',
    port: 5173,
    // Vite 6 会校验 Host 头（只放行 localhost / IP）。用 Cloudflare 隧道、ngrok 这类
    // 临时域名给不在同一局域网的同学看时，宿主名是 xxx.trycloudflare.com，
    // 不放行会被拦成「Blocked request. This host is not allowed」。开发服务器本来就只
    // 给本机演示用，这里放开；生产部署走 Nginx，不经过这里。
    allowedHosts: true,
    watch: {
      // Windows 上 Vite 重载配置（改 vite.config.js / .env*）时会先写一份临时副本再监听它，
      // 这台机器上偶发 EBUSY（文件被占用）直接让 dev server 崩掉。忽略这些临时目录即可。
      // public/audio 是纯静态资源（大音频复制进来时 Windows 会锁文件，监听会 EBUSY 崩溃），
      // 不参与 HMR，忽略后仍可由 Vite 正常访问 /audio/**。
      ignored: ['**/*.tmpdir/**', '**/*.tmp', '**/public/audio/**']
    },
    proxy: {
      '/api': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      },
      '/uploads': {
        target: 'http://127.0.0.1:8080',
        changeOrigin: true
      }
    }
  },
  build: {
    outDir: 'dist',
    chunkSizeWarningLimit: 1200
  }
})
