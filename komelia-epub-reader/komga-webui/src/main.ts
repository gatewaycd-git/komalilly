// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import {registerPlugins} from '@/plugins'
import App from './App.vue'
import vuetify from '@/plugins/vuetify'
import {createApp} from 'vue'
import {createI18n} from "vue-i18n";
import en from './locales/en.json'
import './external'
import ExternalFunctions from "@/external";

export const externalFunctions = new ExternalFunctions()

const i18n = createI18n({
  locale: 'en',
  fallbackLocale: 'en',
  messages: {
    en: en
  },
})
const app = createApp(App)
registerPlugins(app)
app.use(i18n)
// fork: take the Komelia app's theme (light/dark, accent, surfaces) before showing anything
async function applyAppTheme() {
  try {
    const theme = window.getAppTheme ? (await window.getAppTheme()).result : null
    if (!theme) return
    const name = theme.dark ? 'dark' : 'light'
    Object.assign(vuetify.theme.themes.value[name].colors, {
      primary: theme.primary,
      'on-primary': theme.onPrimary,
      secondary: theme.primary,
      'on-secondary': theme.onPrimary,
      background: theme.background,
      'on-background': theme.onSurface,
      surface: theme.surface,
      'on-surface': theme.onSurface,
      'surface-variant': theme.surfaceVariant,
      'on-surface-variant': theme.onSurfaceVariant,
    })
    vuetify.theme.global.name.value = name
  } catch (e) {
    console.warn('app theme not applied', e)
  }
}

applyAppTheme().finally(() => app.mount('#app'))

