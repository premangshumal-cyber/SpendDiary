import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'
import { VitePWA } from 'vite-plugin-pwa'

const base = '/SpendDiary/'
export default defineConfig(({ mode }) => ({
  base: mode === 'android' ? '/' : base,
  build: { outDir: mode === 'android' ? 'dist-android' : 'dist' },
  plugins: [
    react(),
    mode !== 'android' &&
      VitePWA({
        injectRegister: false,
        registerType: 'prompt',
        manifest: {
          id: base,
          name: 'SpendDiary',
          short_name: 'SpendDiary',
          start_url: base,
          scope: base,
          display: 'standalone',
          background_color: '#ffffff',
          theme_color: '#ffffff',
          icons: [192, 512].map((size) => ({
            src: base + 'icon-' + size + '.png',
            sizes: size + 'x' + size,
            type: 'image/png',
            purpose: 'any maskable',
          })),
        },
        workbox: {
          cacheId: 'spenddiary',
          globPatterns: ['**/*.{html,css,js,woff2,png,webp}'],
          navigateFallback: base + 'index.html',
          navigateFallbackAllowlist: [/^\/SpendDiary\//],
          cleanupOutdatedCaches: true,
          skipWaiting: false,
          clientsClaim: true,
        },
      }),
  ],
}))
