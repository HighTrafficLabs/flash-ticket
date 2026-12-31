import { defineConfig, devices } from '@playwright/test';

const MOCK_PORT = 4174;
const APP_PORT = 4173;

export default defineConfig({
	testDir: 'e2e',
	fullyParallel: true,
	forbidOnly: !!process.env.CI,
	retries: process.env.CI ? 1 : 0,
	reporter: process.env.CI ? [['list'], ['html', { open: 'never' }]] : 'list',
	use: {
		baseURL: `http://localhost:${APP_PORT}`,
		trace: 'retain-on-failure'
	},
	projects: [
		{
			name: 'phone',
			use: { ...devices['Desktop Chrome'], viewport: { width: 360, height: 740 }, hasTouch: true }
		},
		{ name: 'desktop', use: { ...devices['Desktop Chrome'] } }
	],
	webServer: [
		{
			command: 'node e2e/mock-backend.ts',
			env: { PORT: String(MOCK_PORT) },
			port: MOCK_PORT
		},
		{
			command: `npm run build && npm run preview -- --port ${APP_PORT} --strictPort --bypass-lock`,
			env: { BACKEND_URL: `http://localhost:${MOCK_PORT}` },
			port: APP_PORT
		}
	]
});
