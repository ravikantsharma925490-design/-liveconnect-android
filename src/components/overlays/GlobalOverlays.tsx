import React, { useEffect, useRef, useState } from 'react';
import {
  Phone,
  PhoneOff,
  Video,
  VideoOff,
  Mic,
  MicOff,
  Volume2,
  Shield,
  Flag,
  AlertTriangle,
  CheckCircle2,
  Wrench,
  Ban,
  Download,
  RefreshCw,
  X
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { CallRecord } from '../../lib/types';
import { UserAvatar } from '../common/UiPrimitives';

function playSoftRingtone(): () => void {
  try {
    const Ctx = window.AudioContext || (window as any).webkitAudioContext;
    if (!Ctx) return () => {};
    const ctx = new Ctx();
    let stopped = false;
    const pulse = () => {
      if (stopped) return;
      const osc = ctx.createOscillator();
      const gain = ctx.createGain();
      osc.type = 'sine';
      osc.frequency.value = 440;
      gain.gain.setValueAtTime(0.06, ctx.currentTime);
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.55);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 0.55);
    };
    pulse();
    const timer = setInterval(pulse, 2200);
    return () => {
      stopped = true;
      clearInterval(timer);
      ctx.close().catch(() => {});
    };
  } catch {
    return () => {};
  }
}

export function formatCallDuration(startedAt?: string | null, endedAt?: string | null): string {
  if (!startedAt) return '0:00';
  const start = new Date(startedAt).getTime();
  const end = endedAt ? new Date(endedAt).getTime() : Date.now();
  const secs = Math.max(0, Math.floor((end - start) / 1000));
  const m = Math.floor(secs / 60);
  const s = secs % 60;
  return `${m}:${String(s).padStart(2, '0')}`;
}

export function IncomingCallModal({
  call,
  onAccept,
  onDecline
}: {
  call: CallRecord;
  onAccept: (call: CallRecord) => void;
  onDecline: (call: CallRecord) => void;
}) {
  useEffect(() => {
    return playSoftRingtone();
  }, [call.id]);

  const name = call.caller_display_name || `@${call.caller_username || 'Friend'}`;

  return (
    <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-sm rounded-3xl border border-neutral-200 bg-white p-6 text-center shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="mx-auto flex w-fit items-center gap-1.5 rounded-full bg-emerald-50 px-3 py-1 text-[11px] font-bold uppercase tracking-wide text-emerald-700 dark:bg-emerald-950/60 dark:text-emerald-300">
          <span className="h-2 w-2 animate-ping rounded-full bg-emerald-500" />
          Incoming {call.call_type} call
        </div>
        <div className="mt-5 flex justify-center">
          <div className="rounded-full p-2 ring-4 ring-emerald-500/20">
            <UserAvatar src={call.caller_avatar_url} name={name} size="xl" online />
          </div>
        </div>
        <h3 className="mt-4 text-xl font-bold text-neutral-900 dark:text-white">{name}</h3>
        {call.caller_username && (
          <p className="text-xs text-neutral-500 dark:text-neutral-400">@{call.caller_username}</p>
        )}
        <p className="mt-2 flex items-center justify-center gap-1 text-[11px] text-neutral-500 dark:text-neutral-400">
          <Shield size={12} className="text-blue-600 dark:text-blue-400" />
          End-to-end encrypted WebRTC call
        </p>
        <div className="mt-6 flex items-center justify-center gap-5">
          <button
            type="button"
            onClick={() => onDecline(call)}
            className="flex h-14 w-14 items-center justify-center rounded-full bg-red-600 text-white shadow-lg shadow-red-600/30 transition hover:bg-red-500"
            aria-label="Decline call"
          >
            <PhoneOff size={24} />
          </button>
          <button
            type="button"
            onClick={() => onAccept(call)}
            className="flex h-14 w-14 items-center justify-center rounded-full bg-emerald-600 text-white shadow-lg shadow-emerald-600/30 transition hover:bg-emerald-500"
            aria-label="Accept call"
          >
            {call.call_type === 'video' ? <Video size={24} /> : <Phone size={24} />}
          </button>
        </div>
      </div>
    </div>
  );
}

function useWebRtcCall(call: CallRecord, myUserId: string) {
  const [webrtcState, setWebrtcState] = useState('connecting');
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [speakerMode, setSpeakerMode] = useState(true);
  const [elapsedSec, setElapsedSec] = useState(0);
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);
  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteAudioRef = useRef<HTMLAudioElement | null>(null);
  const pcRef = useRef<RTCPeerConnection | null>(null);
  const lastSignalAtRef = useRef('');

  useEffect(() => {
    const start = Date.now();
    const timer = setInterval(() => {
      setElapsedSec(Math.floor((Date.now() - start) / 1000));
    }, 1000);
    return () => clearInterval(timer);
  }, [call.id]);

  useEffect(() => {
    if (call.status === 'connected' || webrtcState === 'connected') return;
    return playSoftRingtone();
  }, [call.id, call.status, webrtcState]);

  useEffect(() => {
    let cancelled = false;
    let sigTimer: ReturnType<typeof setInterval> | null = null;
    lastSignalAtRef.current = '';
    setWebrtcState('connecting');

    const init = async () => {
      let iceServers: RTCIceServer[] = [{ urls: 'stun:stun.l.google.com:19302' }];
      try {
        const turnRes = await apiRequest<{ iceServers?: RTCIceServer[] }>('/api/webrtc/turn');
        if (Array.isArray(turnRes.iceServers) && turnRes.iceServers.length > 0) {
          iceServers = turnRes.iceServers;
        }
      } catch {}
      if (cancelled) return;

      const pc = new RTCPeerConnection({ iceServers });
      pcRef.current = pc;

      pc.onicecandidate = (ev) => {
        if (ev.candidate) {
          apiRequest(`/api/calls/${call.id}/signal`, {
            method: 'POST',
            body: { signalType: 'ice', payload: ev.candidate }
          }).catch(() => {});
        }
      };

      pc.ontrack = (ev) => {
        const stream = ev.streams[0];
        if (stream) {
          if (remoteVideoRef.current) remoteVideoRef.current.srcObject = stream;
          if (remoteAudioRef.current) remoteAudioRef.current.srcObject = stream;
        }
        setWebrtcState('connected');
      };

      pc.onconnectionstatechange = () => setWebrtcState(pc.connectionState);

      try {
        const stream = await navigator.mediaDevices?.getUserMedia({
          audio: true,
          video: call.call_type === 'video'
        });
        if (!cancelled && stream) {
          setLocalStream(stream);
          if (localVideoRef.current) localVideoRef.current.srcObject = stream;
          stream.getTracks().forEach((t) => pc.addTrack(t, stream));
        }
      } catch {
        setWebrtcState('audio_unavailable');
      }

      if (cancelled) return;

      if (call.caller_id === myUserId) {
        try {
          const offer = await pc.createOffer();
          await pc.setLocalDescription(offer);
          await apiRequest(`/api/calls/${call.id}/signal`, {
            method: 'POST',
            body: { signalType: 'offer', payload: offer }
          });
        } catch {}
      }

      sigTimer = setInterval(async () => {
        if (cancelled) return;
        try {
          const res = await apiRequest<{
            signals: Array<{ signalType: string; payload: any; createdAt: string }>;
          }>(`/api/calls/${call.id}/signals?since=${encodeURIComponent(lastSignalAtRef.current)}`);
          for (const sig of res.signals || []) {
            lastSignalAtRef.current = sig.createdAt;
            if (sig.signalType === 'offer' && call.callee_id === myUserId) {
              await pc.setRemoteDescription(new RTCSessionDescription(sig.payload));
              const answer = await pc.createAnswer();
              await pc.setLocalDescription(answer);
              await apiRequest(`/api/calls/${call.id}/signal`, {
                method: 'POST',
                body: { signalType: 'answer', payload: answer }
              });
            } else if (sig.signalType === 'answer' && call.caller_id === myUserId) {
              if (!pc.currentRemoteDescription) {
                await pc.setRemoteDescription(new RTCSessionDescription(sig.payload));
              }
            } else if (sig.signalType === 'ice') {
              await pc.addIceCandidate(new RTCIceCandidate(sig.payload)).catch(() => {});
            }
          }
        } catch {}
      }, 2000);
    };

    void init();

    return () => {
      cancelled = true;
      if (sigTimer) clearInterval(sigTimer);
      pcRef.current?.close();
      pcRef.current = null;
      setLocalStream((prev) => {
        prev?.getTracks().forEach((t) => t.stop());
        return null;
      });
    };
  }, [call.id, call.call_type, call.caller_id, call.callee_id, myUserId]);

  const toggleMute = () => {
    const next = !muted;
    setMuted(next);
    localStream?.getAudioTracks().forEach((t) => {
      t.enabled = !next;
    });
  };

  const toggleCam = () => {
    const next = !cameraOff;
    setCameraOff(next);
    localStream?.getVideoTracks().forEach((t) => {
      t.enabled = !next;
    });
  };

  const mins = Math.floor(elapsedSec / 60);
  const secs = elapsedSec % 60;
  const durationLabel = `${mins}:${String(secs).padStart(2, '0')}`;

  return {
    webrtcState,
    muted,
    cameraOff,
    speakerMode,
    setSpeakerMode,
    toggleMute,
    toggleCam,
    durationLabel,
    localVideoRef,
    remoteVideoRef,
    remoteAudioRef
  };
}

export function AudioCallScreen({
  call,
  myUserId,
  onEnd
}: {
  call: CallRecord;
  myUserId: string;
  onEnd: (call: CallRecord) => void;
}) {
  const rtc = useWebRtcCall(call, myUserId);
  const outgoing = call.caller_id === myUserId;
  const peerName = outgoing
    ? call.callee_display_name || `@${call.callee_username || 'Friend'}`
    : call.caller_display_name || `@${call.caller_username || 'Friend'}`;
  const peerAvatar = outgoing ? call.callee_avatar_url : call.caller_avatar_url;

  return (
    <div className="fixed inset-0 z-[75] flex flex-col items-center justify-between bg-gradient-to-b from-blue-950 via-neutral-950 to-neutral-950 px-6 py-12 text-white">
      <audio ref={rtc.remoteAudioRef} autoPlay playsInline />
      <div className="flex items-center gap-1.5 rounded-full bg-white/10 px-3.5 py-1.5 text-xs font-semibold text-emerald-300 backdrop-blur">
        <Shield size={13} /> Encrypted Audio · {rtc.webrtcState}
      </div>

      <div className="text-center">
        <div className="mx-auto flex w-fit justify-center rounded-full p-3 ring-4 ring-blue-500/30">
          <UserAvatar src={peerAvatar} name={peerName} size="xl" />
        </div>
        <h2 className="mt-6 text-2xl font-bold">{peerName}</h2>
        <p className="mt-2 font-mono text-lg text-blue-200">{rtc.durationLabel}</p>
        <p className="mt-1 text-xs text-neutral-400">Never recorded · DTLS/SRTP</p>
      </div>

      <div className="flex items-center gap-5">
        <button
          type="button"
          onClick={rtc.toggleMute}
          aria-label={rtc.muted ? 'Unmute' : 'Mute'}
          className={`flex h-14 w-14 items-center justify-center rounded-full transition ${
            rtc.muted ? 'bg-amber-500 text-white' : 'bg-white/15 text-white hover:bg-white/25'
          }`}
        >
          {rtc.muted ? <MicOff size={22} /> : <Mic size={22} />}
        </button>
        <button
          type="button"
          onClick={() => onEnd(call)}
          aria-label="End audio call"
          className="flex h-16 w-16 items-center justify-center rounded-full bg-red-600 text-white shadow-xl shadow-red-600/30 hover:bg-red-500"
        >
          <PhoneOff size={26} />
        </button>
        <button
          type="button"
          onClick={() => rtc.setSpeakerMode(!rtc.speakerMode)}
          aria-label="Speaker"
          className={`flex h-14 w-14 items-center justify-center rounded-full transition ${
            rtc.speakerMode ? 'bg-blue-600 text-white' : 'bg-white/15 text-white hover:bg-white/25'
          }`}
        >
          <Volume2 size={22} />
        </button>
      </div>
    </div>
  );
}

export function VideoCallScreen({
  call,
  myUserId,
  onEnd
}: {
  call: CallRecord;
  myUserId: string;
  onEnd: (call: CallRecord) => void;
}) {
  const rtc = useWebRtcCall(call, myUserId);
  const outgoing = call.caller_id === myUserId;
  const peerName = outgoing
    ? call.callee_display_name || `@${call.callee_username || 'Friend'}`
    : call.caller_display_name || `@${call.caller_username || 'Friend'}`;

  return (
    <div className="fixed inset-0 z-[75] flex flex-col bg-neutral-950 text-white">
      <div className="relative flex-1 overflow-hidden">
        <video
          ref={rtc.remoteVideoRef}
          autoPlay
          playsInline
          className="h-full w-full object-cover"
        />
        <div className="pointer-events-none absolute inset-x-0 top-0 flex items-center justify-between bg-gradient-to-b from-black/70 to-transparent p-5">
          <div>
            <div className="text-base font-bold">{peerName}</div>
            <div className="flex items-center gap-1.5 text-xs text-emerald-300">
              <Shield size={12} /> {rtc.webrtcState} · {rtc.durationLabel}
            </div>
          </div>
        </div>
        <video
          ref={rtc.localVideoRef}
          autoPlay
          muted
          playsInline
          className="absolute bottom-24 right-4 h-40 w-28 rounded-2xl border-2 border-white/30 bg-black object-cover shadow-2xl sm:h-48 sm:w-36"
        />
      </div>

      <div className="flex items-center justify-center gap-4 border-t border-white/10 bg-neutral-950/95 px-6 py-5">
        <button
          type="button"
          onClick={rtc.toggleMute}
          aria-label={rtc.muted ? 'Unmute' : 'Mute'}
          className={`flex h-13 w-13 items-center justify-center rounded-full ${
            rtc.muted ? 'bg-amber-500 text-white' : 'bg-white/15 text-white'
          }`}
        >
          {rtc.muted ? <MicOff size={20} /> : <Mic size={20} />}
        </button>
        <button
          type="button"
          onClick={rtc.toggleCam}
          aria-label={rtc.cameraOff ? 'Turn camera on' : 'Turn camera off'}
          className={`flex h-13 w-13 items-center justify-center rounded-full ${
            rtc.cameraOff ? 'bg-amber-500 text-white' : 'bg-white/15 text-white'
          }`}
        >
          {rtc.cameraOff ? <VideoOff size={20} /> : <Video size={20} />}
        </button>
        <button
          type="button"
          onClick={() => rtc.setSpeakerMode(!rtc.speakerMode)}
          aria-label="Speaker"
          className={`flex h-13 w-13 items-center justify-center rounded-full ${
            rtc.speakerMode ? 'bg-blue-600 text-white' : 'bg-white/15 text-white'
          }`}
        >
          <Volume2 size={20} />
        </button>
        <button
          type="button"
          onClick={() => onEnd(call)}
          aria-label="End video call"
          className="flex h-13 items-center gap-2 rounded-full bg-red-600 px-6 text-sm font-bold text-white shadow-lg shadow-red-600/30 hover:bg-red-500"
        >
          <PhoneOff size={20} /> End
        </button>
      </div>
    </div>
  );
}

export function CallEndedPanel({
  call,
  myUserId,
  onClose
}: {
  call: CallRecord;
  myUserId: string;
  onClose: () => void;
}) {
  const [adReported, setAdReported] = useState(false);
  const outgoing = call.caller_id === myUserId;
  const peerName = outgoing
    ? call.callee_display_name || `@${call.callee_username || 'Friend'}`
    : call.caller_display_name || `@${call.caller_username || 'Friend'}`;

  return (
    <div className="fixed inset-0 z-[72] flex items-center justify-center bg-black/65 p-4 backdrop-blur-sm">
      <div className="w-full max-w-sm rounded-3xl border border-neutral-200 bg-white p-6 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="text-center">
          <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-blue-50 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
            <CheckCircle2 size={28} />
          </div>
          <h3 className="mt-3 text-lg font-bold text-neutral-900 dark:text-white">Call Ended</h3>
          <p className="mt-1 text-xs text-neutral-500 dark:text-neutral-400">
            {call.call_type.toUpperCase()} call with {peerName} · {formatCallDuration(call.answered_at || call.started_at, call.ended_at)}
          </p>
        </div>

        <div className="mt-5 rounded-2xl border border-neutral-200 bg-neutral-50 p-4 dark:border-neutral-800 dark:bg-neutral-950">
          <span className="inline-block rounded-md bg-blue-100 px-2 py-0.5 text-[10px] font-bold uppercase text-blue-700 dark:bg-blue-900/40 dark:text-blue-300">
            Sponsored
          </span>
          <div className="mt-2 text-sm font-bold text-neutral-900 dark:text-white">
            Protect Your Account with 2-Step Verification
          </div>
          <p className="mt-1 text-xs text-neutral-600 dark:text-neutral-400">
            Add TOTP authenticator codes or passkeys from Profile → Settings &amp; Privacy for stronger security.
          </p>
        </div>

        <div className="mt-5 flex items-center gap-2">
          <button
            type="button"
            disabled={adReported}
            onClick={async () => {
              await apiRequest('/api/reports/problem', {
                method: 'POST',
                body: { category: 'ad_report', description: `Post-call ad report on call ${call.id}` }
              }).catch(() => {});
              setAdReported(true);
            }}
            className="flex flex-1 items-center justify-center gap-1.5 rounded-2xl border border-neutral-200 py-2.5 text-xs font-semibold text-neutral-600 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300 dark:hover:bg-neutral-800"
          >
            <Flag size={13} /> {adReported ? 'Reported' : 'Report Ad'}
          </button>
          <button
            type="button"
            onClick={onClose}
            className="flex-1 rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
          >
            Continue
          </button>
        </div>
      </div>
    </div>
  );
}

export function WarningsBannerModal({
  warning,
  remainingCount,
  onAcknowledge
}: {
  warning: { id: string; reason: string; rule_broken?: string; created_at: string };
  remainingCount: number;
  onAcknowledge: (id: string) => void;
}) {
  return (
    <div className="fixed inset-0 z-[78] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-md rounded-3xl border border-amber-300 bg-white p-6 shadow-2xl dark:border-amber-700/60 dark:bg-neutral-900">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-amber-100 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
            <AlertTriangle size={22} />
          </div>
          <div>
            <h3 className="text-base font-bold text-neutral-900 dark:text-white">Account Safety Warning</h3>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">
              {remainingCount > 1 ? `${remainingCount} unread notices` : 'Please review carefully'}
            </p>
          </div>
        </div>
        <div className="mt-4 rounded-2xl bg-amber-50 p-4 text-sm text-amber-900 dark:bg-amber-950/40 dark:text-amber-200">
          {warning.reason}
          {warning.rule_broken && (
            <div className="mt-2 text-xs font-semibold">Rule referenced: {warning.rule_broken}</div>
          )}
        </div>
        <button
          type="button"
          onClick={() => onAcknowledge(warning.id)}
          className="mt-5 w-full rounded-2xl bg-amber-500 py-3 text-sm font-bold text-neutral-950 hover:bg-amber-400"
        >
          I Understand &amp; Acknowledge
        </button>
      </div>
    </div>
  );
}

export function AccountRestoredModal({ onClose }: { onClose: () => void }) {
  return (
    <div className="fixed inset-0 z-[78] flex items-center justify-center bg-black/70 p-4 backdrop-blur-sm">
      <div className="w-full max-w-sm rounded-3xl border border-emerald-200 bg-white p-6 text-center shadow-2xl dark:border-emerald-800/60 dark:bg-neutral-900">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-full bg-emerald-100 text-emerald-600 dark:bg-emerald-950/60 dark:text-emerald-400">
          <CheckCircle2 size={28} />
        </div>
        <h3 className="mt-4 text-lg font-bold text-neutral-900 dark:text-white">Account Restored</h3>
        <p className="mt-2 text-xs text-neutral-600 dark:text-neutral-400">
          Your account is active again in good standing. Thank you for helping keep LiveConnect safe.
        </p>
        <button
          type="button"
          onClick={onClose}
          className="mt-5 w-full rounded-2xl bg-blue-600 py-2.5 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
        >
          Back to LiveConnect
        </button>
      </div>
    </div>
  );
}

export function UnderMaintenanceScreen({ onRetry }: { onRetry: () => void }) {
  return (
    <div className="flex min-h-screen items-center justify-center bg-neutral-50 p-4 dark:bg-neutral-950">
      <div className="w-full max-w-md rounded-3xl border border-neutral-200 bg-white p-8 text-center shadow-xl dark:border-neutral-800 dark:bg-neutral-900">
        <div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-amber-100 text-amber-600 dark:bg-amber-950/60 dark:text-amber-400">
          <Wrench size={26} />
        </div>
        <h1 className="mt-4 text-xl font-bold text-neutral-900 dark:text-white">Under Maintenance</h1>
        <p className="mt-2 text-sm text-neutral-600 dark:text-neutral-400">
          LiveConnect is undergoing scheduled maintenance to keep things fast and secure. Please check back shortly.
        </p>
        <button
          type="button"
          onClick={onRetry}
          className="mt-6 inline-flex items-center gap-2 rounded-2xl bg-blue-600 px-5 py-2.5 text-sm font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
        >
          <RefreshCw size={15} /> Try Again
        </button>
      </div>
    </div>
  );
}

export function BannedScreen({
  status,
  reason,
  strikeCount,
  onLogout
}: {
  status: string;
  reason?: string | null;
  strikeCount: number;
  onLogout: () => void;
}) {
  const [appealText, setAppealText] = useState('');
  const [sending, setSending] = useState(false);
  const [sent, setSent] = useState(false);

  return (
    <div className="flex min-h-screen items-center justify-center bg-neutral-50 p-4 dark:bg-neutral-950">
      <div className="w-full max-w-md rounded-3xl border border-red-200 bg-white p-6 shadow-2xl dark:border-red-900/60 dark:bg-neutral-900">
        <div className="flex items-center gap-3">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-red-100 text-red-600 dark:bg-red-950/60 dark:text-red-400">
            <Ban size={24} />
          </div>
          <div>
            <h1 className="text-lg font-bold capitalize text-neutral-900 dark:text-white">Account {status}</h1>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">Strikes on file: {strikeCount}</p>
          </div>
        </div>
        <div className="mt-4 rounded-2xl bg-red-50 p-3.5 text-xs text-red-800 dark:bg-red-950/40 dark:text-red-200">
          Reason: {reason || 'Safety policy enforcement'}
        </div>
        {sent ? (
          <div className="mt-4 rounded-2xl border border-emerald-200 bg-emerald-50 p-3.5 text-xs font-medium text-emerald-700 dark:border-emerald-800/50 dark:bg-emerald-950/40 dark:text-emerald-300">
            Your appeal has been submitted for moderator review.
          </div>
        ) : (
          <form
            onSubmit={async (e) => {
              e.preventDefault();
              setSending(true);
              try {
                await apiRequest('/api/appeals', { method: 'POST', body: { reason: appealText } });
                setSent(true);
              } finally {
                setSending(false);
              }
            }}
            className="mt-4 space-y-3"
          >
            <textarea
              required
              rows={3}
              value={appealText}
              onChange={(e) => setAppealText(e.target.value)}
              placeholder="Explain why your account access should be restored..."
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-xs text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
            <button
              type="submit"
              disabled={sending}
              className="w-full rounded-2xl bg-blue-600 py-2.5 text-xs font-bold text-white hover:bg-blue-500 disabled:opacity-60"
            >
              {sending ? 'Submitting...' : 'Submit Appeal'}
            </button>
          </form>
        )}
        <button
          type="button"
          onClick={onLogout}
          className="mt-3 w-full rounded-2xl border border-neutral-200 py-2.5 text-xs font-semibold text-neutral-600 hover:bg-neutral-50 dark:border-neutral-700 dark:text-neutral-300 dark:hover:bg-neutral-800"
        >
          Sign Out
        </button>
      </div>
    </div>
  );
}

export function PwaInstallBanner() {
  const [deferred, setDeferred] = useState<any>(null);
  const [dismissed, setDismissed] = useState(() => {
    try {
      return localStorage.getItem('lc_pwa_install_dismissed') === '1';
    } catch {
      return false;
    }
  });

  useEffect(() => {
    const handler = (e: Event) => {
      e.preventDefault();
      setDeferred(e);
    };
    window.addEventListener('beforeinstallprompt', handler);
    return () => window.removeEventListener('beforeinstallprompt', handler);
  }, []);

  if (!deferred || dismissed) return null;

  return (
    <div className="mb-3 flex items-center justify-between gap-3 rounded-2xl border border-blue-200 bg-blue-50 px-4 py-3 dark:border-blue-900/60 dark:bg-blue-950/40">
      <div className="flex items-center gap-2.5">
        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white">
          <Download size={15} />
        </div>
        <div className="text-xs">
          <div className="font-bold text-neutral-900 dark:text-white">Install LiveConnect App</div>
          <div className="text-neutral-600 dark:text-neutral-400">Add to your home screen for faster access.</div>
        </div>
      </div>
      <div className="flex items-center gap-1.5">
        <button
          type="button"
          onClick={async () => {
            await deferred.prompt();
            setDeferred(null);
          }}
          className="rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-bold text-white"
        >
          Install
        </button>
        <button
          type="button"
          onClick={() => {
            setDismissed(true);
            try {
              localStorage.setItem('lc_pwa_install_dismissed', '1');
            } catch {}
          }}
          aria-label="Dismiss install banner"
          className="rounded-lg p-1.5 text-neutral-500 hover:bg-neutral-200/60 dark:hover:bg-neutral-800"
        >
          <X size={14} />
        </button>
      </div>
    </div>
  );
}

export function PwaUpdateToast() {
  const [waitingWorker, setWaitingWorker] = useState<ServiceWorker | null>(null);

  useEffect(() => {
    if (!('serviceWorker' in navigator)) return;
    navigator.serviceWorker.getRegistration().then((reg) => {
      if (!reg) return;
      if (reg.waiting) setWaitingWorker(reg.waiting);
      reg.addEventListener('updatefound', () => {
        const next = reg.installing;
        if (!next) return;
        next.addEventListener('statechange', () => {
          if (next.state === 'installed' && navigator.serviceWorker.controller) {
            setWaitingWorker(next);
          }
        });
      });
    }).catch(() => {});
  }, []);

  if (!waitingWorker) return null;

  return (
    <div className="fixed bottom-20 right-4 z-[79] flex items-center gap-3 rounded-2xl border border-blue-200 bg-white px-4 py-3 shadow-2xl dark:border-blue-800 dark:bg-neutral-900 md:bottom-6">
      <RefreshCw size={16} className="text-blue-600 dark:text-blue-400" />
      <span className="text-xs font-semibold text-neutral-900 dark:text-white">Update available</span>
      <button
        type="button"
        onClick={() => {
          waitingWorker.postMessage({ type: 'SKIP_WAITING' });
          window.location.reload();
        }}
        className="rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-bold text-white"
      >
        Reload
      </button>
    </div>
  );
}
