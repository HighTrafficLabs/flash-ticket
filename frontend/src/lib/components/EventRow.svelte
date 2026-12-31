<script lang="ts">
	import { resolve } from '$app/paths';
	import type { ShowEvent } from '#lib/api/client.ts';
	import { tapeColor } from '#lib/tape/color.ts';
	import DateLabel from './DateLabel.svelte';

	let { event }: { event: ShowEvent } = $props();

	const STATUS_TEXT = {
		PUBLISHED: '예매할 수 있어요',
		DRAFT: '아직 예매 전이에요',
		CANCELED: '취소된 공연이에요'
	} as const;
</script>

<a
	href={resolve('/events/[id]', { id: event.id })}
	class={event.status.toLowerCase()}
	data-tape={tapeColor(event.id)}
>
	<span class="date"><DateLabel {event} /></span>
	<span class="title">{event.title}</span>
	<span class="status">{STATUS_TEXT[event.status]}</span>
</a>

<style>
	a {
		display: grid;
		gap: 0.375rem;
		justify-items: start;
		padding-block: 1.25rem 1.375rem;
		text-decoration: none;
	}

	.date {
		margin-bottom: 0.375rem;
	}

	.title {
		font-size: clamp(1.375rem, 5.5vw, 1.875rem);
		font-weight: 700;
		line-height: 1.3;
		letter-spacing: -0.02em;
	}

	.status {
		color: var(--ink-soft);
	}

	.published .status {
		color: var(--ink);
		font-weight: 600;
	}

	.draft .title,
	.canceled .title {
		color: var(--ink-soft);
	}

	.canceled .title {
		text-decoration: line-through;
		text-decoration-thickness: 2px;
	}

	a:hover .title {
		text-decoration: underline;
		text-decoration-thickness: 3px;
		text-underline-offset: 0.2em;
	}

	@media (min-width: 48rem) {
		a {
			grid-template-columns: 17rem 1fr auto;
			align-items: center;
			gap: 2rem;
			padding-block: 1.625rem;
		}

		.date {
			margin: 0;
		}
	}
</style>
