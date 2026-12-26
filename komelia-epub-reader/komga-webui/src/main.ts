// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
import {registerPlugins} from '@/plugins'
import App from './App.vue'
import vuetify from '@/plugins/vuetify'
import {createApp} from 'vue'
import {createI18n} from "vue-i18n";
import {pickLanguage} from '../../shared/language'
import './external'
import ExternalFunctions from "@/external";

export const externalFunctions = new ExternalFunctions()

// fork: every language there is a file for (locales/de.json, say); a text one doesn't have yet is in English
const files = import.meta.glob<Record<string, any>>('./locales/*.json', {eager: true, import: 'default'})
const messages = Object.fromEntries(
  Object.entries(files).map(([path, texts]) => [path.split('/').pop()!.slice(0, -5), texts])
)

async function appLanguage() {
  try {
    return window.getLanguage ? (await window.getLanguage()).result : null
  } catch (e) {
    console.warn('app language not known', e)
    return null
  }
}

const app = createApp(App)
registerPlugins(app)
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

async function start() {
  const [language] = await Promise.all([appLanguage(), applyAppTheme()])
  const locale = pickLanguage(language, Object.keys(messages))
  app.use(createI18n({locale, fallbackLocale: 'en', messages}))
  app.mount('#app')
}

start()

