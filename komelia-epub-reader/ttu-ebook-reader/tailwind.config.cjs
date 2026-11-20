// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia): the reader's controls follow the app theme.
/* eslint-disable global-require */
const plugin = require('tailwindcss/plugin');

const config = {
  content: ['./src/**/*.{html,js,svelte,ts}'],
  theme: {
    extend: {
      fontFamily: {
        sans: ['Noto Sans JP', 'sans-serif'],
        serif: ['Noto Serif JP', 'serif']
      },
      colors: {
        'background-color': 'var(--background-color)',
        // fork: the app's colours for the reader's controls (see app.scss)
        'app-bar': 'var(--app-bar)',
        'app-on-bar': 'var(--app-on-bar)',
        'app-primary': 'var(--app-primary)',
        'app-on-primary': 'var(--app-on-primary)',
        'app-surface': 'var(--app-surface)',
        'app-on-surface': 'var(--app-on-surface)',
        'app-outline': 'var(--app-outline)',
        'app-tooltip': 'var(--app-tooltip)',
        'app-on-tooltip': 'var(--app-on-tooltip)'
      },
      spacing: {
        21: '5.25rem'
      },
      maxWidth: {
        '60vw': '60vw'
      }
    }
  },
  plugins: [
    require('@tailwindcss/aspect-ratio'),
    require('@tailwindcss/forms'),
    plugin(({ addUtilities }) => {
      addUtilities(require('./tailwindcss/material-elevation.cjs'));
    })
  ],
  safelist: [
    {
      pattern: /grid-cols-(2|3)/,
      variants: ['md']
    },
    'animate-[pulse_0.5s_cubic-bezier(0.4,0,0.6,1)_1]',
    'animate-[pulse_1s_cubic-bezier(0.4,0,0.6,1)_infinite]'
  ]
};

module.exports = config;
