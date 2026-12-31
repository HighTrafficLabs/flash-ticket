<script lang="ts">
	import { formatCount } from '#lib/format.ts';
	import { commaStrips, DIGIT_HEIGHT, DIGIT_WIDTH, digitStrips } from '#lib/tape/strips.ts';
	import TapeStrips from './TapeStrips.svelte';

	let { value }: { value: number } = $props();

	const GAP = 20;
	const COMMA_WIDTH = 22;
	const HEIGHT = DIGIT_HEIGHT + 18;

	const glyphs = $derived.by(() => {
		const chars = [...formatCount(value)];
		let x = 0;
		return chars.map((char, i) => {
			const glyph = { char, x, place: chars.length - i };
			x += (char === ',' ? COMMA_WIDTH : DIGIT_WIDTH) + GAP;
			return glyph;
		});
	});
	const width = $derived(
		glyphs.reduce((sum, { char }) => sum + (char === ',' ? COMMA_WIDTH : DIGIT_WIDTH) + GAP, -GAP)
	);
</script>

<svg viewBox="0 0 {width} {HEIGHT}" style:--ratio={width / HEIGHT} aria-hidden="true">
	{#each glyphs as { char, x, place } (place)}
		<g transform="translate({x} 0)">
			<!-- 바뀐 자리의 숫자만 새로 붙인다 -->
			{#key char}
				<TapeStrips strips={char === ',' ? commaStrips() : digitStrips(char, place * 31)} />
			{/key}
		</g>
	{/each}
</svg>

<style>
	svg {
		display: block;
		flex: 0 1 calc(var(--number-height) * var(--ratio));
		min-width: 0;
		aspect-ratio: var(--ratio);
		overflow: visible;
	}
</style>
