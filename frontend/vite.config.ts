import adapter from '@sveltejs/adapter-static';
import { sveltekit } from '@sveltejs/kit/vite';
import { loadEnv, type ProxyOptions } from 'vite';
import { defineConfig } from 'vitest/config';

export default defineConfig(({ mode }) => {
	const backendUrl =
		loadEnv(mode, import.meta.dirname, 'BACKEND_').BACKEND_URL ?? 'http://localhost:8080';
	const api: ProxyOptions = {
		target: backendUrl,
		changeOrigin: true,
		// 백엔드가 스트림 도중에 죽어도 Vite는 브라우저 쪽 연결을 열어 둔다. 끊긴 것을 바로 알 수 있게 함께 닫는다.
		configure: (server) =>
			server.on('proxyRes', (upstream, _request, response) => {
				upstream.on('close', () => {
					if (!upstream.complete) response.destroy();
				});
			})
	};
	const proxy = { '/api': api };

	return {
		plugins: [
			sveltekit({
				compilerOptions: {
					// Force runes mode for the project, except for libraries. Can be removed in svelte 6.
					runes: ({ filename }) =>
						filename.split(/[/\\]/).includes('node_modules') ? undefined : true
				},
				// 모든 경로를 200.html 하나로 받는다. 정적 서버도 없는 경로를 이 파일로 넘겨야 한다.
				adapter: adapter({ fallback: '200.html' })
			})
		],
		server: { proxy },
		preview: { proxy },
		test: {
			expect: { requireAssertions: true },
			environment: 'node',
			include: ['src/**/*.spec.ts']
		}
	};
});
