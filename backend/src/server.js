import { authFromEnvironment } from './auth.js';
import { createGateway } from './gateway.js';
import { createProviders } from './providers.js';

const providers = createProviders({
  searchKey: process.env.VANI_BRAVE_SEARCH_KEY,
  mapsKey: process.env.VANI_GOOGLE_MAPS_KEY,
});
const server = createGateway({ verify: authFromEnvironment(process.env), providers });
server.listen(Number(process.env.PORT ?? 8080), process.env.HOST ?? '127.0.0.1');
