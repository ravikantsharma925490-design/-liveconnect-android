import React, { useEffect, useRef, useState } from 'react';
import { Phone, Video, PhoneOff, Mic, MicOff, VideoOff, Trash2, PhoneIncoming, Shield, Volume2, Flag } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { CallRecord } from '../../lib/types';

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
      gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.6);
      osc.connect(gain);
      gain.connect(ctx.destination);
      osc.start();
      osc.stop(ctx.currentTime + 0.6);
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

export function CallsView({
  myUserId,
  activeCall,
  onClearActiveCall,
  onAcceptIncomingCall,
  onCallRecordCreated
}: {
  myUserId: string;
  activeCall: CallRecord | null;
  onClearActiveCall: () => void;
  onAcceptIncomingCall?: (call: CallRecord) => void;
  onCallRecordCreated?: () => void;
}) {
  const [calls, setCalls] = useState<CallRecord[]>([]);
  const [incomingCall, setIncomingCall] = useState<CallRecord | null>(null);
  const [callEndedSummary, setCallEndedSummary] = useState<CallRecord | null>(null);
  const [adFeedbackSent, setAdFeedbackSent] = useState(false);
  const [muted, setMuted] = useState(false);
  const [cameraOff, setCameraOff] = useState(false);
  const [speakerMode, setSpeakerMode] = useState(true);
  const [webrtcState, setWebrtcState] = useState<string>('initializing');
  const [localStream, setLocalStream] = useState<MediaStream | null>(null);

  const localVideoRef = useRef<HTMLVideoElement | null>(null);
  const remoteVideoRef = useRef<HTMLVideoElement | null>(null);
  const pcRef = useRef<RTCPeerConnection | null>(null);
  const lastSignalAtRef = useRef<string>('');

  const loadCalls = async () => {
    try {
      const [histRes, incRes] = await Promise.all([
        apiRequest<{ calls: CallRecord[] }>('/api/calls'),
        apiRequest<{ incoming: CallRecord[] }>('/api/calls/incoming')
      ]);
      setCalls(histRes.calls || []);
      const firstInc = (incRes.incoming || [])[0] || null;
      if (firstInc && firstInc.id !== activeCall?.id) {
        setIncomingCall(firstInc);
      } else if (!firstInc) {
        setIncomingCall(null);
      }
    } catch {}
  };

  useEffect(() => {
    loadCalls();
    const timer = setInterval(loadCalls, 4000);
    return () => clearInterval(timer);
  }, [activeCall?.id]);

  // Play gentle ringtone while waiting or receiving call
  useEffect(() => {
    if (!incomingCall && (!activeCall || activeCall.status === 'connected')) return;
    return playSoftRingtone();
  }, [incomingCall?.id, activeCall?.id, activeCall?.status]);

  // WebRTC PeerConnection + SDP/ICE signaling loop
  useEffect(() => {
    if (!activeCall) {
      pcRef.current?.close();
      pcRef.current = null;
      localStream?.getTracks().forEach((t) => t.stop());
      setLocalStream(null);
      return;
    }

    let cancelled = false;
    let sigTimer: ReturnType<typeof setInterval> | null = null;
    lastSignalAtRef.current = '';
    setWebrtcState('connecting');

    const initPeerAndSignaling = async () => {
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
          apiRequest(`/api/calls/${activeCall.id}/signal`, {
            method: 'POST',
            body: { signalType: 'ice', payload: ev.candidate }
          }).catch(() => {});
        }
      };

      pc.ontrack = (ev) => {
        if (remoteVideoRef.current && ev.streams[0]) {
          remoteVideoRef.current.srcObject = ev.streams[0];
        }
        setWebrtcState('connected');
      };

      pc.onconnectionstatechange = () => {
        setWebrtcState(pc.connectionState);
      };

      try {
        const stream = await navigator.mediaDevices?.getUserMedia({
          audio: true,
          video: activeCall.call_type === 'video'
        });
        if (!cancelled && stream) {
          setLocalStream(stream);
          if (localVideoRef.current) localVideoRef.current.srcObject = stream;
          stream.getTracks().forEach((track) => pc.addTrack(track, stream));
        }
      } catch {
        setWebrtcState('audio_unavailable_signaling_only');
      }

      if (cancelled) return;

      if (activeCall.caller_id === myUserId) {
        try {
          const offer = await pc.createOffer();
          await pc.setLocalDescription(offer);
          await apiRequest(`/api/calls/${activeCall.id}/signal`, {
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
          }>(`/api/calls/${activeCall.id}/signals?since=${encodeURIComponent(lastSignalAtRef.current)}`);
          for (const sig of res.signals || []) {
            lastSignalAtRef.current = sig.createdAt;
            if (sig.signalType === 'offer' && activeCall.callee_id === myUserId) {
              await pc.setRemoteDescription(new RTCSessionDescription(sig.payload));
              const answer = await pc.createAnswer();
              await pc.setLocalDescription(answer);
              await apiRequest(`/api/calls/${activeCall.id}/signal`, {
                method: 'POST',
                body: { signalType: 'answer', payload: answer }
              });
            } else if (sig.signalType === 'answer' && activeCall.caller_id === myUserId) {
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

    initPeerAndSignaling();

    return () => {
      cancelled = true;
      if (sigTimer) clearInterval(sigTimer);
      pcRef.current?.close();
      pcRef.current = null;
    };
  }, [activeCall?.id]);

  const answerIncoming = async (call: CallRecord) => {
    const res = await apiRequest<{ call: CallRecord }>(`/api/calls/${call.id}`, {
      method: 'PATCH',
      body: { status: 'connected' }
    });
    setIncomingCall(null);
    onAcceptIncomingCall?.(res.call || call);
  };

  const declineIncoming = async (call: CallRecord) => {
    await apiRequest(`/api/calls/${call.id}`, { method: 'PATCH', body: { status: 'rejected' } });
    setIncomingCall(null);
    loadCalls();
  };

  const endActiveCall = async () => {
    if (!activeCall) return;
    try {
      const res = await apiRequest<{ call: CallRecord }>(`/api/calls/${activeCall.id}`, {
        method: 'PATCH',
        body: { status: 'ended' }
      });
      setCallEndedSummary(res.call || activeCall);
      setAdFeedbackSent(false);
      loadCalls();
      onCallRecordCreated?.();
    } catch {}
    onClearActiveCall();
  };

  const toggleMute = () => {
    const next = !muted;
    setMuted(next);
    localStream?.getAudioTracks().forEach((t) => (t.enabled = !next));
  };

  const toggleCam = () => {
    const next = !cameraOff;
    setCameraOff(next);
    localStream?.getVideoTracks().forEach((t) => (t.enabled = !next));
  };

  const deleteCallHistory = async (callId: string) => {
    await apiRequest(`/api/calls/${callId}`, { method: 'DELETE' });
    setCalls((prev) => prev.filter((c) => c.id !== callId));
  };

  return (
    <div className="space-y-4">
      {incomingCall && !activeCall && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-emerald-500/40 bg-emerald-950/30 p-5 shadow-xl">
          <div>
            <div className="text-xs font-bold uppercase tracking-wide text-emerald-300">
              Incoming {incomingCall.call_type} Call
            </div>
            <div className="mt-1 text-lg font-bold text-white">
              {incomingCall.caller_display_name || `@${incomingCall.caller_username}` || 'Friend'}
            </div>
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={() => declineIncoming(incomingCall)}
              className="rounded-xl bg-red-600 px-4 py-2 text-xs font-semibold text-white"
            >
              Decline
            </button>
            <button
              type="button"
              onClick={() => answerIncoming(incomingCall)}
              className="rounded-xl bg-emerald-600 px-4 py-2 text-xs font-semibold text-white"
            >
              Accept Call
            </button>
          </div>
        </div>
      )}

      {activeCall && (
        <div className="rounded-2xl border border-blue-500/40 bg-gradient-to-br from-slate-900 to-slate-950 p-6 shadow-2xl">
          <div className="flex flex-wrap items-center justify-between gap-4">
            <div>
              <div className="flex items-center gap-2 text-xs font-semibold text-emerald-400">
                <Shield size={14} /> DTLS/SRTP Encrypted P2P {activeCall.call_type.toUpperCase()} Call
              </div>
              <h3 className="mt-1 text-xl font-bold text-white">Room: {activeCall.room_name}</h3>
              <p className="text-xs text-slate-400">
                Signaling: {activeCall.status} · WebRTC: {webrtcState} · Never recorded
              </p>
            </div>
            <div className="flex items-center gap-2.5">
              <button
                type="button"
                onClick={toggleMute}
                className={`rounded-full p-3 ${muted ? 'bg-amber-600 text-white' : 'bg-slate-800 text-slate-200'}`}
                title={muted ? 'Unmute' : 'Mute'}
              >
                {muted ? <MicOff size={18} /> : <Mic size={18} />}
              </button>
              <button
                type="button"
                onClick={() => setSpeakerMode(!speakerMode)}
                className={`rounded-full p-3 ${speakerMode ? 'bg-blue-600/30 text-blue-300' : 'bg-slate-800 text-slate-200'}`}
                title="Speaker Output"
              >
                <Volume2 size={18} />
              </button>
              {activeCall.call_type === 'video' && (
                <button
                  type="button"
                  onClick={toggleCam}
                  className={`rounded-full p-3 ${cameraOff ? 'bg-amber-600 text-white' : 'bg-slate-800 text-slate-200'}`}
                  title={cameraOff ? 'Camera on' : 'Camera off'}
                >
                  {cameraOff ? <VideoOff size={18} /> : <Video size={18} />}
                </button>
              )}
              <button
                type="button"
                onClick={endActiveCall}
                className="flex items-center gap-2 rounded-full bg-red-600 px-5 py-3 text-sm font-semibold text-white hover:bg-red-500"
              >
                <PhoneOff size={18} /> End Call
              </button>
            </div>
          </div>

          {activeCall.call_type === 'video' && (
            <div className="mt-4 grid gap-3 sm:grid-cols-2">
              <video
                ref={localVideoRef}
                autoPlay
                muted
                playsInline
                className="h-52 w-full rounded-xl border border-slate-800 bg-black object-cover"
              />
              <video
                ref={remoteVideoRef}
                autoPlay
                playsInline
                className="h-52 w-full rounded-xl border border-slate-800 bg-black object-cover"
              />
            </div>
          )}
        </div>
      )}

      {callEndedSummary && (
        <div className="rounded-2xl border border-slate-700 bg-slate-900/90 p-5 shadow-xl">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <span className="rounded bg-blue-500/20 px-2 py-0.5 text-[10px] font-bold uppercase text-blue-300">
                Sponsored · Post-Call Ad
              </span>
              <h4 className="mt-1.5 text-sm font-bold text-white">LiveConnect Private Communications</h4>
              <p className="text-xs text-slate-400">
                {callEndedSummary.call_type.toUpperCase()} call ended cleanly. Keep your conversations encrypted with LiveConnect Family &amp; 2-Step TOTP protection.
              </p>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={async () => {
                  await apiRequest('/api/reports/problem', {
                    method: 'POST',
                    body: { category: 'ad_report', description: `User reported post-call ad on call ${callEndedSummary.id}` }
                  }).catch(() => {});
                  setAdFeedbackSent(true);
                }}
                className="flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1.5 text-xs text-slate-300 hover:text-amber-300"
              >
                <Flag size={12} /> {adFeedbackSent ? 'Reported' : 'Report Ad'}
              </button>
              <button
                type="button"
                onClick={() => setCallEndedSummary(null)}
                className="rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white"
              >
                Continue
              </button>
            </div>
          </div>
        </div>
      )}

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        <h2 className="text-lg font-bold text-white">Call History</h2>
        <p className="text-xs text-slate-400">
          Mutual-follow encrypted WebRTC audio and video calls. Start calls from Chats or Find Friends.
        </p>

        <div className="mt-4 divide-y divide-slate-800/80">
          {calls.length === 0 ? (
            <div className="py-10 text-center text-xs text-slate-500">
              No recent audio or video calls yet.
            </div>
          ) : (
            calls.map((c) => {
              const outgoing = c.caller_id === myUserId;
              const peerName = outgoing
                ? c.callee_display_name || c.callee_username || 'Friend'
                : c.caller_display_name || c.caller_username || 'Friend';
              return (
                <div key={c.id} className="flex items-center justify-between gap-3 py-3">
                  <div className="flex items-center gap-3">
                    <div className="flex h-10 w-10 items-center justify-center rounded-full bg-slate-900 text-blue-400">
                      {c.call_type === 'video' ? <Video size={18} /> : outgoing ? <Phone size={18} /> : <PhoneIncoming size={18} />}
                    </div>
                    <div>
                      <div className="text-sm font-semibold text-white">{peerName}</div>
                      <div className="text-xs text-slate-400">
                        {outgoing ? 'Outgoing' : 'Incoming'} {c.call_type} · {c.status} ·{' '}
                        {new Date(c.created_at).toLocaleString()}
                      </div>
                    </div>
                  </div>
                  <button
                    type="button"
                    onClick={() => deleteCallHistory(c.id)}
                    aria-label="Delete call log"
                    className="rounded-lg p-2 text-slate-400 hover:bg-slate-800 hover:text-red-400"
                  >
                    <Trash2 size={15} />
                  </button>
                </div>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}
