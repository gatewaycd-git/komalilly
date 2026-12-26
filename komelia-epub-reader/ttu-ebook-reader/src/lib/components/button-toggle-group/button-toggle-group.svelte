<!-- Modified in this fork of Komelia (https://github.com/Snd-R/Komelia): the reader's controls follow the app theme. -->
<script lang="ts">
  import {faPen, faTrash} from '@fortawesome/free-solid-svg-icons';
  import type {ToggleOption} from '$lib/components/button-toggle-group/toggle-option';
  import Ripple from '$lib/components/ripple.svelte';
  import {availableThemes} from '$lib/data/theme-option';
  import {createEventDispatcher} from 'svelte';
  import Fa from 'svelte-fa';

  export let options: ToggleOption<any>[];
  export let selectedOptionId: any;

  const dispatch = createEventDispatcher<{
    edit: string;
    delete: string;
  }>();

  function mapToStyleString(style: Record<string, any> | undefined) {
    if (!style) return '';

    return Object.entries(style)
      .map(([key, value]) => `${key}: ${value}`)
      .join(';');
  }
</script>

<div class="-m-1 flex flex-wrap">
  {#each options as option}
    <div class="flex">
      <button
          title={option.name ?? option.text}
          class="m-1 rounded-md border-2 p-2 text-lg"
          class:border-4={option.thickBorders && option.id === selectedOptionId}
          class:border-app-primary={option.id === selectedOptionId}
          class:border-app-outline={option.id !== selectedOptionId}
          class:bg-app-primary={option.id === selectedOptionId}
          class:text-app-on-primary={(option.id === selectedOptionId)}
          class:bg-app-surface={(option.id !== selectedOptionId )}
          class:text-app-on-surface={(option.id !== selectedOptionId )}
          style={mapToStyleString(option.style)}
          on:click={() => (selectedOptionId = option.id)}
      >
        {option.text}
        <Ripple/>
      </button>
      {#if option.showIcons && option.id === selectedOptionId && !availableThemes.has(option.id)}
        <div class="flex flex-col justify-around mr-2">
          <button on:click={() => dispatch('edit', option.id)}>
            <Fa icon={faPen}/>
          </button>
          <button on:click={() => dispatch('delete', option.id)}>
            <Fa icon={faTrash}/>
          </button>
        </div>
      {/if}
    </div>
  {/each}

  <slot/>
</div>
