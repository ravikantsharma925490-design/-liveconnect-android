import React, { useEffect, useMemo, useRef, useState } from 'react';
import { QrCode, ScanLine, Copy, Share2, X, Camera, Check, Search } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { Profile } from '../../lib/types';

function buildQrMatrix(seedStr: string, size = 21): boolean[][] {
  let h = 2166136261;
  for (let i = 0; i < seedStr.length; i++) {
    h ^= seedStr.charCodeAt(i);
    h = Math.imul(h, 16777619);
  }
  const grid: boolean[][] = Array.from({ length: size }, () => Array(size).fill(false));
  const drawFinder = (r0: number, c0: number) => {
    for (let r = 0; r < 7; r++) {
      for (let c = 0; c < 7; c++) {
        const edge = r === 0 || r === 6 || c === 0 || c === 6;
        const inner = r >= 2 && r <= 4 && c >= 2 && c <= 4;
        grid[r0 + r][c0 + c] = edge || inner;
      }
    }
  };
  drawFinder(0, 0);
  drawFinder(0, size - 7);
  drawFinder(size - 7, 0);

  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      const inFinder =
        (r < 8 && c < 8) || (r < 8 && c >= size - 8) || (r >= size - 8 && c < 8);
      if (inFinder) continue;
      h ^= (r * 31 + c * 17 + 7) >>> 0;
      h = Math.imul(h, 16777619);
      grid[r][c] = (h & 1) === 1;
    }
  }
  return grid;
}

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

  const videoRef = useRef<HTMLVideoElement | null>(null);
  const streamRef = useRef<MediaStream | null>(null);

  useEffect(() => {
    setTab(initialTab);
  }, [initialTab, open]);

  const stopCamera = () => {
    streamRef.current?.getTracks().forEach((t) => t.stop());
    streamRef.current = null;
    setCameraActive(false);
  };

  useEffect(() => {
    if (!open || tab !== 'scan') {
      stopCamera();
    }
    return () => stopCamera();
  }, [open, tab]);

  const deepLink = useMemo(() => {
    const uname = myProfile?.username || 'user';
    const origin = typeof window !== 'undefined' ? window.location.origin : 'https://live-connect-qh01.onrender.com';
    return `${origin}/?u=${encodeURIComponent(uname)}`;
  }, [myProfile?.username]);

  const matrix = useMemo(() => buildQrMatrix(`liveconnect://user/@${myProfile?.username || 'guest'}`), [myProfile?.username]);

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

  const startScanner = async () => {
    setScanError('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ video: { facingMode: 'environment' } });
      streamRef.current = stream;
      setCameraActive(true);
      if (videoRef.current) {
        videoRef.current.srcObject = stream;
        await videoRef.current.play().catch(() => {});
      }
      const BD = (window as any).BarcodeDetector;
      if (BD) {
        const detector = new BD({ formats: ['qr_code'] });
        const tick = async () => {
          if (!streamRef.current || !videoRef.current) return;
          try {
            const codes = await detector.detect(videoRef.current);
            if (codes?.length && codes[0].rawValue) {
              stopCamera();
              lookupUsername(codes[0].rawValue);
              return;
            }
          } catch {}
          if (streamRef.current) requestAnimationFrame(tick);
        };
        requestAnimationFrame(tick);
      } else {
        setScanError('Camera preview active. Enter or paste a scanned @username below if BarcodeDetector is unsupported.');
      }
    } catch {
      setScanError('Camera access unavailable. Enter or paste a @username / profile link below.');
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
          <button type="button" onClick={onClose} aria-label="Close" className="rounded-lg p-1 text-slate-400 hover:text-white">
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
            <div className="rounded-2xl bg-white p-4 shadow-lg">
              <svg viewBox="0 0 21 21" className="h-44 w-44">
                <rect width="21" height="21" fill="#ffffff" />
                {matrix.map((row, r) =>
                  row.map((on, c) =>
                    on ? <rect key={`${r}-${c}`} x={c} y={r} width={1} height={1} fill="#0f172a" /> : null
                  )
                )}
              </svg>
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
                onClick={() => {
                  if (navigator.share) {
                    navigator.share({ title: `${myProfile.display_name} on LiveConnect`, url: deepLink }).catch(() => {});
                  } else {
                    navigator.clipboard?.writeText(deepLink).catch(() => {});
                    setCopied(true);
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
                <video ref={videoRef} className="h-48 w-full object-cover" muted playsInline />
                <button
                  type="button"
                  onClick={stopCamera}
                  className="absolute right-2 top-2 rounded-lg bg-black/70 px-2.5 py-1 text-[11px] text-white"
                >
                  Stop Camera
                </button>
              </div>
            ) : (
              <button
                type="button"
                onClick={startScanner}
                className="flex w-full items-center justify-center gap-2 rounded-xl border border-dashed border-slate-700 bg-slate-900/70 py-5 text-xs font-semibold text-blue-300 hover:bg-slate-900"
              >
                <Camera size={16} /> Open Camera QR Scanner
              </button>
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
              <button type="submit" className="flex items-center gap-1 rounded-xl bg-blue-600 px-3 py-2 text-xs font-semibold text-white">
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
