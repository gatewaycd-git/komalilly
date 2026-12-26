<!-- Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork". -->
<script lang="ts">
  import {tr} from '$lib/words';
  import { createEventDispatcher } from 'svelte';
  import { buttonClasses } from '$lib/css-classes';
  import DialogTemplate from '$lib/components/dialog-template.svelte';
  import Ripple from '$lib/components/ripple.svelte';

  export let title: string;

  export let message: string;

  const dispatch = createEventDispatcher<{
    close: void;
  }>();
</script>

<DialogTemplate>
  <svelte:fragment slot="header">{title}</svelte:fragment>
  <svelte:fragment slot="content">
    <p>{message}</p>
  </svelte:fragment>
  <svelte:fragment slot="footer">
    <button class={buttonClasses} on:click={() => dispatch('close')}>
      {tr('close')}
      <Ripple />
    </button>
  </svelte:fragment>
</DialogTemplate>
