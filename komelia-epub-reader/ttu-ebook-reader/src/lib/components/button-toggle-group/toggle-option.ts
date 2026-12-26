// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
/**
 * @license BSD-3-Clause
 * Copyright (c) 2024, ッツ Reader Authors
 * All rights reserved.
 */

import {tr} from '$lib/words';

export interface ToggleOption<T> {
  id: T;
  text: string;
  /** fork: what the button is called, when its text doesn't say it (a theme's is a sample). */
  name?: string;
  style?: Record<string, string>;
  thickBorders?: boolean;
  showIcons?: boolean;
}

export const optionsForToggle: ToggleOption<boolean>[] = [
  {
    id: false,
    get text() { return tr('off') }
  },
  {
    id: true,
    get text() { return tr('on') }
  }
];
