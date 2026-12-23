import React, { useEffect, useState } from 'react';
import { BadgeCheck, Megaphone, Trash2, Eraser, LifeBuoy, Plus, Send, CheckCircle2, Bug } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { OfficialMessage, SupportTicket } from '../../lib/types';
import { OfficialSocialHandlesCard } from '../settings/SecurityExtraPanels';

export function OfficialChatView() {
  const [messages, setMessages] = useState<OfficialMessage[]>([]);
  const [announcements, setAnnouncements] = useState<Array<Record<string, any>>>([]);
  const [unreadCount, setUnreadCount] = useState(0);

  const loadData = async () => {
    try {
      const [offRes, annRes] = await Promise.all([
        apiRequest<{ messages: OfficialMessage[]; unreadCount: number }>('/api/official-chat'),
        apiRequest<{ announcements: Array<Record<string, any>> }>('/api/announcements')
      ]);
      setMessages(offRes.messages || []);
      setUnreadCount(offRes.unreadCount || 0);
      setAnnouncements(annRes.announcements || []);
      await apiRequest('/api/official-chat/read', { method: 'POST' });
    } catch {}
  };

  useEffect(() => {
    loadData();
  }, []);

  const hideForMe = async (id: string) => {
    await apiRequest(`/api/official-chat/${id}/hide`, { method: 'POST' });
    setMessages((prev) => prev.filter((m) => m.id !== id));
  };

  const clearForMe = async () => {
    await apiRequest('/api/official-chat/clear', { method: 'POST' });
    setMessages([]);
  };

  return (
    <div className="grid gap-5 lg:grid-cols-[1fr_340px]">
      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-800 pb-4">
          <div className="flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-full bg-gradient-to-br from-blue-500 to-indigo-600 text-white">
              <Megaphone size={20} />
            </div>
            <div>
              <div className="flex items-center gap-1.5 text-base font-bold text-white">
                <span>LiveConnect Official</span>
                <BadgeCheck size={16} className="text-blue-400" />
              </div>
              <p className="text-xs text-slate-400">
                Read-only official broadcast channel · {unreadCount > 0 ? `${unreadCount} new updates` : 'Up to date'}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={clearForMe}
            className="flex items-center gap-1.5 rounded-xl border border-slate-700 bg-slate-900 px-3 py-1.5 text-xs font-semibold text-slate-300 hover:bg-slate-800"
          >
            <Eraser size={14} /> Clear For Me
          </button>
        </div>

        <div className="mt-4 space-y-3">
          {messages.length === 0 ? (
            <div className="rounded-xl border border-slate-800 bg-slate-900/50 p-8 text-center text-xs text-slate-400">
              No official broadcast messages right now. Important updates from LiveConnect staff appear here.
            </div>
          ) : (
            messages.map((m) => (
              <div key={m.id} className="rounded-2xl border border-blue-500/20 bg-slate-900/80 p-4">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-1.5 text-xs font-bold text-blue-300">
                    <BadgeCheck size={14} />
                    <span>Official Broadcast ({m.sender_role})</span>
                  </div>
                  <button
                    type="button"
                    onClick={() => hideForMe(m.id)}
                    title="Delete for me"
                    className="text-slate-500 hover:text-red-400"
                  >
                    <Trash2 size={14} />
                  </button>
                </div>
                {m.text && <p className="mt-2 whitespace-pre-wrap text-sm text-slate-100">{m.text}</p>}
                {m.image_url && <img src={m.image_url} alt="Official attachment" className="mt-2 max-h-60 rounded-xl" />}
                <div className="mt-2 text-[11px] text-slate-500">{new Date(m.created_at).toLocaleString()}</div>
              </div>
            ))
          )}
        </div>
      </div>

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        <h3 className="text-base font-bold text-white">Platform Announcements</h3>
        <div className="mt-3 space-y-3">
          {announcements.length === 0 ? (
            <p className="text-xs text-slate-500">No announcements posted yet.</p>
          ) : (
            announcements.map((a) => (
              <div key={a.id} className="rounded-xl border border-slate-800 bg-slate-900/70 p-3.5">
                <div className="text-sm font-semibold text-white">{a.title}</div>
                <p className="mt-1 text-xs leading-relaxed text-slate-300">{a.message}</p>
                <div className="mt-2 text-[11px] text-slate-500">{new Date(a.created_at).toLocaleDateString()}</div>
              </div>
            ))
          )}
        </div>
      </div>
    </div>
  );
}

export function HelpCenterView() {
  const [tickets, setTickets] = useState<SupportTicket[]>([]);
  const [subject, setSubject] = useState('');
  const [category, setCategory] = useState('general');
  const [message, setMessage] = useState('');
  const [replyDrafts, setReplyDrafts] = useState<Record<string, string>>({});
  const [notice, setNotice] = useState('');

  // Quick Problem Report modal
  const [problemOpen, setProblemOpen] = useState(false);
  const [problemCategory, setProblemCategory] = useState('app_bug');
  const [problemTitle, setProblemTitle] = useState('');
  const [problemDesc, setProblemDesc] = useState('');

  const loadTickets = async () => {
    try {
      const res = await apiRequest<{ tickets: SupportTicket[] }>('/api/support/tickets');
      setTickets(res.tickets || []);
    } catch {}
  };

  useEffect(() => {
    loadTickets();
  }, []);

  const createTicket = async (e: React.FormEvent) => {
    e.preventDefault();
    await apiRequest('/api/support/tickets', {
      method: 'POST',
      body: { category, subject, message }
    });
    setSubject('');
    setMessage('');
    setNotice('Support ticket created! Support staff will respond in-thread.');
    loadTickets();
  };

  const submitProblemReport = async (e: React.FormEvent) => {
    e.preventDefault();
    await apiRequest('/api/reports/problem', {
      method: 'POST',
      body: { category: problemCategory, title: problemTitle, description: problemDesc }
    });
    setProblemOpen(false);
    setProblemTitle('');
    setProblemDesc('');
    setNotice('Technical problem report logged for the engineering team.');
  };

  const sendReply = async (ticketId: string) => {
    const text = (replyDrafts[ticketId] || '').trim();
    if (!text) return;
    await apiRequest(`/api/support/tickets/${ticketId}/replies`, {
      method: 'POST',
      body: { message: text }
    });
    setReplyDrafts((prev) => ({ ...prev, [ticketId]: '' }));
    loadTickets();
  };

  return (
    <div className="grid gap-5 lg:grid-cols-[360px_1fr]">
      <div className="space-y-4">
        <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-blue-400">
              <LifeBuoy size={18} />
              <h2 className="text-base font-bold text-white">Create Support Ticket</h2>
            </div>
            <button
              type="button"
              onClick={() => setProblemOpen(true)}
              className="flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1 text-[11px] font-semibold text-amber-300"
            >
              <Bug size={12} /> Report Bug
            </button>
          </div>

          <form onSubmit={createTicket} className="mt-4 space-y-3">
            <select
              value={category}
              onChange={(e) => setCategory(e.target.value)}
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
            >
              <option value="general">General Help</option>
              <option value="account_deletion">Account Deletion Request</option>
              <option value="safety_abuse">Safety / Abuse Escalation</option>
              <option value="ad_report">Report Inappropriate Ad</option>
              <option value="bug">Technical Bug Report</option>
            </select>
            <input
              required
              value={subject}
              onChange={(e) => setSubject(e.target.value)}
              placeholder="Short subject..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white"
            />
            <textarea
              required
              rows={4}
              value={message}
              onChange={(e) => setMessage(e.target.value)}
              placeholder="Describe how our team can help..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 p-3 text-sm text-white"
            />
            {notice && (
              <div className="flex items-center gap-1.5 text-xs text-emerald-400">
                <CheckCircle2 size={14} /> {notice}
              </div>
            )}
            <button
              type="submit"
              className="flex w-full items-center justify-center gap-1.5 rounded-xl bg-blue-600 py-2.5 text-xs font-semibold text-white hover:bg-blue-500"
            >
              <Plus size={14} /> Submit Ticket
            </button>
          </form>
        </div>

        <OfficialSocialHandlesCard />

        <div className="space-y-2 rounded-2xl border border-slate-800 bg-slate-950 p-5 text-xs text-slate-300">
          <div className="font-bold text-white">Quick Help Center FAQs</div>
          <p><strong>Why can’t I message someone?</strong> Both users must mutually follow each other first.</p>
          <p><strong>Are WebRTC calls private?</strong> Yes, audio/video streams use DTLS/SRTP and are never recorded.</p>
          <p><strong>Support Email:</strong> support@liveconnect.app</p>
        </div>
      </div>

      <div className="rounded-2xl border border-slate-800 bg-slate-950 p-5">
        <h3 className="text-base font-bold text-white">Your Support Tickets ({tickets.length})</h3>
        <div className="mt-4 space-y-4">
          {tickets.length === 0 ? (
            <div className="py-10 text-center text-xs text-slate-500">No support tickets submitted yet.</div>
          ) : (
            tickets.map((t) => (
              <div key={t.id} className="rounded-2xl border border-slate-800 bg-slate-900/70 p-4">
                <div className="flex items-center justify-between gap-2">
                  <div className="font-bold text-white">{t.subject}</div>
                  <span className="rounded-full bg-blue-500/15 px-2.5 py-0.5 text-[11px] font-semibold uppercase text-blue-300">
                    {t.status}
                  </span>
                </div>
                <p className="mt-1.5 text-xs text-slate-300">{t.message}</p>

                {t.replies && t.replies.length > 0 && (
                  <div className="mt-3 space-y-2 border-t border-slate-800 pt-3">
                    {t.replies.map((r) => (
                      <div key={r.id} className="rounded-xl bg-slate-950 px-3 py-2 text-xs">
                        <span className="font-semibold text-blue-300">{r.sender_name}: </span>
                        <span className="text-slate-200">{r.message}</span>
                      </div>
                    ))}
                  </div>
                )}

                <div className="mt-3 flex gap-2">
                  <input
                    value={replyDrafts[t.id] || ''}
                    onChange={(e) => setReplyDrafts((prev) => ({ ...prev, [t.id]: e.target.value }))}
                    placeholder="Add a follow-up reply..."
                    className="flex-1 rounded-xl border border-slate-800 bg-slate-950 px-3 py-1.5 text-xs text-white"
                  />
                  <button
                    type="button"
                    onClick={() => sendReply(t.id)}
                    className="flex items-center gap-1 rounded-xl bg-slate-800 px-3 py-1.5 text-xs font-semibold text-white hover:bg-slate-700"
                  >
                    <Send size={12} /> Reply
                  </button>
                </div>
              </div>
            ))
          )}
        </div>
      </div>

      {problemOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <form onSubmit={submitProblemReport} className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5">
            <h3 className="text-sm font-bold text-white">Report a Technical Problem</h3>
            <select
              value={problemCategory}
              onChange={(e) => setProblemCategory(e.target.value)}
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
            >
              <option value="app_bug">App Crash / UI Bug</option>
              <option value="calls_audio">Audio / Video Call Issue</option>
              <option value="notifications">Missing Notifications</option>
              <option value="other">Other Technical Issue</option>
            </select>
            <input
              required
              value={problemTitle}
              onChange={(e) => setProblemTitle(e.target.value)}
              placeholder="Summary of the issue"
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
            />
            <textarea
              required
              rows={3}
              value={problemDesc}
              onChange={(e) => setProblemDesc(e.target.value)}
              placeholder="Steps to reproduce..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 p-2.5 text-xs text-white"
            />
            <div className="flex gap-2">
              <button type="button" onClick={() => setProblemOpen(false)} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white">
                Send Report
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
