<script lang="ts">
	import type { ShowEvent } from '#lib/api/client.ts';
	import { formatShortDate, formatStart, formatTime } from '#lib/format.ts';

	let { event, full = false }: { event: ShowEvent; full?: boolean } = $props();
</script>

<!-- 예매할 수 있는 공연만 색 테이프를 붙인다. 나머지는 붙일 자리만 그려 둔다. -->
<time datetime={event.startAt} class={event.status === 'PUBLISHED' ? 'tape-label' : 'blank'}>
	{full
		? formatStart(event.startAt)
		: `${formatShortDate(event.startAt)} ${formatTime(event.startAt)}`}
</time>

<style>
	time {
		display: inline-block;
		padding: 0.25rem 0.875rem;
		font-weight: 600;
		font-variant-numeric: tabular-nums;
	}

	.tape-label {
		rotate: -0.8deg;
	}

	.blank {
		padding-inline: 0.75rem;
		border: 1px dashed var(--ink-soft);
		color: var(--ink-soft);
	}
</style>
