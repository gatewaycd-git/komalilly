// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia): the reader's controls follow the app theme.
import {mount} from 'svelte'
import './app.scss'
import App from './App.svelte'
import {externalFunctions, type AppTheme} from '$lib/external'
import {useLanguage} from '$lib/words'

// fork: the reader's controls (header, menus, settings, dialogs) take the app's colours; the reading
// page keeps the reader's own reading themes
function applyAppTheme(theme: AppTheme | null) {
  if (!theme) return
  const root = document.documentElement.style
  root.setProperty('--app-bar', theme.surfaceVariant)
  root.setProperty('--app-on-bar', theme.onSurface)
  root.setProperty('--app-primary', theme.primary)
  root.setProperty('--app-on-primary', theme.onPrimary)
  root.setProperty('--app-surface', theme.surface)
  root.setProperty('--app-on-surface', theme.onSurface)
  root.setProperty('--app-outline', theme.onSurfaceVariant)
  root.setProperty('--app-tooltip', theme.onSurface)
  root.setProperty('--app-on-tooltip', theme.surface)
  // the settings page's background and text
  root.setProperty('--background-color', theme.background)
  root.setProperty('--font-color', theme.onSurface)
  root.setProperty('color-scheme', theme.dark ? 'dark' : 'light')
}

// ask before mounting so the controls don't flash in the default colours, or in English; never wait more than half a second
const app = Promise.race([
  Promise.all([
    externalFunctions.getAppTheme().then(applyAppTheme),
    externalFunctions.getLanguage().then(useLanguage),
  ]),
  new Promise((resolve) => setTimeout(resolve, 500)),
]).then(() => mount(App, {
  target: document.getElementById('app')!,
}))

declare global {
  interface HTMLElement {
    scrollIntoViewIfNeeded(arg?: boolean): void;
  }
  interface Navigator {
    msMaxTouchPoints: number;
    standalone: boolean | undefined;
  }
}

export default app
