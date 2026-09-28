# Arclune Media Provider REST Adapter

Lightweight, high-performance REST adapter service for the Arclune media engine (Android / C-Raylib).
Normalizes community music API wrappers into a unified JSON schema compatible with Android Media3 / ExoPlayer streaming.

## Features
- **100% Free & Open-Source**: Zero paid API keys, zero rate-limited gateways.
- **Unified Schema (`ProviderTrack`)**: Provider-neutral JSON model.
- **Direct CDN Media Resolution**: Decrypts and resolves direct CDN audio streams (`.mp4`, `.m4a`) up to 320kbps.
- **HTTP 206 Partial Content**: Stream URLs support byte-range requests for instant seeking in Android Media3.
- **Modular Adapter Architecture**: Extendable via `BaseMusicProvider` and `ProviderRegistry`.

## Supported Endpoints

### 1. Health Check
```http
GET /health
```
**Response:**
```json
{
  "status": "ok",
  "service": "arclune-media-adapter",
  "uptime": 12.45,
  "timestamp": "2026-09-24T14:20:00.000Z"
}
```

### 2. List Providers
```http
GET /providers
```
**Response:**
```json
[
  {
    "providerId": "jiosaavn",
    "name": "JioSaavn",
    "capabilities": ["SEARCH", "METADATA", "STREAM", "LYRICS"]
  }
]
```

### 3. Search Catalog
```http
GET /search?q=Taare&provider=jiosaavn&limit=20
```
**Response (`ProviderTrack[]`):**
```json
[
  {
    "providerId": "jiosaavn",
    "providerTrackId": "iycr0gEh",
    "title": "Taare",
    "artist": "Saswat Balan, 10A, Farak",
    "album": "Deewar Ke Uss Paar",
    "durationMs": 154000,
    "artworkUrl": "https://c.saavncdn.com/508/Deewar-Ke-Uss-Paar-Hindi-2026-20260604194200-500x500.jpg",
    "streamUri": "https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4",
    "capabilities": ["SEARCH", "METADATA", "STREAM"]
  }
]
```

### 4. Get Track Metadata & Stream URL
```http
GET /track/:providerId/:trackId
```
**Example:** `GET /track/jiosaavn/iycr0gEh`

## Getting Started

### Installation
```bash
cd backend
npm install
```

### Build
```bash
npm run build
```

### Run Tests
```bash
npm test
```

### Start Server
```bash
npm start
# Server listens on http://0.0.0.0:8080 by default (configure with PORT env var)
```
