<!-- Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork". -->
<script lang="ts">
  import {tr} from '$lib/words';
  import {faArrowLeft} from '@fortawesome/free-solid-svg-icons';
  import Fa from 'svelte-fa';
  import {baseHeaderClasses, baseIconClasses} from '$lib/css-classes';
  import {dummyFn} from "$lib/functions/utils";

  interface Props {
    onExit: () => void;
  }

  let {onExit}: Props = $props()


</script>

<div class={baseHeaderClasses}>
  <div class="flex justify-end md:px-8">
    <div
        tabindex="0"
        role="button"
        title={tr('return')}
        class={baseIconClasses}
        onclick={onExit}
        onkeyup={dummyFn}
    >
      <Fa icon={faArrowLeft}/>
    </div>
  </div>
</div>
