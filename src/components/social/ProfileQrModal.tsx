import React, { useEffect, useMemo, useRef, useState } from 'react';
import QRCode from 'qrcode';
import jsQR from 'jsqr';
import { QrCode, ScanLine, Copy, Share2, X, Camera, Check, Search, Upload } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { shareContentSafe } from '../../lib/capacitorPlugins';
import type { Profile } from '../../lib/types';

export function ProfileQrModal({
  open,
  initialTab = 'my_qr',
  myProfile,
  onClose,
  onUserResolved
}: {
  open: boolean;
  initialTab?: 'my_qr' | 'scan';
  myProfile: Profile | null;
  onClose: () => void;
  onUserResolved?: (profile: Profile) => void;
}) {
  const [tab, setTab] = useState<'my_qr' | 'scan'>(initialTab);
  const [copied, setCopied] = useState(false);
  const [lookupInput, setLookupInput] = useState('');
  const [foundUser, setFoundUser] = useState<Profile | null>(null);
  const [scanError, setScanError] = useState('');
  const [cameraActive, setCameraActive] = useState(false);
  const [qrDataUrl, setQrDataUrl] = useState('');
  const [scannerEngine, setScannerEngine] = useState<'barcode' | 'jsqr' | null>(null);

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);
  const rafRef = useRef<number | null>(null);
  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    setTab(initialTab);
  }, [initialTab, open]);

  const stopCamera = () => {
    if (rafRef.current !== null) {
      cancelAnimationFrame(rafRef.current);
      rafRef.current = null;
    }
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    if (videoRef.current) {
      videoRef.current.srcObject = null;
    }
    setCameraActive(false);
    setScannerEngine(null);
  };

  useEffect(() => {
    if (!open || tab !== 'scan') {
      stopCamera();
    }
    return () => stopCamera();
  }, [open, tab]);

  const deepLink = useMemo(() => {
    const uname = myProfile?.username || 'user';
    const origin =
      typeof window !== 'undefined' && window.location.origin.startsWith('http')
        ? window.location.origin
        : 'https://liveconnect-android.onrender.com';
    return `${origin}/?u=${encodeURIComponent(uname)}`;
  }, [myProfile?.username]);

  const qrPayload = useMemo(
    () => `liveconnect://user/@${myProfile?.username || 'guest'}`,
    [myProfile?.username]
  );

  useEffect(() => {
    if (!open || !myProfile) return;
    let active = true;
    QRCode.toDataURL(qrPayload, {
      errorCorrectionLevel: 'M',
      margin: 2,
      width: 320,
      color: {
        dark: '#0f172a',
        light: '#ffffff'
      }
    })
      .then((url) => {
        if (active) setQrDataUrl(url);
      })
      .catch(() => {
        if (active) setQrDataUrl('');
      });
    return () => {
      active = false;
    };
  }, [open, myProfile, qrPayload]);

  const lookupUsername = async (rawValue: string) => {
    setScanError('');
    const cleaned = rawValue
      .replace(/^.*\/?\?u=/, '')
      .replace(/^liveconnect:\/\/user\/@?/i, '')
      .replace(/^@/, '')
      .trim()
      .toLowerCase();
    if (!cleaned) return;
    try {
      const res = await apiRequest<{ users: Profile[] }>(`/api/users/search?q=${encodeURIComponent(cleaned)}`);
      const match = res.users.find((u) => u.username.toLowerCase() === cleaned) || res.users[0];
      if (!match) {
        setScanError(`No user found for @${cleaned}`);
        setFoundUser(null);
      } else {
        setFoundUser(match);
        onUserResolved?.(match);
      }
    } catch {
      setScanError('Unable to look up profile.');
    }
  };

  const decodeFrameWithJsQr = (video: HTMLVideoElement): string | null => {
    const width = video.videoWidth;
    const height = video.videoHeight;
    if (!width || !height) return null;
    if (!canvasRef.current) {
      canvasRef.current = document.createElement('canvas');
    }
    const canvas = canvasRef.current;
    const maxDim = 640;
    const scale = Math.min(1, maxDim / Math.max(width, height));
    canvas.width = Math.max(1, Math.floor(width * scale));
    canvas.height = Math.max(1, Math.floor(height * scale));
    const ctx = canvas.getContext('2d', { willReadFrequently: true });
    if (!ctx) return null;
    ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
    const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
    const decoded = jsQR(imageData.data, imageData.width, imageData.height, {
      inversionAttempts: 'attemptBoth'
    });
    return decoded?.data || null;
  };

  const startScanner = async () => {
    setScanError('');
    setFoundUser(null);
    if (!navigator.mediaDevices?.getUserMedia) {
      setScanError('Camera API unavailable. Upload a QR screenshot or enter a @username below.');
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({
        video: { facingMode: { ideal: 'environment' } }
      });
      streamRef.current = stream;
      setCameraActive(true);
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => {});
      }

      const BD = (window as any).BarcodeDetector;
      if (BD) {
        try {
          const supported = typeof BD.getSupportedFormats === 'function' ? await BD.getSupportedFormats() : ['qr_code'];
          if (supported.includes('qr_code')) {
            const detector = new BD({ formats: ['qr_code'] });
            setScannerEngine('barcode');
            const tickBarcode = async () => {
              if (!streamRef.current || !videoRef.current) return;
              try {
                const codes = await detector.detect(videoRef.current);
                if (codes?.length && codes[0].rawValue) {
                  stopCamera();
                  lookupUsername(codes[0].rawValue);
                  return;
                }
              } catch {
                // Fall back to jsQR for this frame if native detector fails
                const fallback = decodeFrameWithJsQr(videoRef.current);
                if (fallback) {
                  stopCamera();
                  lookupUsername(fallback);
                  return;
                }
              }
              if (streamRef.current) {
                rafRef.current = requestAnimationFrame(tickBarcode);
              }
            };
            rafRef.current = requestAnimationFrame(tickBarcode);
            return;
          }
        } catch {
          // Proceed to jsQR fallback
        }
      }

      // Cross-browser jsQR frame decoder fallback (Firefox, Safari, WebViews)
      setScannerEngine('jsqr');
      let lastCheck = 0;
      const tickJsQr = (ts: number) => {
        if (!streamRef.current || !videoRef.current) return;
        if (ts - lastCheck >= 140) {
          lastCheck = ts;
          const decoded = decodeFrameWithJsQr(videoRef.current);
          if (decoded) {
            stopCamera();
            lookupUsername(decoded);
            return;
          }
        }
        rafRef.current = requestAnimationFrame(tickJsQr);
      };
      rafRef.current = requestAnimationFrame(tickJsQr);
    } catch {
      setScanError('Camera access denied or unavailable. Upload a QR image or enter a @username below.');
    }
  };

  const handleImageUpload = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) return;
    setScanError('');
    setFoundUser(null);
    const objectUrl = URL.createObjectURL(file);
    try {
      const img = new Image();
      img.decoding = 'async';
      await new Promise<void>((resolve, reject) => {
        img.onload = () => resolve();
        img.onerror = () => reject(new Error('Image load failed'));
        img.src = objectUrl;
      });
      const canvas = document.createElement('canvas');
      const maxDim = 1024;
      const scale = Math.min(1, maxDim / Math.max(img.width, img.height));
      canvas.width = Math.max(1, Math.floor(img.width * scale));
      canvas.height = Math.max(1, Math.floor(img.height * scale));
      const ctx = canvas.getContext('2d', { willReadFrequently: true });
      if (!ctx) throw new Error('Canvas unavailable');
      ctx.drawImage(img, 0, 0, canvas.width, canvas.height);
      const imageData = ctx.getImageData(0, 0, canvas.width, canvas.height);
      const result = jsQR(imageData.data, imageData.width, imageData.height, {
        inversionAttempts: 'attemptBoth'
      });
      if (!result?.data) {
        setScanError('No valid QR code detected in that image. Try a clearer crop or enter @username.');
        return;
      }
      setLookupInput(result.data);
      await lookupUsername(result.data);
    } catch {
      setScanError('Could not read the selected image.');
    } finally {
      URL.revokeObjectURL(objectUrl);
    }
  };

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-2xl border border-slate-800 bg-slate-950 p-5 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center gap-2 text-white">
            <QrCode size={18} className="text-blue-400" />
            <h3 className="text-base font-bold">Profile QR &amp; Scanner</h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="rounded-lg p-1 text-slate-400 hover:text-white"
          >
            <X size={18} />
          </button>
        </div>

        <div className="mt-3 grid grid-cols-2 rounded-xl bg-slate-900 p-1">
          <button
            type="button"
            onClick={() => setTab('my_qr')}
            className={`flex items-center justify-center gap-1.5 rounded-lg py-2 text-xs font-semibold ${
              tab === 'my_qr' ? 'bg-blue-600 text-white' : 'text-slate-400'
            }`}
          >
            <QrCode size={14} /> My QR Card
          </button>
          <button
            type="button"
            onClick={() => setTab('scan')}
            className={`flex items-center justify-center gap-1.5 rounded-lg py-2 text-xs font-semibold ${
              tab === 'scan' ? 'bg-blue-600 text-white' : 'text-slate-400'
            }`}
          >
            <ScanLine size={14} /> Scan / Lookup
          </button>
        </div>

        {tab === 'my_qr' && myProfile && (
          <div className="mt-4 flex flex-col items-center text-center">
            <div className="rounded-2xl bg-white p-3 shadow-lg">
              {qrDataUrl ? (
                <img
                  src={qrDataUrl}
                  alt={`QR code for @${myProfile.username}`}
                  className="h-48 w-48 rounded-lg"
                />
              ) : (
                <div className="flex h-48 w-48 items-center justify-center text-xs text-slate-500">
                  Generating QR code...
                </div>
              )}
            </div>
            <div className="mt-3 text-base font-bold text-white">{myProfile.display_name}</div>
            <div className="text-xs text-blue-400">@{myProfile.username}</div>
            <p className="mt-1 break-all text-[11px] text-slate-500">{deepLink}</p>

            <div className="mt-4 flex w-full gap-2">
              <button
                type="button"
                onClick={async () => {
                  await navigator.clipboard?.writeText(deepLink).catch(() => {});
                  setCopied(true);
                  setTimeout(() => setCopied(false), 2000);
                }}
                className="flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 py-2 text-xs font-semibold text-white"
              >
                {copied ? <Check size={14} className="text-emerald-400" /> : <Copy size={14} />}
                {copied ? 'Copied Link' : 'Copy Link'}
              </button>
              <button
                type="button"
                onClick={async () => {
                  const res = await shareContentSafe({
                    title: `${myProfile.display_name} on LiveConnect`,
                    text: `Connect with @${myProfile.username} on LiveConnect`,
                    url: deepLink
                  });
                  if (res.method === 'clipboard') {
                    setCopied(true);
                    setTimeout(() => setCopied(false), 2000);
                  }
                }}
                className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white"
              >
                <Share2 size={14} /> Share Card
              </button>
            </div>
          </div>
        )}

        {tab === 'scan' && (
          <div className="mt-4 space-y-3">
            {cameraActive ? (
              <div className="relative overflow-hidden rounded-xl border border-blue-500/40 bg-black">
                <video ref={videoRef} className="h-52 w-full object-cover" muted playsInline />
                <div className="pointer-events-none absolute inset-0 flex items-center justify-center">
                  <div className="h-32 w-32 rounded-xl border-2 border-blue-400/80 shadow-[0_0_0_9999px_rgba(0,0,0,0.35)]" />
                </div>
                {scannerEngine && (
                  <span className="absolute bottom-2 left-2 rounded-md bg-black/70 px-2 py-0.5 text-[10px] text-blue-300">
                    {scannerEngine === 'barcode' ? 'Live Scanner' : 'jsQR Scanner'}
                  </span>
                )}
                <button
                  type="button"
                  onClick={stopCamera}
                  className="absolute right-2 top-2 rounded-lg bg-black/70 px-2.5 py-1 text-[11px] text-white"
                >
                  Stop Camera
                </button>
              </div>
            ) : (
              <div className="grid grid-cols-2 gap-2">
                <button
                  type="button"
                  onClick={startScanner}
                  className="flex flex-col items-center justify-center gap-1.5 rounded-xl border border-dashed border-slate-700 bg-slate-900/70 py-4 text-xs font-semibold text-blue-300 hover:bg-slate-900"
                >
                  <Camera size={18} />
                  <span>Live Camera</span>
                </button>
                <button
                  type="button"
                  onClick={() => fileInputRef.current?.click()}
                  className="flex flex-col items-center justify-center gap-1.5 rounded-xl border border-dashed border-slate-700 bg-slate-900/70 py-4 text-xs font-semibold text-emerald-300 hover:bg-slate-900"
                >
                  <Upload size={18} />
                  <span>Upload QR Image</span>
                </button>
                <input
                  ref={fileInputRef}
                  type="file"
                  accept="image/*"
                  className="hidden"
                  onChange={handleImageUpload}
                />
              </div>
            )}

            <form
              onSubmit={(e) => {
                e.preventDefault();
                lookupUsername(lookupInput);
              }}
              className="flex gap-2"
            >
              <input
                value={lookupInput}
                onChange={(e) => setLookupInput(e.target.value)}
                placeholder="Paste QR link or @username..."
                className="flex-1 rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
              />
              <button
                type="submit"
                className="flex items-center gap-1 rounded-xl bg-blue-600 px-3 py-2 text-xs font-semibold text-white"
              >
                <Search size={13} /> Find
              </button>
            </form>

            {scanError && <p className="text-xs text-amber-300">{scanError}</p>}

            {foundUser && (
              <div className="flex items-center justify-between rounded-xl border border-emerald-500/30 bg-emerald-950/20 p-3">
                <div>
                  <div className="text-xs font-bold text-white">{foundUser.display_name}</div>
                  <div className="text-[11px] text-slate-400">@{foundUser.username}</div>
                </div>
                <button
                  type="button"
                  onClick={async () => {
                    await apiRequest(`/api/users/${foundUser.id}/follow`, { method: 'POST' });
                    onClose();
                  }}
                  className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white"
                >
                  {foundUser.isFollowing ? 'Following' : 'Follow'}
                </button>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}
