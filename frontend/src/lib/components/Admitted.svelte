<script lang="ts">
	import type { ShowEvent } from '#lib/api/client.ts';
	import { crossStrips, doorStrips } from '#lib/tape/strips.ts';
	import LeaveQueue from './LeaveQueue.svelte';
	import TapeStrips from './TapeStrips.svelte';

	let { event, onleave }: { event: ShowEvent | null; onleave: () => Promise<boolean> } = $props();
</script>

<section>
	<svg viewBox="0 0 100 162" aria-hidden="true">
		<TapeStrips strips={doorStrips()} />
		<g transform="translate(27 92) scale(0.46)"><TapeStrips strips={crossStrips()} /></g>
	</svg>
	<div>
		{#if event}<p class="event">{event.title}</p>{/if}
		<h1>입장했어요</h1>
		<p>기다려 주셔서 고마워요. 차례가 와서 지금 안에 들어와 있어요.</p>
		<p>좌석을 고르는 화면은 아직 만들고 있어요. 지금은 여기까지만 볼 수 있어요.</p>
		<div class="leave">
			<LeaveQueue
				label="자리 비우고 나가기"
				question="나가면 다음 분이 들어올 수 있어요. 다시 들어오려면 줄을 새로 서야 해요."
				stay="그대로 있기"
				{onleave}
			/>
		</div>
	</div>
</section>

<style>
	section {
		display: grid;
		gap: 2rem;
		padding-top: 1.5rem;
	}

	svg {
		width: clamp(9rem, 40vw, 20rem);
		overflow: visible;
	}

	h1 {
		margin-bottom: 1rem;
		font-size: clamp(2.75rem, 13vw, 5.5rem);
		font-weight: 800;
		letter-spacing: -0.04em;
	}

	p {
		max-width: 34rem;
	}

	p + p {
		margin-top: 0.5rem;
	}

	.event {
		font-weight: 700;
	}

	.leave {
		margin-top: 1.5rem;
	}

	@media (min-width: 48rem) {
		section {
			grid-template-columns: 20rem 1fr;
			align-items: end;
			gap: 5rem;
			padding-top: 4rem;
		}
	}
</style>
