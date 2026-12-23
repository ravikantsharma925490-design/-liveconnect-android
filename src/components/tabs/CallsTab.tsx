import React, { useEffect, useState } from 'react';
import {
  Phone,
  Video,
  PhoneIncoming,
  PhoneOutgoing,
  PhoneMissed,
  Trash2,
  RefreshCw,
  Search,
  MessageSquare,
  Flag,
  Eye
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { CallRecord } from '../../lib/types';
import { UserAvatar } from '../common/UiPrimitives';
import { formatCallDuration } from '../overlays/GlobalOverlays';
import { UserProfileModal } from '../social/UserProfileModal';

export function CallsTab({
  myUserId,
  onStartCall,
  onOpenChat,
  onOpenSearch,
  onNotify
}: {
  myUserId: string;
  onStartCall: (userId: string, type: 'audio' | 'video') => void;
  onOpenChat: (userId: string) => void;
  onOpenSearch: () => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  const [calls, setCalls] = useState<CallRecord[]>([]);
  const [loading, setLoading] = useState(true);
  const [clearing, setClearing] = useState(false);
  const [viewingUserId, setViewingUserId] = useState<string | null>(null);
  const [reportTarget, setReportTarget] = useState<{ id: string; name: string } | null>(null);
  const [reportReason, setReportReason] = useState('Harassment');

  const loadCalls = async () => {
    try {
      const res = await apiRequest<{ calls: CallRecord[] }>('/api/calls');
      setCalls(res.calls || []);
    } catch {}
    setLoading(false);
  };

  useEffect(() => {
    loadCalls();
    const timer = setInterval(loadCalls, 8000);
    return () => clearInterval(timer);
  }, []);

  const deleteCall = async (callId: string) => {
    await apiRequest(`/api/calls/${callId}`, { method: 'DELETE' }).catch(() => {});
    setCalls((prev) => prev.filter((c) => c.id !== callId));
    onNotify?.('Call entry removed', 'info');
  };

  const clearHistory = async () => {
    if (calls.length === 0) return;
    setClearing(true);
    try {
      await Promise.all(calls.map((c) => apiRequest(`/api/calls/${c.id}`, { method: 'DELETE' }).catch(() => {})));
      setCalls([]);
      onNotify?.('Call history cleared', 'success');
    } finally {
      setClearing(false);
    }
  };

  const submitReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!reportTarget) return;
    await apiRequest('/api/reports/user', {
      method: 'POST',
      body: { reportedUserId: reportTarget.id, reason: reportReason, description: 'Reported from Calls history' }
    });
    setReportTarget(null);
    onNotify?.('User report submitted', 'success');
  };

  return (
    <div className="mx-auto max-w-3xl space-y-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-3">
          <div className="flex h-11 w-11 items-center justify-center rounded-2xl bg-blue-600 text-white shadow-lg shadow-blue-500/20">
            <Phone size={20} />
          </div>
          <div>
            <h1 className="text-xl font-bold text-neutral-900 dark:text-white">Calls</h1>
            <p className="text-xs text-neutral-500 dark:text-neutral-400">Encrypted 1-to-1 WebRTC audio &amp; video history</p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          {calls.length > 0 && (
            <button
              type="button"
              disabled={clearing}
              onClick={clearHistory}
              className="flex items-center gap-1.5 rounded-2xl border border-neutral-200 bg-white px-3 py-2 text-xs font-semibold text-neutral-600 hover:bg-red-50 hover:text-red-600 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-300 dark:hover:bg-red-950/40 dark:hover:text-red-400"
            >
              <Trash2 size={13} /> Clear History
            </button>
          )}
          <button
            type="button"
            onClick={() => void loadCalls()}
            title="Refresh"
            aria-label="Refresh call history"
            className="flex h-9 w-9 items-center justify-center rounded-2xl border border-neutral-200 bg-white text-neutral-600 hover:bg-neutral-100 dark:border-neutral-800 dark:bg-neutral-900 dark:text-neutral-300 dark:hover:bg-neutral-800"
          >
            <RefreshCw size={15} />
          </button>
          <button
            type="button"
            onClick={onOpenSearch}
            className="flex items-center gap-1.5 rounded-2xl bg-blue-600 px-3.5 py-2 text-xs font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
          >
            <Search size={14} /> New Call
          </button>
        </div>
      </div>

      {/* Call List */}
      <div className="space-y-3">
        {loading ? (
          <div className="rounded-3xl border border-neutral-200 bg-white p-10 text-center text-xs text-neutral-500 dark:border-neutral-800 dark:bg-neutral-900">
            Loading call history...
          </div>
        ) : calls.length === 0 ? (
          <div className="rounded-3xl border border-neutral-200 bg-white p-12 text-center dark:border-neutral-800 dark:bg-neutral-900">
            <Phone size={32} className="mx-auto text-neutral-300 dark:text-neutral-700" />
            <p className="mt-3 text-sm font-semibold text-neutral-700 dark:text-neutral-300">No calls yet</p>
            <p className="mt-1 text-xs text-neutral-500 dark:text-neutral-400">
              Start an encrypted audio or video call from Messages or Search ID.
            </p>
          </div>
        ) : (
          calls.map((c) => {
            const outgoing = c.caller_id === myUserId;
            const peerId = outgoing ? c.callee_id : c.caller_id;
            const peerName = outgoing
              ? c.callee_display_name || `@${c.callee_username || 'Friend'}`
              : c.caller_display_name || `@${c.caller_username || 'Friend'}`;
            const peerAvatar = outgoing ? c.callee_avatar_url : c.caller_avatar_url;
            const missed = !outgoing && (c.status === 'missed' || c.status === 'rejected' || (!c.answered_at && c.status === 'ended'));
            const DirIcon = missed ? PhoneMissed : outgoing ? PhoneOutgoing : PhoneIncoming;
            const duration = c.answered_at ? formatCallDuration(c.answered_at, c.ended_at) : null;

            return (
              <div
                key={c.id}
                className="rounded-3xl border border-neutral-200 bg-white p-4 shadow-sm dark:border-neutral-800 dark:bg-neutral-900"
              >
                <div className="flex items-center justify-between gap-3">
                  <button
                    type="button"
                    onClick={() => setViewingUserId(peerId)}
                    className="flex min-w-0 flex-1 items-center gap-3 text-left"
                  >
                    <UserAvatar src={peerAvatar} name={peerName} size="md" />
                    <div className="min-w-0">
                      <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{peerName}</div>
                      <div
                        className={`mt-0.5 flex flex-wrap items-center gap-1.5 text-xs ${
                          missed ? 'text-red-500' : 'text-neutral-500 dark:text-neutral-400'
                        }`}
                      >
                        <DirIcon size={12} />
                        <span className="capitalize">
                          {missed ? 'Missed' : outgoing ? 'Outgoing' : 'Incoming'} {c.call_type}
                        </span>
                        {duration && <span>· {duration}</span>}
                        <span>· {new Date(c.created_at).toLocaleString()}</span>
                      </div>
                    </div>
                  </button>
                  <div
                    className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-2xl ${
                      c.call_type === 'video'
                        ? 'bg-indigo-50 text-indigo-600 dark:bg-indigo-950/50 dark:text-indigo-400'
                        : 'bg-blue-50 text-blue-600 dark:bg-blue-950/50 dark:text-blue-400'
                    }`}
                  >
                    {c.call_type === 'video' ? <Video size={17} /> : <Phone size={17} />}
                  </div>
                </div>

                <div className="mt-3 flex flex-wrap items-center gap-1.5 border-t border-neutral-100 pt-3 dark:border-neutral-800">
                  <button
                    type="button"
                    onClick={() => setViewingUserId(peerId)}
                    className="flex items-center gap-1 rounded-xl bg-neutral-100 px-2.5 py-1.5 text-[11px] font-semibold text-neutral-700 hover:bg-neutral-200 dark:bg-neutral-800 dark:text-neutral-200"
                  >
                    <Eye size={12} /> Profile
                  </button>
                  <button
                    type="button"
                    onClick={() => onOpenChat(peerId)}
                    className="flex items-center gap-1 rounded-xl bg-neutral-100 px-2.5 py-1.5 text-[11px] font-semibold text-neutral-700 hover:bg-blue-50 hover:text-blue-600 dark:bg-neutral-800 dark:text-neutral-200"
                  >
                    <MessageSquare size={12} /> Chat
                  </button>
                  <button
                    type="button"
                    onClick={() => onStartCall(peerId, 'audio')}
                    className="flex items-center gap-1 rounded-xl bg-emerald-50 px-2.5 py-1.5 text-[11px] font-semibold text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-950/50 dark:text-emerald-300"
                  >
                    <Phone size={12} /> Audio
                  </button>
                  <button
                    type="button"
                    onClick={() => onStartCall(peerId, 'video')}
                    className="flex items-center gap-1 rounded-xl bg-blue-50 px-2.5 py-1.5 text-[11px] font-semibold text-blue-700 hover:bg-blue-100 dark:bg-blue-950/50 dark:text-blue-300"
                  >
                    <Video size={12} /> Video
                  </button>
                  <div className="ml-auto flex items-center gap-1">
                    <button
                      type="button"
                      onClick={() => setReportTarget({ id: peerId, name: peerName })}
                      title="Report user"
                      aria-label="Report user"
                      className="flex h-7 w-7 items-center justify-center rounded-lg text-neutral-400 hover:bg-amber-50 hover:text-amber-600 dark:hover:bg-amber-950/40"
                    >
                      <Flag size={13} />
                    </button>
                    <button
                      type="button"
                      onClick={() => deleteCall(c.id)}
                      title="Delete call"
                      aria-label="Delete call"
                      className="flex h-7 w-7 items-center justify-center rounded-lg text-neutral-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40"
                    >
                      <Trash2 size={13} />
                    </button>
                  </div>
                </div>
              </div>
            );
          })
        )}
      </div>

      {viewingUserId && (
        <UserProfileModal
          userId={viewingUserId}
          onClose={() => setViewingUserId(null)}
          onChat={onOpenChat}
          onCall={onStartCall}
          onNotify={onNotify}
        />
      )}

      {reportTarget && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form onSubmit={submitReport} className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Report {reportTarget.name}</h3>
            <select
              value={reportReason}
              onChange={(e) => setReportReason(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3 py-2.5 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            >
              <option value="Harassment">Harassment</option>
              <option value="Spam">Spam / Scam</option>
              <option value="Inappropriate call">Inappropriate behavior</option>
            </select>
            <div className="flex gap-2">
              <button type="button" onClick={() => setReportTarget(null)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-2xl bg-red-600 py-2 text-xs font-bold text-white">
                Submit Report
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
