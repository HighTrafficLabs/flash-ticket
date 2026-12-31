<script lang="ts">
	import type { Snippet } from 'svelte';

	let { children }: { children: Snippet } = $props();
</script>

<p role="status">{@render children()}</p>

<style>
	p {
		min-height: 60vh;
		padding-block: 2rem;
		color: var(--ink-soft);
		/* 금방 끝나면 보이지 않게 한다 */
		animation: appear 0s 0.3s backwards;
	}

	@keyframes appear {
		from {
			visibility: hidden;
		}
	}
</style>
