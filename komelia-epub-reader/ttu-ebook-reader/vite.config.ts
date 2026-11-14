// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import {defineConfig} from 'vite'
import {svelte} from '@sveltejs/vite-plugin-svelte'
import {viteSingleFile} from 'vite-plugin-singlefile';
// fork: the bundled npm packages and their licences, for the app's open-source licences page
import {bundledLicenses} from '../bundled-licenses.mjs';

// https://vite.dev/config/
export default defineConfig({
  plugins: [
    svelte(),
    bundledLicenses('ttsu-licenses.json'),
    viteSingleFile({useRecommendedBuildConfig: true}),
  ],
  resolve: {
    alias: {
      $lib: "/src/lib",
    },
  },
  css: {
    preprocessorOptions: {
      scss: {
        api: 'modern-compiler' // or "modern"
      }
    }
  },
  build: {
    rollupOptions: {
      input: {
        app: './ttsu.html',
      },
    },
  },
})
