<script lang="ts">
	import type { Strip } from '#lib/tape/strips.ts';

	let { strips }: { strips: Strip[] } = $props();
</script>

{#each strips as { x, y, angle, points }, i (i)}
	<g transform="translate({x.toFixed(1)} {y.toFixed(1)}) rotate({angle.toFixed(2)})">
		<polygon {points} style:--i={i} />
	</g>
{/each}

<style>
	polygon {
		fill: var(--tape);
		/* 겹쳐 붙인 곳이 살짝 비친다 */
		fill-opacity: 0.9;
		transition: fill 0.4s;
	}

	@media (prefers-reduced-motion: no-preference) {
		polygon {
			animation: lay 0.22s calc(var(--i) * 60ms) cubic-bezier(0.2, 0.8, 0.3, 1) backwards;
		}
	}

	@keyframes lay {
		from {
			transform: scaleX(0);
		}
	}
</style>
