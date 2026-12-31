<script lang="ts">
	import type { Snippet } from 'svelte';

	interface Props {
		title: string;
		children: Snippet;
		action?: Snippet;
	}

	let { title, children, action }: Props = $props();
</script>

<section>
	<h1>{title}</h1>
	<p>{@render children()}</p>
	{#if action}<div class="action">{@render action()}</div>{/if}
</section>

<style>
	section {
		max-width: 34rem;
		padding-block: clamp(2rem, 8vh, 5rem);
	}

	h1 {
		font-size: clamp(1.75rem, 6vw, 2.5rem);
		font-weight: 800;
	}

	p {
		margin-top: 0.75rem;
		color: var(--ink-soft);
	}

	.action {
		margin-top: 2rem;
	}
</style>
