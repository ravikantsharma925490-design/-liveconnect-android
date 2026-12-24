import express from 'express';
import cors from 'cors';
import fs from 'node:fs';
import path from 'node:path';
import { db, getSocialMediaHandles } from './server/db';
import { authRouter } from './server/routes/authRoutes';
import { socialChatRouter } from './server/routes/socialChatRoutes';
import { featuresRouter } from './server/routes/featuresRoutes';
import { adminRouter } from './server/routes/adminRoutes';
import { parityRouter } from './server/routes/parityRoutes';
import { androidAuthCompatRouter } from './server/routes/androidAuthCompat';
import { androidSocialChatCompatRouter } from './server/routes/androidSocialChatCompat';
import { androidFamilyCompatRouter } from './server/routes/androidFamilyCompat';
import { securityVaultRouter } from './server/routes/securityVaultRoutes';
import { hydrateFromFirestoreIfEmpty } from './server/firestoreBridge';

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const IS_PROD = process.env.NODE_ENV === 'production';

const DEFAULT_ALLOWED_ORIGINS = [
  'https://liveconnect-android.onrender.com',
  'https://localhost',
  'capacitor://localhost',
  'http://localhost',
  'http://localhost:3000',
  'http://localhost:5173',
  'https://ais-dev-eq3ujqvfdx46n2avm7qnxi-452046164672.asia-southeast1.run.app',
  'https://ais-pre-eq3ujqvfdx46n2avm7qnxi-452046164672.asia-southeast1.run.app'
];

const extraEnvOrigins = [
  ...(process.env.CORS_ALLOWED_ORIGINS || '').split(','),
  process.env.APP_URL || ''
]
  .map((o) => o.trim().replace(/\/+$/, ''))
  .filter(Boolean);

const ALLOWED_ORIGINS = new Set<string>([...DEFAULT_ALLOWED_ORIGINS, ...extraEnvOrigins]);

const corsOptions: cors.CorsOptions = {
  origin: (origin, callback) => {
    // Allow native Android OkHttp / CapacitorHttp / server-to-server requests with no Origin header
    if (!origin) {
      callback(null, true);
      return;
    }
    const normalized = origin.trim().replace(/\/+$/, '');
    if (ALLOWED_ORIGINS.has(normalized)) {
      callback(null, true);
      return;
    }
    callback(null, false);
  },
  credentials: true,
  methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
  allowedHeaders: [
    'Content-Type',
    'Authorization',
    'x-firebase-token',
    'X-Firebase-Id-Token',
    'X-Admin-Pin-Token',
    'X-Admin-Token',
    'X-File-Name',
    'X-Media-Category',
    'X-Client-Platform',
    'X-Requested-With',
    'Accept',
    'Origin'
  ],
  exposedHeaders: ['X-Refreshed-Session-Token', 'X-Session-Renewed']
};

app.set('trust proxy', 1);
app.use(cors(corsOptions));
app.options('*', cors(corsOptions));
app.use('/api/media/upload', express.json({ limit: '72mb' }));
app.use('/api/media/upload', express.raw({ type: ['application/octet-stream', 'image/*', 'video/*', 'audio/*'], limit: '52mb' }));
app.use(express.json({ limit: '15mb' }));

// Digital Asset Links for Android App Links & Passkeys
app.get('/.well-known/assetlinks.json', (_req, res) => {
  const candidates = [
    path.join(process.cwd(), 'public', '.well-known', 'assetlinks.json'),
    path.join(process.cwd(), 'dist', '.well-known', 'assetlinks.json')
  ];
  for (const filePath of candidates) {
    if (fs.existsSync(filePath)) {
      res.type('application/json').sendFile(filePath);
      return;
    }
  }
  res.status(404).json({ error: 'assetlinks.json not found' });
});

// Health & SQLite connectivity check
app.get('/api/health', (_req, res) => {
  try {
    db.prepare('SELECT 1 AS ok').get();
    res.json({
      ok: true,
      service: 'LiveConnect',
      database: 'sqlite',
      environment: IS_PROD ? 'production' : 'development',
      timestamp: new Date().toISOString()
    });
  } catch (err) {
    res.status(500).json({
      ok: false,
      error: err instanceof Error ? err.message : 'Database check failed'
    });
  }
});

// Public metadata & social handles
app.get('/api/config/public', (_req, res) => {
  res.json({
    ok: true,
    appName: 'LiveConnect',
    supportEmail: 'support@liveconnect.app',
    socialHandles: getSocialMediaHandles()
  });
});

// Server-side message translation proxy with multi-key Gemini rotation
app.post('/api/messages/translate', async (req, res) => {
  const text = String(req.body?.text || '').trim();
  const targetLanguage = String(req.body?.targetLanguage || 'en').trim();
  const targetLanguageName = String(req.body?.targetLanguageName || targetLanguage).trim();
  if (!text) {
    res.status(400).json({ error: 'text is required' });
    return;
  }

  const keys = [
    process.env.GEMINI_API_KEY,
    process.env.GEMINI_API_KEY_1,
    process.env.GEMINI_API_KEY_2,
    process.env.GEMINI_API_KEY_3,
    process.env.GEMINI_API_KEY_4,
    process.env.GEMINI_API_KEY_5,
    process.env.GEMINI_API_KEY_6
  ]
    .map((k) => (k || '').trim())
    .filter(Boolean);

  if (keys.length === 0) {
    res.status(503).json({ error: 'Translation service not configured (missing GEMINI_API_KEY)' });
    return;
  }

  const prompt = `Translate the following chat message cleanly into ${targetLanguageName} (${targetLanguage}). Return ONLY the translated text without quotes or explanations:\n\n${text}`;
  for (const key of keys) {
    try {
      const response = await fetch(
        `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.0-flash:generateContent?key=${encodeURIComponent(key)}`,
        {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({
            contents: [{ parts: [{ text: prompt }] }],
            generationConfig: { temperature: 0.2 }
          })
        }
      );
      if (!response.ok) continue;
      const data = (await response.json()) as {
        candidates?: Array<{ content?: { parts?: Array<{ text?: string }> } }>;
      };
      const translated = data?.candidates?.[0]?.content?.parts?.[0]?.text?.trim();
      if (translated) {
        res.json({ translatedText: translated, targetLanguage, targetLanguageName });
        return;
      }
    } catch {
      // Rotate to next key on transient failure
    }
  }
  res.status(502).json({ error: 'All configured translation keys failed or rate-limited' });
});

// Mount complete LiveConnect REST API
app.use('/api/auth', authRouter);
app.use('/api', socialChatRouter);
app.use('/api', securityVaultRouter);
app.use('/api', featuresRouter);
app.use('/api/admin', adminRouter);
app.use('/api', parityRouter);
app.use('/api', androidAuthCompatRouter);
app.use('/api', androidSocialChatCompatRouter);
app.use('/api', androidFamilyCompatRouter);

async function startServer() {
  void hydrateFromFirestoreIfEmpty();
  const distDir = path.join(process.cwd(), 'dist');
  const distIndex = path.join(distDir, 'index.html');
  const isBundledEntry = process.argv[1]?.endsWith('server.cjs') ?? false;
  const serveProductionAssets = IS_PROD || isBundledEntry;

  if (!serveProductionAssets) {
    const viteMod = await import('vite');
    const vite = await viteMod.createServer({
      server: { middlewareMode: true },
      appType: 'spa'
    });
    app.use(vite.middlewares);
  } else if (fs.existsSync(distDir)) {
    app.use((req, res, next) => {
      if (req.path === '/server.cjs' || req.path === '/server.cjs.map') {
        res.status(404).end();
        return;
      }
      if (req.path === '/' || req.path === '/index.html' || req.path === '/sw.js') {
        res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
      }
      next();
    });
    app.use(
      express.static(distDir, {
        setHeaders: (res, filePath) => {
          if (filePath.endsWith('.html') || filePath.endsWith('sw.js')) {
            res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
          }
        }
      })
    );
    app.get('*', (req, res, next) => {
      if (req.path.startsWith('/api/')) {
        next();
        return;
      }
      res.setHeader('Cache-Control', 'no-store, no-cache, must-revalidate, proxy-revalidate');
      res.sendFile(distIndex);
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`LiveConnect server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
