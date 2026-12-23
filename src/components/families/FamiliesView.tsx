import React, { useEffect, useState } from 'react';
import {
  Users,
  Plus,
  KeyRound,
  Send,
  ShieldCheck,
  Check,
  X,
  BarChart2,
  UserPlus,
  Settings2,
  Pin,
  Trash2,
  Flag
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { FamilySummary, Profile } from '../../lib/types';
import { FamilyInfoDrawer } from './FamilyInfoDrawer';

export function FamiliesView({ myUserId }: { myUserId: string }) {
  const [myFamilies, setMyFamilies] = useState<FamilySummary[]>([]);
  const [discoverFamilies, setDiscoverFamilies] = useState<FamilySummary[]>([]);
  const [pendingInvites, setPendingInvites] = useState<Array<Record<string, any>>>([]);
  const [selectedFamilyId, setSelectedFamilyId] = useState<string | null>(null);
  const [detail, setDetail] = useState<{
    family: FamilySummary;
    myMember: { role: string };
    members: Array<{ user_id: string; display_name: string; username: string; role: string; relation_tag?: string | null }>;
    requests: Array<{ user_id: string; display_name: string; username: string }>;
    messages: Array<{
      id: string;
      sender_id: string;
      sender_name: string;
      sender_role: string;
      type: string;
      content: string;
      is_pinned?: number;
      is_deleted?: number;
      created_at: string;
    }>;
  } | null>(null);

  const [showCreate, setShowCreate] = useState(false);
  const [newName, setNewName] = useState('');
  const [joinCode, setJoinCode] = useState('');
  const [draft, setDraft] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');

  // Parity modals & drawers
  const [infoOpen, setInfoOpen] = useState(false);
  const [pollModalOpen, setPollModalOpen] = useState(false);
  const [pollQuestion, setPollQuestion] = useState('');
  const [pollOptions, setPollOptions] = useState<string[]>(['Yes', 'No']);
  const [inviteModalOpen, setInviteModalOpen] = useState(false);
  const [mutualFriends, setMutualFriends] = useState<Profile[]>([]);
  const [selectedInviteIds, setSelectedInviteIds] = useState<string[]>([]);
  const [reportMsgId, setReportMsgId] = useState<string | null>(null);
  const [reportDetails, setReportDetails] = useState('');

  const loadFamilies = async () => {
    try {
      const res = await apiRequest<{
        myFamilies: FamilySummary[];
        discoverFamilies: FamilySummary[];
        pendingInvites?: Array<Record<string, any>>;
      }>('/api/families');
      setMyFamilies(res.myFamilies || []);
      setDiscoverFamilies(res.discoverFamilies || []);
      setPendingInvites(res.pendingInvites || []);
      if (!selectedFamilyId && res.myFamilies?.length) {
        setSelectedFamilyId(res.myFamilies[0].id);
      }
    } catch {}
  };

  const loadDetail = async (id: string) => {
    try {
      const res = await apiRequest<any>(`/api/families/${id}`);
      setDetail(res);
    } catch {}
  };

  useEffect(() => {
    loadFamilies();
  }, []);

  useEffect(() => {
    if (selectedFamilyId) {
      loadDetail(selectedFamilyId);
      const timer = setInterval(() => loadDetail(selectedFamilyId), 5000);
      return () => clearInterval(timer);
    } else {
      setDetail(null);
    }
  }, [selectedFamilyId]);

  const createFamily = async (e: React.FormEvent) => {
    e.preventDefault();
    setError('');
    try {
      const res = await apiRequest<{ family: FamilySummary }>('/api/families', {
        method: 'POST',
        body: { name: newName }
      });
      setNewName('');
      setShowCreate(false);
      await loadFamilies();
      setSelectedFamilyId(res.family.id);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to create Family');
    }
  };

  const respondInvite = async (inviteId: string, action: 'accept' | 'decline') => {
    const res = await apiRequest<{ familyId: string }>(`/api/families/invites/${inviteId}/respond`, {
      method: 'POST',
      body: { action }
    });
    await loadFamilies();
    if (action === 'accept' && res.familyId) setSelectedFamilyId(res.familyId);
  };

  const joinByCodeOrId = async (payload: { familyId?: string; inviteCode?: string }) => {
    setError('');
    try {
      const res = await apiRequest<{ status: string; familyId: string }>('/api/families/join', {
        method: 'POST',
        body: payload
      });
      setJoinCode('');
      await loadFamilies();
      if (res.status === 'active') setSelectedFamilyId(res.familyId);
      else setNotice('Join request submitted for Family admin approval.');
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to join Family');
    }
  };

  const sendMessage = async (e?: React.FormEvent, safeCheckin = false) => {
    if (e) e.preventDefault();
    if (!selectedFamilyId) return;
    if (!safeCheckin && !draft.trim()) return;
    try {
      await apiRequest(`/api/families/${selectedFamilyId}/messages`, {
        method: 'POST',
        body: { content: draft.trim(), safeCheckin }
      });
      if (!safeCheckin) setDraft('');
      loadDetail(selectedFamilyId);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to send');
    }
  };

  const submitPoll = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedFamilyId) return;
    try {
      await apiRequest(`/api/families/${selectedFamilyId}/polls`, {
        method: 'POST',
        body: { question: pollQuestion, options: pollOptions.filter((o) => o.trim()) }
      });
      setPollModalOpen(false);
      setPollQuestion('');
      setPollOptions(['Yes', 'No']);
      loadDetail(selectedFamilyId);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not post poll');
    }
  };

  const votePoll = async (msgId: string, optionId: string) => {
    if (!selectedFamilyId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/messages/${msgId}/vote`, {
      method: 'POST',
      body: { optionId }
    });
    loadDetail(selectedFamilyId);
  };

  const openBatchInvite = async () => {
    setInviteModalOpen(true);
    setSelectedInviteIds([]);
    try {
      const res = await apiRequest<{ users: Profile[] }>('/api/users/search?q=');
      setMutualFriends((res.users || []).filter((u) => u.isMutual));
    } catch {}
  };

  const sendBatchInvites = async () => {
    if (!selectedFamilyId || selectedInviteIds.length === 0) return;
    try {
      const res = await apiRequest<{ sentCount: number }>(`/api/families/${selectedFamilyId}/invite`, {
        method: 'POST',
        body: { userIds: selectedInviteIds.slice(0, 10) }
      });
      setInviteModalOpen(false);
      setNotice(`Sent ${res.sentCount} Family invitation(s).`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to send invitations');
    }
  };

  const handleRequest = async (userId: string, action: 'approve' | 'reject') => {
    if (!selectedFamilyId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/requests/${userId}`, {
      method: 'POST',
      body: { action }
    });
    loadDetail(selectedFamilyId);
  };

  const leaveFamily = async () => {
    if (!selectedFamilyId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/leave`, { method: 'POST' });
    setInfoOpen(false);
    setSelectedFamilyId(null);
    loadFamilies();
  };

  const isAdmin = detail?.myMember?.role === 'owner' || detail?.myMember?.role === 'admin';
  const pinnedMsg = detail?.messages.find((m) => m.is_pinned && !m.is_deleted);

  return (
    <div className="grid h-[calc(100vh-8rem)] grid-cols-1 overflow-hidden rounded-2xl border border-slate-800 bg-slate-950 md:grid-cols-[310px_1fr]">
      <div className="flex flex-col border-r border-slate-800">
        <div className="flex items-center justify-between border-b border-slate-800 px-4 py-3.5">
          <h2 className="text-base font-bold text-white">Families (up to 5,000)</h2>
          <button
            type="button"
            onClick={() => setShowCreate(!showCreate)}
            className="flex items-center gap-1 rounded-lg bg-blue-600 px-2.5 py-1.5 text-xs font-semibold text-white hover:bg-blue-500"
          >
            <Plus size={14} /> Create
          </button>
        </div>

        {showCreate && (
          <form onSubmit={createFamily} className="space-y-2 border-b border-slate-800 bg-slate-900 p-3">
            <input
              required
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="Family name..."
              className="w-full rounded-lg border border-slate-700 bg-slate-950 px-3 py-2 text-xs text-white"
            />
            <button type="submit" className="w-full rounded-lg bg-blue-600 py-1.5 text-xs font-semibold text-white">
              Create Family Group
            </button>
          </form>
        )}

        <div className="flex gap-1.5 border-b border-slate-800 p-3">
          <input
            value={joinCode}
            onChange={(e) => setJoinCode(e.target.value)}
            placeholder="Invite code (LC-...)"
            className="min-w-0 flex-1 rounded-lg border border-slate-800 bg-slate-900 px-2.5 py-1.5 text-xs text-white"
          />
          <button
            type="button"
            onClick={() => joinCode.trim() && joinByCodeOrId({ inviteCode: joinCode })}
            className="rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs font-semibold text-blue-400 hover:bg-slate-800"
          >
            Join
          </button>
        </div>

        {pendingInvites.length > 0 && (
          <div className="border-b border-slate-800 bg-blue-950/30 p-3 space-y-2">
            <div className="text-[11px] font-bold uppercase text-blue-300">Pending Invites ({pendingInvites.length})</div>
            {pendingInvites.map((inv) => (
              <div key={inv.id} className="rounded-xl border border-slate-800 bg-slate-900 p-2.5 text-xs">
                <div className="font-bold text-white">{inv.family_name}</div>
                <div className="text-[11px] text-slate-400">Invited by {inv.inviter_name}</div>
                <div className="mt-2 flex gap-1.5">
                  <button type="button" onClick={() => respondInvite(inv.id, 'accept')} className="flex-1 rounded-lg bg-blue-600 py-1 text-[11px] font-semibold text-white">
                    Accept
                  </button>
                  <button type="button" onClick={() => respondInvite(inv.id, 'decline')} className="flex-1 rounded-lg border border-slate-700 py-1 text-[11px] text-slate-300">
                    Decline
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}

        {error && <div className="bg-red-950/50 px-3 py-2 text-xs text-red-300">{error}</div>}
        {notice && <div className="bg-emerald-950/50 px-3 py-2 text-xs text-emerald-300">{notice}</div>}

        <div className="lc-scroll flex-1 divide-y divide-slate-800/70 overflow-y-auto">
          {myFamilies.map((f) => (
            <button
              key={f.id}
              type="button"
              onClick={() => setSelectedFamilyId(f.id)}
              className={`flex w-full items-center gap-3 px-4 py-3 text-left ${
                f.id === selectedFamilyId ? 'bg-slate-800/80' : 'hover:bg-slate-900'
              }`}
            >
              <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-indigo-600/20 text-indigo-400">
                <Users size={18} />
              </div>
              <div className="min-w-0 flex-1">
                <div className="truncate text-sm font-semibold text-white">{f.name}</div>
                <div className="text-[11px] text-slate-400">
                  {f.member_count} members · Invite: {f.invite_code}
                </div>
              </div>
            </button>
          ))}

          {discoverFamilies.length > 0 && (
            <div className="p-3">
              <div className="mb-2 text-[11px] font-bold uppercase text-slate-500">Discover Families</div>
              <div className="space-y-2">
                {discoverFamilies.map((f) => (
                  <div key={f.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900/60 p-2.5">
                    <div className="min-w-0">
                      <div className="truncate text-xs font-semibold text-white">{f.name}</div>
                      <div className="text-[11px] text-slate-400">{f.member_count} members</div>
                    </div>
                    <button
                      type="button"
                      onClick={() => joinByCodeOrId({ familyId: f.id })}
                      className="rounded-lg bg-blue-600/20 px-2.5 py-1 text-xs font-semibold text-blue-300"
                    >
                      Request
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      <div className="flex min-h-0 flex-col">
        {detail ? (
          <>
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-slate-800 px-4 py-3">
              <div>
                <h3 className="font-bold text-white">{detail.family.name}</h3>
                <p className="text-xs text-slate-400">
                  {detail.family.member_count} / {detail.family.max_members} members · Invite:{' '}
                  <span className="font-mono text-blue-300">{detail.family.invite_code}</span>
                </p>
              </div>
              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => sendMessage(undefined, true)}
                  className="flex items-center gap-1 rounded-lg bg-emerald-600/20 px-2.5 py-1.5 text-xs font-semibold text-emerald-300 hover:bg-emerald-600/30"
                >
                  <ShieldCheck size={14} /> Safe Check-in
                </button>
                <button
                  type="button"
                  onClick={() => setPollModalOpen(true)}
                  className="flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-900"
                >
                  <BarChart2 size={14} /> Poll
                </button>
                <button
                  type="button"
                  onClick={openBatchInvite}
                  className="flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-900"
                >
                  <UserPlus size={14} /> Invite
                </button>
                <button
                  type="button"
                  onClick={() => setInfoOpen(true)}
                  className="flex items-center gap-1 rounded-lg border border-slate-700 px-2.5 py-1.5 text-xs font-semibold text-blue-300 hover:bg-slate-900"
                >
                  <Settings2 size={14} /> Info
                </button>
              </div>
            </div>

            {pinnedMsg && (
              <div className="flex items-center justify-between border-b border-slate-800 bg-blue-950/30 px-4 py-1.5 text-xs text-blue-200">
                <span className="truncate">
                  <Pin size={12} className="mr-1 inline" /> Pinned: {pinnedMsg.type === 'poll' ? 'Family Poll' : pinnedMsg.content}
                </span>
                {isAdmin && (
                  <button
                    type="button"
                    onClick={async () => {
                      await apiRequest(`/api/families/${detail.family.id}/messages/${pinnedMsg.id}/pin`, { method: 'POST' });
                      loadDetail(detail.family.id);
                    }}
                    className="text-[11px] text-slate-400 hover:text-white"
                  >
                    Unpin
                  </button>
                )}
              </div>
            )}

            {detail.requests.length > 0 && (
              <div className="border-b border-slate-800 bg-amber-950/20 p-3">
                <div className="mb-1.5 text-xs font-bold text-amber-300">
                  Pending Join Requests ({detail.requests.length})
                </div>
                <div className="flex flex-wrap gap-2">
                  {detail.requests.map((r) => (
                    <div key={r.user_id} className="flex items-center gap-2 rounded-lg border border-slate-800 bg-slate-900 px-2.5 py-1 text-xs">
                      <span>{r.display_name}</span>
                      <button type="button" onClick={() => handleRequest(r.user_id, 'approve')} className="text-emerald-400">
                        <Check size={14} />
                      </button>
                      <button type="button" onClick={() => handleRequest(r.user_id, 'reject')} className="text-red-400">
                        <X size={14} />
                      </button>
                    </div>
                  ))}
                </div>
              </div>
            )}

            <div className="lc-scroll flex-1 space-y-3 overflow-y-auto p-4">
              {detail.messages.map((m) => {
                const mine = m.sender_id === myUserId;
                let pollData: { question: string; options: Array<{ id: string; text: string; votes: string[] }> } | null = null;
                if (m.type === 'poll' && !m.is_deleted) {
                  try {
                    pollData = JSON.parse(m.content);
                  } catch {}
                }
                const totalVotes = pollData ? pollData.options.reduce((sum, o) => sum + o.votes.length, 0) : 0;

                return (
                  <div key={m.id} className={`group flex flex-col ${mine ? 'items-end' : 'items-start'}`}>
                    <div className="mb-0.5 flex items-center gap-2 text-[11px] text-slate-400">
                      <span>{m.sender_name} ({m.sender_role})</span>
                      {!m.is_deleted && (
                        <span className="hidden gap-1.5 group-hover:inline-flex">
                          {isAdmin && (
                            <button
                              type="button"
                              onClick={async () => {
                                await apiRequest(`/api/families/${detail.family.id}/messages/${m.id}/pin`, { method: 'POST' });
                                loadDetail(detail.family.id);
                              }}
                              title="Pin / Unpin"
                              className="hover:text-blue-300"
                            >
                              <Pin size={11} />
                            </button>
                          )}
                          {(mine || isAdmin) && (
                            <button
                              type="button"
                              onClick={async () => {
                                await apiRequest(`/api/families/${detail.family.id}/messages/${m.id}`, { method: 'DELETE' });
                                loadDetail(detail.family.id);
                              }}
                              title="Delete for everyone"
                              className="hover:text-red-400"
                            >
                              <Trash2 size={11} />
                            </button>
                          )}
                          {!mine && (
                            <button
                              type="button"
                              onClick={() => setReportMsgId(m.id)}
                              title="Report anonymously"
                              className="hover:text-amber-400"
                            >
                              <Flag size={11} />
                            </button>
                          )}
                        </span>
                      )}
                    </div>

                    {m.is_deleted ? (
                      <div className="rounded-2xl border border-slate-800 bg-slate-900/50 px-3.5 py-2 text-xs italic text-slate-500">
                        {m.content}
                      </div>
                    ) : pollData ? (
                      <div className="w-72 rounded-2xl border border-slate-700 bg-slate-900 p-3.5 text-xs text-white">
                        <div className="font-bold text-blue-300">Poll: {pollData.question}</div>
                        <div className="mt-2.5 space-y-2">
                          {pollData.options.map((opt) => {
                            const voted = opt.votes.includes(myUserId);
                            const pct = totalVotes ? Math.round((opt.votes.length / totalVotes) * 100) : 0;
                            return (
                              <button
                                key={opt.id}
                                type="button"
                                onClick={() => votePoll(m.id, opt.id)}
                                className={`relative w-full overflow-hidden rounded-xl border px-3 py-2 text-left ${
                                  voted ? 'border-blue-500 bg-blue-950/40' : 'border-slate-700 bg-slate-950'
                                }`}
                              >
                                <div className="absolute inset-y-0 left-0 bg-blue-600/20" style={{ width: `${pct}%` }} />
                                <div className="relative flex justify-between font-semibold">
                                  <span>{opt.text}</span>
                                  <span>{opt.votes.length} ({pct}%)</span>
                                </div>
                              </button>
                            );
                          })}
                        </div>
                        <div className="mt-2 text-[10px] text-slate-500">{totalVotes} total vote(s)</div>
                      </div>
                    ) : (
                      <div
                        className={`max-w-[78%] rounded-2xl px-3.5 py-2 text-sm ${
                          m.type === 'safe_checkin'
                            ? 'border border-emerald-500/40 bg-emerald-950/60 text-emerald-100'
                            : mine
                              ? 'bg-blue-600 text-white'
                              : 'bg-slate-800 text-slate-100'
                        }`}
                      >
                        {m.content}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            <form onSubmit={(e) => sendMessage(e, false)} className="flex gap-2 border-t border-slate-800 p-3">
              <input
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder={
                  detail.family.only_admins_can_send && !isAdmin
                    ? 'Only Family admins can post right now...'
                    : 'Message your Family...'
                }
                disabled={Boolean(detail.family.only_admins_can_send && !isAdmin)}
                className="flex-1 rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white outline-none focus:border-blue-500 disabled:opacity-50"
              />
              <button
                type="submit"
                disabled={Boolean(detail.family.only_admins_can_send && !isAdmin)}
                className="flex items-center gap-1.5 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-500 disabled:opacity-50"
              >
                <Send size={15} /> Send
              </button>
            </form>
          </>
        ) : (
          <div className="flex flex-1 flex-col items-center justify-center p-8 text-center text-slate-400">
            <KeyRound size={36} className="mb-3 text-indigo-400" />
            <h3 className="text-base font-bold text-white">Create or Join a Family Group</h3>
            <p className="mt-1 max-w-sm text-xs">
              Private groups support up to 5,000 members with polls, batch invites, and privacy protections above 50 members.
            </p>
          </div>
        )}
      </div>

      {detail && (
        <FamilyInfoDrawer
          open={infoOpen}
          myUserId={myUserId}
          family={detail.family}
          myRole={detail.myMember.role}
          members={detail.members}
          onClose={() => setInfoOpen(false)}
          onRefresh={() => loadDetail(detail.family.id)}
          onLeaveFamily={leaveFamily}
        />
      )}

      {pollModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <form onSubmit={submitPoll} className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5">
            <h3 className="text-sm font-bold text-white">Create Family Poll</h3>
            <input
              required
              value={pollQuestion}
              onChange={(e) => setPollQuestion(e.target.value)}
              placeholder="Ask your family..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs text-white"
            />
            <div className="space-y-1.5">
              {pollOptions.map((opt, idx) => (
                <input
                  key={idx}
                  required
                  value={opt}
                  onChange={(e) => setPollOptions((prev) => prev.map((v, i) => (i === idx ? e.target.value : v)))}
                  placeholder={`Option ${idx + 1}`}
                  className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3 py-1.5 text-xs text-white"
                />
              ))}
              {pollOptions.length < 6 && (
                <button type="button" onClick={() => setPollOptions((p) => [...p, ''])} className="text-xs font-semibold text-blue-400">
                  + Add option
                </button>
              )}
            </div>
            <div className="flex gap-2">
              <button type="button" onClick={() => setPollModalOpen(false)} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white">
                Post Poll
              </button>
            </div>
          </form>
        </div>
      )}

      {inviteModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <div className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5">
            <h3 className="text-sm font-bold text-white">Invite Mutual Friends (max 10/batch, 50/day)</h3>
            <div className="max-h-52 space-y-1.5 overflow-y-auto">
              {mutualFriends.length === 0 ? (
                <p className="text-xs text-slate-400">No mutual friends available to invite right now.</p>
              ) : (
                mutualFriends.map((u) => {
                  const checked = selectedInviteIds.includes(u.id);
                  return (
                    <label key={u.id} className="flex items-center gap-2 rounded-xl bg-slate-900 px-3 py-2 text-xs text-white">
                      <input
                        type="checkbox"
                        checked={checked}
                        onChange={() =>
                          setSelectedInviteIds((prev) =>
                            checked ? prev.filter((id) => id !== u.id) : prev.length < 10 ? [...prev, u.id] : prev
                          )
                        }
                      />
                      <span>{u.display_name} (@{u.username})</span>
                    </label>
                  );
                })
              )}
            </div>
            <div className="flex gap-2">
              <button type="button" onClick={() => setInviteModalOpen(false)} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs">
                Cancel
              </button>
              <button type="button" onClick={sendBatchInvites} disabled={selectedInviteIds.length === 0} className="flex-1 rounded-xl bg-blue-600 py-2 text-xs font-semibold text-white disabled:opacity-50">
                Send Invites ({selectedInviteIds.length})
              </button>
            </div>
          </div>
        </div>
      )}

      {reportMsgId && detail && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4">
          <form
            onSubmit={async (e) => {
              e.preventDefault();
              await apiRequest(`/api/families/${detail.family.id}/messages/${reportMsgId}/report`, {
                method: 'POST',
                body: { category: 'harassment', details: reportDetails }
              });
              setReportMsgId(null);
              setReportDetails('');
              setNotice('Anonymous Family message report submitted to safety moderators.');
            }}
            className="w-full max-w-sm space-y-3 rounded-2xl border border-slate-700 bg-slate-950 p-5"
          >
            <h3 className="text-sm font-bold text-white">Anonymous Message Report</h3>
            <p className="text-xs text-slate-400">Your identity is never shown to the group or message author.</p>
            <textarea
              rows={3}
              value={reportDetails}
              onChange={(e) => setReportDetails(e.target.value)}
              placeholder="Explain the policy concern..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 p-2.5 text-xs text-white"
            />
            <div className="flex gap-2">
              <button type="button" onClick={() => setReportMsgId(null)} className="flex-1 rounded-xl border border-slate-700 py-2 text-xs">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-xl bg-red-600 py-2 text-xs font-semibold text-white">
                Submit Report
              </button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
