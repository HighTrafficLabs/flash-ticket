<script lang="ts">
	import { resolve } from '$app/paths';
	import type { LayoutProps } from './$types';
	import '../app.css';

	let { children }: LayoutProps = $props();
</script>

<header>
	<a href={resolve('/')}>플래시 티켓</a>
</header>

<main>
	{@render children()}
</main>

<style>
	header,
	main {
		width: 100%;
		max-width: 76rem;
		margin-inline: auto;
		padding-inline: var(--gutter);
	}

	header {
		padding-block: 0.75rem;
	}

	a {
		display: inline-flex;
		align-items: center;
		min-height: 2.75rem;
		font-weight: 800;
		text-decoration: none;
	}

	a:hover {
		text-decoration: underline;
		text-underline-offset: 0.3em;
	}

	main {
		padding-bottom: 3rem;
	}
</style>
