<script lang="ts">
	import { crossStrips, doorStrips } from '#lib/tape/strips.ts';
	import TapeStrips from './TapeStrips.svelte';

	/** 줄을 선 자리(0)에서 입구 바로 앞(1)까지 온 비율 */
	let { ratio }: { ratio: number } = $props();

	const PIECES = 12;
	const cross = crossStrips();
	const door = doorStrips();
</script>

<!-- 같은 내용이 글로도 있어 읽어 주지 않는다 -->
<div class="line" aria-hidden="true">
	<div class="track">
		{#each { length: PIECES }, i (i)}
			<span class={['piece', (i + 0.5) / PIECES < ratio && 'passed']}></span>
		{/each}
		<svg class="me" viewBox="0 0 100 100" style:left="{ratio * 100}%">
			<TapeStrips strips={cross} />
		</svg>
	</div>
	<svg class="door" viewBox="0 0 100 162"><TapeStrips strips={door} /></svg>
	<span class="caption">줄 선 자리</span>
	<span class="caption">입구</span>
</div>

<style>
	.line {
		display: grid;
		grid-template-columns: 1fr auto;
		align-items: end;
		gap: 0.5rem 1.75rem;
	}

	.track {
		position: relative;
		display: flex;
		gap: 5px;
		margin-inline: 1.125rem 0;
		padding-bottom: 0.75rem;
	}

	.piece {
		flex: 1;
		height: 0.625rem;
		background: var(--blank-tape);
		clip-path: polygon(0 0, 1px 50%, 0 100%, calc(100% - 1px) 100%, 100% 45%, calc(100% - 1px) 0);
		transition: opacity 0.4s;
	}

	.passed {
		opacity: 0.28;
	}

	.me {
		position: absolute;
		bottom: 0;
		width: 2.125rem;
		height: 2.125rem;
		overflow: visible;
		transform: translateX(-50%);
	}

	.door {
		display: block;
		height: 4.5rem;
		overflow: visible;
	}

	.caption {
		color: var(--ink-soft);
		font-size: 0.9375rem;
	}

	.caption:last-child {
		text-align: center;
	}

	@media (prefers-reduced-motion: no-preference) {
		.me {
			transition: left 0.8s cubic-bezier(0.3, 0, 0.2, 1);
		}
	}
</style>
