import { defineConfig, loadEnv } from 'vite';
import react from '@vitejs/plugin-react';

// In development the services run on their own ports; the dev server proxies /api/<service>/ to them,
// exactly like nginx does in the Docker image (see nginx.conf).
export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), '');
  const host = env.SERVICE_HOST || 'localhost';
  const service = (port) => ({
    target: `http://${host}:${port}`,
    changeOrigin: true,
    rewrite: (path) => path.replace(/^\/api\/[a-z]+/, ''),
  });
  return {
    plugins: [react()],
    server: {
      port: 3000,
      proxy: {
        '/api/auth': service(env.AUTHENTICATION_SERVICE_PORT || 7000),
        '/api/catalog': service(env.COMMON_DATA_SERVICE_PORT || 9000),
        '/api/payment': service(env.PAYMENT_SERVICE_PORT || 9050),
        '/api/search': service(env.SEARCH_SUGGESTION_SERVICE_PORT || 10000),
        '/api/wishlist': service(env.WISHLIST_SERVICE_PORT || 9110),
        '/api/reviews': service(env.REVIEW_SERVICE_PORT || 9120),
        '/api/discounts': service(env.DISCOUNT_SERVICE_PORT || 9130),
        '/api/recommendations': service(env.RECOMMENDATION_SERVICE_PORT || 9140),
        '/api/notifications': service(env.NOTIFICATION_SERVICE_PORT || 9150),
      },
    },
    build: {
      chunkSizeWarningLimit: 900,
      rolldownOptions: {
        output: {
          // Libraries that rarely change get their own long-cached files, so a new release of the app
          // only re-downloads the app code.
          codeSplitting: {
            groups: [
              { name: 'react', test: /node_modules[\\/](react|react-dom|scheduler|react-router)[\\/]/, priority: 2 },
              { name: 'state', test: /node_modules[\\/](@reduxjs|redux|react-redux|immer|reselect|redux-thunk|use-sync-external-store)[\\/]/, priority: 1 },
            ],
          },
        },
      },
    },
    test: {
      environment: 'jsdom',
      setupFiles: ['./src/test/setup.js'],
      css: false,
      // the checkout tests type a whole address key by key, which takes several seconds on a busy machine
      testTimeout: 60000, // generous: interaction-heavy tests run slowly on a busy machine
    },
  };
});
