import { v2 as cloudinary } from 'cloudinary';
import crypto from 'node:crypto';

export type MediaCategoryKey = 'profile' | 'chat_photo' | 'chat_voice_note' | 'chat_video';

export const MEDIA_CATEGORY_LIMITS: Record<
  MediaCategoryKey,
  { maxBytes: number; label: string; resourceType: 'image' | 'video'; folder: string }
> = {
  profile: { maxBytes: 1 * 1024 * 1024, label: '1 MB', resourceType: 'image', folder: 'liveconnect/profile' },
  chat_photo: { maxBytes: 2 * 1024 * 1024, label: '2 MB', resourceType: 'image', folder: 'liveconnect/chat-photo' },
  chat_voice_note: { maxBytes: 10 * 1024 * 1024, label: '10 MB', resourceType: 'video', folder: 'liveconnect/chat-voice-note' },
  chat_video: { maxBytes: 50 * 1024 * 1024, label: '50 MB', resourceType: 'video', folder: 'liveconnect/chat-video' }
};

export function normalizeMediaCategory(rawCategory: unknown, mimeType?: string): MediaCategoryKey {
  const clean = String(rawCategory || '').trim().toLowerCase();
  if (clean === 'profile' || clean === 'avatar') return 'profile';
  if (clean === 'chat-photo' || clean === 'chat_photo' || clean === 'image') return 'chat_photo';
  if (clean === 'chat-voice-note' || clean === 'chat_voice_note' || clean === 'voice' || clean === 'audio') {
    return 'chat_voice_note';
  }
  if (clean === 'chat-video' || clean === 'chat_video' || clean === 'video') return 'chat_video';

  const mime = String(mimeType || '').toLowerCase();
  if (mime.startsWith('video/')) return 'chat_video';
  if (mime.startsWith('audio/')) return 'chat_voice_note';
  return 'chat_photo';
}

export function validateMimeForCategory(category: MediaCategoryKey, mimeType: string): boolean {
  const mime = mimeType.toLowerCase().trim();
  if (!mime) return false;
  switch (category) {
    case 'profile':
    case 'chat_photo':
      return mime.startsWith('image/');
    case 'chat_voice_note':
      return mime.startsWith('audio/') || mime === 'video/webm' || mime === 'application/ogg';
    case 'chat_video':
      return mime.startsWith('video/');
  }
}

function getCloudinaryCredentials(): { cloudName: string; apiKey: string; apiSecret: string } | null {
  const cloudUrl = (process.env.CLOUDINARY_URL || '').trim();
  if (cloudUrl.startsWith('cloudinary://')) {
    try {
      const parsed = new URL(cloudUrl);
      if (parsed.username && parsed.password && parsed.hostname) {
        return {
          cloudName: parsed.hostname,
          apiKey: decodeURIComponent(parsed.username),
          apiSecret: decodeURIComponent(parsed.password)
        };
      }
    } catch {}
  }
  const cloudName = (process.env.CLOUDINARY_CLOUD_NAME || '').trim();
  const apiKey = (process.env.CLOUDINARY_API_KEY || '').trim();
  const apiSecret = (process.env.CLOUDINARY_API_SECRET || '').trim();
  if (cloudName && apiKey && apiSecret) {
    return { cloudName, apiKey, apiSecret };
  }
  return null;
}

export function isCloudinaryConfigured(): boolean {
  return getCloudinaryCredentials() !== null;
}

function configureCloudinaryClient(): { cloudName: string; apiKey: string; apiSecret: string } {
  const creds = getCloudinaryCredentials();
  if (!creds) {
    throw new Error('Cloudinary credentials not configured');
  }
  cloudinary.config({
    cloud_name: creds.cloudName,
    api_key: creds.apiKey,
    api_secret: creds.apiSecret,
    secure: true
  });
  return creds;
}

export function signCloudinaryUpload(category: MediaCategoryKey) {
  const creds = configureCloudinaryClient();
  const meta = MEDIA_CATEGORY_LIMITS[category];
  const timestamp = Math.floor(Date.now() / 1000);
  const signature = cloudinary.utils.api_sign_request(
    { timestamp, folder: meta.folder },
    creds.apiSecret
  );
  return {
    cloudName: creds.cloudName,
    apiKey: creds.apiKey,
    timestamp: String(timestamp),
    signature,
    folder: meta.folder,
    resourceType: meta.resourceType,
    maxBytes: meta.maxBytes,
    maxLabel: meta.label
  };
}

export async function uploadBufferToCloudinary(params: {
  buffer: Buffer;
  mimeType: string;
  fileName: string;
  category: MediaCategoryKey;
}): Promise<{ url: string; publicId: string; resourceType: string }> {
  configureCloudinaryClient();
  const meta = MEDIA_CATEGORY_LIMITS[params.category];
  return new Promise((resolve, reject) => {
    const stream = cloudinary.uploader.upload_stream(
      {
        folder: meta.folder,
        resource_type: meta.resourceType,
        use_filename: true,
        unique_filename: true
      },
      (err, result) => {
        if (err || !result?.secure_url) {
          reject(err || new Error('Cloudinary upload returned empty URL'));
          return;
        }
        resolve({
          url: result.secure_url,
          publicId: result.public_id,
          resourceType: result.resource_type || meta.resourceType
        });
      }
    );
    stream.end(params.buffer);
  });
}

export async function deleteFromCloudinary(publicId: string, resourceType = 'image'): Promise<boolean> {
  if (!isCloudinaryConfigured() || !publicId) return false;
  configureCloudinaryClient();
  const res = await cloudinary.uploader.destroy(publicId, {
    resource_type: resourceType === 'video' ? 'video' : 'image'
  });
  return res?.result === 'ok' || res?.result === 'not found';
}

function getB2Credentials(): {
  keyId: string;
  applicationKey: string;
  bucketId: string;
  bucketName: string;
  publicUrlBase: string;
} | null {
  const keyId = (process.env.B2_KEY_ID || process.env.B2_APPLICATION_KEY_ID || '').trim();
  const applicationKey = (process.env.B2_APPLICATION_KEY || '').trim();
  const bucketId = (process.env.B2_BUCKET_ID || '').trim();
  const bucketName = (process.env.B2_BUCKET_NAME || '').trim();
  const publicUrlBase = (process.env.B2_PUBLIC_URL || '').trim().replace(/\/+$/, '');
  if (keyId && applicationKey && bucketId && bucketName) {
    return { keyId, applicationKey, bucketId, bucketName, publicUrlBase };
  }
  return null;
}

export function isB2Configured(): boolean {
  return getB2Credentials() !== null;
}

async function authorizeB2(keyId: string, applicationKey: string): Promise<{
  apiUrl: string;
  authorizationToken: string;
  downloadUrl: string;
}> {
  const basic = Buffer.from(`${keyId}:${applicationKey}`).toString('base64');
  const resp = await fetch('https://api.backblazeb2.com/b2api/v2/b2_authorize_account', {
    method: 'GET',
    headers: { Authorization: `Basic ${basic}` }
  });
  if (!resp.ok) {
    throw new Error(`Backblaze B2 auth failed (${resp.status})`);
  }
  return (await resp.json()) as { apiUrl: string; authorizationToken: string; downloadUrl: string };
}

export async function uploadBufferToB2(params: {
  buffer: Buffer;
  mimeType: string;
  fileName: string;
  category: MediaCategoryKey;
}): Promise<{ url: string; fileId: string; fileName: string }> {
  const creds = getB2Credentials();
  if (!creds) throw new Error('Backblaze B2 credentials not configured');

  const auth = await authorizeB2(creds.keyId, creds.applicationKey);
  const uploadUrlResp = await fetch(`${auth.apiUrl}/b2api/v2/b2_get_upload_url`, {
    method: 'POST',
    headers: {
      Authorization: auth.authorizationToken,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ bucketId: creds.bucketId })
  });
  if (!uploadUrlResp.ok) {
    throw new Error(`Backblaze B2 get_upload_url failed (${uploadUrlResp.status})`);
  }
  const uploadCfg = (await uploadUrlResp.json()) as { uploadUrl: string; authorizationToken: string };

  const safeName = params.fileName.replace(/[^a-zA-Z0-9._-]/g, '_').slice(0, 80) || 'media.bin';
  const objectName = `liveconnect/${params.category}/${Date.now()}_${crypto.randomBytes(6).toString('hex')}_${safeName}`;
  const sha1 = crypto.createHash('sha1').update(params.buffer).digest('hex');

  const upResp = await fetch(uploadCfg.uploadUrl, {
    method: 'POST',
    headers: {
      Authorization: uploadCfg.authorizationToken,
      'X-Bz-File-Name': encodeURIComponent(objectName),
      'Content-Type': params.mimeType || 'b2/x-auto',
      'Content-Length': String(params.buffer.length),
      'X-Bz-Content-Sha1': sha1
    },
    body: new Uint8Array(params.buffer)
  });
  if (!upResp.ok) {
    throw new Error(`Backblaze B2 file upload failed (${upResp.status})`);
  }
  const uploaded = (await upResp.json()) as { fileId: string; fileName: string };
  const url = creds.publicUrlBase
    ? `${creds.publicUrlBase}/${uploaded.fileName}`
    : `${auth.downloadUrl}/file/${creds.bucketName}/${uploaded.fileName}`;

  return {
    url,
    fileId: uploaded.fileId,
    fileName: uploaded.fileName
  };
}

export async function deleteFromB2(fileId: string, fileName: string): Promise<boolean> {
  const creds = getB2Credentials();
  if (!creds || !fileId || !fileName) return false;
  const auth = await authorizeB2(creds.keyId, creds.applicationKey);
  const resp = await fetch(`${auth.apiUrl}/b2api/v2/b2_delete_file_version`, {
    method: 'POST',
    headers: {
      Authorization: auth.authorizationToken,
      'Content-Type': 'application/json'
    },
    body: JSON.stringify({ fileId, fileName })
  });
  return resp.ok;
}
