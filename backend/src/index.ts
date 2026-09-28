import { createApp } from './app';

const PORT = process.env.PORT ? parseInt(process.env.PORT, 10) : 8080;
const app = createApp();

app.listen(PORT, '0.0.0.0', () => {
  console.log(`[Arclune Media Adapter] REST service listening on http://0.0.0.0:${PORT}`);
  console.log(`- Health:    http://localhost:${PORT}/health`);
  console.log(`- Providers: http://localhost:${PORT}/providers`);
  console.log(`- Search:    http://localhost:${PORT}/search?q=Taare`);
});
