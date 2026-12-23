import { apiRequest, getStoredToken } from './api';
import { apiUrl } from './apiConfig';

export type MediaUploadCategory = 'profile' | 'chat_photo' | 'chat_voice_note' | 'chat_video';

export const CLIENT_MEDIA_LIMITS: Record<
  MediaUploadCategory,
  { maxBytes: number; maxLabel: string; label: string }
> = {
  profile: { maxBytes: 1 * 1024 * 1024, maxLabel: '1 MB', label: 'Profile picture' },
  chat_photo: { maxBytes: 2 * 1024 * 1024, maxLabel: '2 MB', label: 'Chat photo' },
  chat_voice_note: { maxBytes: 10 * 1024 * 1024, maxLabel: '10 MB', label: 'Voice note' },
  chat_video: { maxBytes: 50 * 1024 * 1024, maxLabel: '50 MB', label: 'Video' }
};

export async function uploadMediaFile(params: {
  file: Blob;
  fileName: string;
  category: MediaUploadCategory;
}): Promise<{ url: string; cloudinaryPublicId?: string; provider?: string }> {
  const { file, fileName, category } = params;
  const limit = CLIENT_MEDIA_LIMITS[category];
  if (file.size <= 0) {
    throw new Error('Selected media file is empty.');
  }
  if (file.size > limit.maxBytes) {
    throw new Error(`${limit.label} must be ${limit.maxLabel} or smaller.`);
  }

  const mimeType = file.type || (category === 'chat_video' ? 'video/mp4' : category === 'chat_voice_note' ? 'audio/webm' : 'image/jpeg');

  try {
    const signRes = await apiRequest<{
      ok: boolean;
      provider?: string;
      cloudName?: string;
      apiKey?: string;
      timestamp?: string;
      signature?: string;
      folder?: string;
      resourceType?: string;
    }>('/api/media/sign', {
      method: 'POST',
      body: { category, fileSize: file.size, mimeType }
    });

    if (
      signRes.ok &&
      signRes.provider === 'cloudinary' &&
      signRes.cloudName &&
      signRes.apiKey &&
      signRes.signature &&
      signRes.timestamp &&
      signRes.resourceType
    ) {
      const form = new FormData();
      form.append('api_key', signRes.apiKey);
      form.append('timestamp', signRes.timestamp);
      form.append('signature', signRes.signature);
      if (signRes.folder) form.append('folder', signRes.folder);
      form.append('file', file, fileName);

      const cloudResp = await fetch(
        `https://api.cloudinary.com/v1_1/${signRes.cloudName}/${signRes.resourceType}/upload`,
        { method: 'POST', body: form }
      );
      const cloudJson = (await cloudResp.json().catch(() => ({}))) as {
        secure_url?: string;
        public_id?: string;
        error?: { message?: string };
      };
      if (cloudResp.ok && cloudJson.secure_url) {
        return {
          url: cloudJson.secure_url,
          cloudinaryPublicId: cloudJson.public_id,
          provider: 'cloudinary'
        };
      }
    }
  } catch {
    // Fall back cleanly to backend proxy upload (/api/media/upload)
  }

  const token = getStoredToken();
  const res = await fetch(apiUrl('/api/media/upload'), {
    method: 'POST',
    headers: {
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      'Content-Type': mimeType,
      'X-File-Name': encodeURIComponent(fileName),
      'X-Media-Category': category
    },
    body: file
  });

  const data = (await res.json().catch(() => ({}))) as {
    url?: string;
    cloudinary_public_id?: string;
    provider?: string;
    error?: string;
  };
  if (!res.ok || !data.url) {
    throw new Error(data.error || `Media upload failed (${res.status})`);
  }
  return {
    url: data.url,
    cloudinaryPublicId: data.cloudinary_public_id,
    provider: data.provider
  };
}
