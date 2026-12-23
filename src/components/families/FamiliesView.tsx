import React, { useEffect, useRef, useState } from 'react';
import { collection, limit, onSnapshot, orderBy, query } from 'firebase/firestore';
import {
  Users,
  Plus,
  Send,
  ShieldCheck,
  Check,
  X,
  BarChart2,
  UserPlus,
  Settings2,
  Pin,
  Trash2,
  Flag,
  ArrowLeft
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import { firebaseAuth, firestoreDb } from '../../lib/firebase';
import { playMessageSound } from '../../lib/soundAlerts';
import type { FamilySummary, Profile } from '../../lib/types';
import { FamilyInfoDrawer } from './FamilyInfoDrawer';
import { UserAvatar } from '../common/UiPrimitives';

export function FamiliesView({
  myUserId,
  onActiveFamilyChange,
  onNotify
}: {
  myUserId: string;
  onActiveFamilyChange?: (active: boolean) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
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

  const [infoOpen, setInfoOpen] = useState(false);
  const [pollModalOpen, setPollModalOpen] = useState(false);
  const [pollQuestion, setPollQuestion] = useState('');
  const [pollOptions, setPollOptions] = useState<string[]>(['Yes', 'No']);
  const [inviteModalOpen, setInviteModalOpen] = useState(false);
  const [mutualFriends, setMutualFriends] = useState<Profile[]>([]);
  const [selectedInviteIds, setSelectedInviteIds] = useState<string[]>([]);
  const [reportMsgId, setReportMsgId] = useState<string | null>(null);
  const [reportDetails, setReportDetails] = useState('');

  const seenFamilyMsgIdsRef = useRef<Set<string>>(new Set());
  const initialFamilyLoadRef = useRef<string | null>(null);

  useEffect(() => {
    onActiveFamilyChange?.(Boolean(selectedFamilyId && detail));
  }, [Boolean(selectedFamilyId && detail)]);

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
    } catch {}
  };

  const loadDetail = async (id: string) => {
    try {
      const res = await apiRequest<any>(`/api/families/${id}`);
      const msgs = (res?.messages || []) as Array<{ id: string; sender_id: string }>;
      const isInitial = initialFamilyLoadRef.current !== id;
      let hasNewFromOther = false;
      for (const m of msgs) {
        if (!seenFamilyMsgIdsRef.current.has(m.id)) {
          seenFamilyMsgIdsRef.current.add(m.id);
          if (!isInitial && m.sender_id && m.sender_id !== myUserId) hasNewFromOther = true;
        }
      }
      initialFamilyLoadRef.current = id;
      setDetail(res);
      if (hasNewFromOther) playMessageSound();
    } catch {}
  };

  useEffect(() => {
    loadFamilies();
  }, []);

  useEffect(() => {
    if (!selectedFamilyId) {
      setDetail(null);
      return;
    }
    loadDetail(selectedFamilyId);
    let timer = setInterval(() => loadDetail(selectedFamilyId), 12000);
    let unsub: (() => void) | undefined;
    const fbUid = firebaseAuth.currentUser?.uid;
    if (fbUid && fbUid === myUserId) {
      try {
        const q = query(
          collection(firestoreDb, 'families', selectedFamilyId, 'messages'),
          orderBy('createdAt', 'desc'),
          limit(50)
        );
        unsub = onSnapshot(
          q,
          (snap) => {
            if (!snap.empty) loadDetail(selectedFamilyId);
          },
          () => {
            clearInterval(timer);
            timer = setInterval(() => loadDetail(selectedFamilyId), 5000);
          }
        );
      } catch {}
    }
    return () => {
      clearInterval(timer);
      if (unsub) unsub();
    };
  }, [selectedFamilyId, myUserId]);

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
      onNotify?.('Family created', 'success');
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
      else setNotice('Join request submitted for admin approval.');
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
      else onNotify?.("Safety check-in sent!", 'success');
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
      setNotice(`Sent ${res.sentCount} invitation(s).`);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to invite');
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

  const pinMessage = async (msgId: string, currentlyPinned: boolean) => {
    if (!selectedFamilyId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/messages/${msgId}/pin`, {
      method: 'POST',
      body: { pinned: !currentlyPinned }
    });
    loadDetail(selectedFamilyId);
  };

  const deleteMessage = async (msgId: string) => {
    if (!selectedFamilyId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/messages/${msgId}`, { method: 'DELETE' });
    loadDetail(selectedFamilyId);
  };

  const submitAnonymousReport = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedFamilyId || !reportMsgId) return;
    await apiRequest(`/api/families/${selectedFamilyId}/messages/${reportMsgId}/report`, {
      method: 'POST',
      body: { reason: reportDetails || 'Reported anonymously by Family member' }
    });
    setReportMsgId(null);
    setReportDetails('');
    onNotify?.('Anonymous report submitted to admins', 'success');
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
    <div
      className={`grid overflow-hidden rounded-none border-0 bg-white dark:bg-neutral-900 md:h-[calc(100vh-2.5rem)] md:grid-cols-[330px_1fr] md:rounded-3xl md:border md:border-neutral-200 md:shadow-sm dark:md:border-neutral-800 ${
        selectedFamilyId && detail ? 'h-[100dvh]' : 'min-h-[calc(100dvh-8.5rem)]'
      }`}
    >
      {/* Left Family List */}
      <div className={`flex-col border-neutral-200 dark:border-neutral-800 md:flex md:border-r ${selectedFamilyId && detail ? 'hidden' : 'flex'}`}>
        <div className="flex items-center justify-between border-b border-neutral-200 px-4 py-3.5 dark:border-neutral-800">
          <div>
            <h1 className="text-lg font-bold text-neutral-900 dark:text-white">Family</h1>
            <p className="text-[11px] text-neutral-500 dark:text-neutral-400">Up to 5,000 members</p>
          </div>
          <button
            type="button"
            onClick={() => setShowCreate(!showCreate)}
            className="flex items-center gap-1 rounded-xl bg-blue-600 px-3 py-1.5 text-xs font-bold text-white shadow-md shadow-blue-500/20 hover:bg-blue-500"
          >
            <Plus size={14} /> Create
          </button>
        </div>

        {showCreate && (
          <form onSubmit={createFamily} className="space-y-2 border-b border-neutral-200 bg-neutral-50 p-3 dark:border-neutral-800 dark:bg-neutral-950">
            <input
              required
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="Family group name..."
              className="w-full rounded-xl border border-neutral-200 bg-white px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-900 dark:text-white"
            />
            <button type="submit" className="w-full rounded-xl bg-blue-600 py-2 text-xs font-bold text-white">
              Create Family Group
            </button>
          </form>
        )}

        <div className="flex gap-1.5 border-b border-neutral-200 p-3 dark:border-neutral-800">
          <input
            value={joinCode}
            onChange={(e) => setJoinCode(e.target.value)}
            placeholder="Join with invite code (LC-...)"
            className="min-w-0 flex-1 rounded-xl border border-neutral-200 bg-neutral-50 px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
          />
          <button
            type="button"
            onClick={() => joinCode.trim() && joinByCodeOrId({ inviteCode: joinCode })}
            className="rounded-xl bg-blue-50 px-3 py-2 text-xs font-bold text-blue-600 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-400"
          >
            Join
          </button>
        </div>

        {pendingInvites.length > 0 && (
          <div className="space-y-2 border-b border-amber-200 bg-amber-50/60 p-3 dark:border-amber-900/40 dark:bg-amber-950/20">
            <div className="text-[11px] font-bold uppercase tracking-wider text-amber-700 dark:text-amber-300">
              Pending Invites ({pendingInvites.length})
            </div>
            {pendingInvites.map((inv) => (
              <div key={inv.id} className="rounded-2xl border border-amber-200 bg-white p-2.5 text-xs dark:border-neutral-800 dark:bg-neutral-900">
                <div className="font-bold text-neutral-900 dark:text-white">{inv.family_name}</div>
                <div className="text-[11px] text-neutral-500">Invited by {inv.inviter_name}</div>
                <div className="mt-2 flex gap-1.5">
                  <button type="button" onClick={() => respondInvite(inv.id, 'accept')} className="flex-1 rounded-xl bg-blue-600 py-1.5 text-[11px] font-bold text-white">
                    Accept
                  </button>
                  <button type="button" onClick={() => respondInvite(inv.id, 'decline')} className="flex-1 rounded-xl border border-neutral-200 py-1.5 text-[11px] font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">
                    Decline
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}

        {error && <div className="bg-red-50 px-3 py-2 text-xs text-red-600 dark:bg-red-950/50 dark:text-red-300">{error}</div>}
        {notice && <div className="bg-emerald-50 px-3 py-2 text-xs text-emerald-700 dark:bg-emerald-950/50 dark:text-emerald-300">{notice}</div>}

        <div className="lc-scroll flex-1 divide-y divide-neutral-100 overflow-y-auto dark:divide-neutral-800/70">
          {myFamilies.map((f) => {
            const active = f.id === selectedFamilyId;
            return (
              <button
                key={f.id}
                type="button"
                onClick={() => setSelectedFamilyId(f.id)}
                className={`flex w-full items-center gap-3 px-4 py-3 text-left transition ${
                  active ? 'bg-blue-50 dark:bg-blue-950/30' : 'hover:bg-neutral-50 dark:hover:bg-neutral-800/40'
                }`}
              >
                <UserAvatar src={f.photo_url} name={f.name} size="md" />
                <div className="min-w-0 flex-1">
                  <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{f.name}</div>
                  <div className="truncate text-xs text-neutral-500 dark:text-neutral-400">
                    {f.member_count} members · {f.last_message_text || 'No messages yet'}
                  </div>
                </div>
              </button>
            );
          })}

          {discoverFamilies.length > 0 && (
            <div className="p-3">
              <div className="mb-2 px-1 text-[11px] font-bold uppercase tracking-wider text-neutral-400">Discover</div>
              <div className="space-y-2">
                {discoverFamilies.map((f) => (
                  <div key={f.id} className="flex items-center justify-between gap-2 rounded-2xl border border-neutral-200 p-2.5 dark:border-neutral-800">
                    <div className="min-w-0">
                      <div className="truncate text-xs font-bold text-neutral-900 dark:text-white">{f.name}</div>
                      <div className="text-[11px] text-neutral-500">{f.member_count} members</div>
                    </div>
                    <button
                      type="button"
                      onClick={() => joinByCodeOrId({ familyId: f.id })}
                      className="rounded-xl bg-blue-600 px-3 py-1 text-[11px] font-bold text-white"
                    >
                      Join
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>
      </div>

      {/* Right Family Chat View */}
      <div className={`relative flex-col ${selectedFamilyId && detail ? 'flex' : 'hidden md:flex'} h-full overflow-hidden`}>
        {selectedFamilyId && detail ? (
          <>
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-neutral-200 bg-white px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-900">
              <div className="flex min-w-0 items-center gap-2.5">
                <button
                  type="button"
                  onClick={() => setSelectedFamilyId(null)}
                  aria-label="Back to families"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800 md:hidden"
                >
                  <ArrowLeft size={18} />
                </button>
                <UserAvatar src={detail.family.photo_url} name={detail.family.name} size="sm" />
                <div className="min-w-0">
                  <div className="truncate text-sm font-bold text-neutral-900 dark:text-white">{detail.family.name}</div>
                  <div className="text-[11px] text-neutral-500 dark:text-neutral-400">
                    {detail.family.member_count} members · Role: {detail.myMember.role}
                  </div>
                </div>
              </div>
              <div className="flex items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => sendMessage(undefined, true)}
                  className="flex items-center gap-1 rounded-xl bg-emerald-50 px-2.5 py-1.5 text-xs font-bold text-emerald-700 hover:bg-emerald-100 dark:bg-emerald-950/60 dark:text-emerald-300"
                >
                  <ShieldCheck size={14} /> I’m Safe
                </button>
                <button
                  type="button"
                  onClick={() => setPollModalOpen(true)}
                  title="Create Poll"
                  className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <BarChart2 size={16} />
                </button>
                <button
                  type="button"
                  onClick={openBatchInvite}
                  title="Invite Friends"
                  className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <UserPlus size={16} />
                </button>
                <button
                  type="button"
                  onClick={() => setInfoOpen(true)}
                  title="Family Info & Members"
                  className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <Settings2 size={16} />
                </button>
              </div>
            </div>

            {isAdmin && detail.requests.length > 0 && (
              <div className="flex flex-wrap items-center gap-2 border-b border-amber-200 bg-amber-50 px-4 py-2 text-xs dark:border-amber-900/40 dark:bg-amber-950/25">
                <span className="font-bold text-amber-800 dark:text-amber-300">Join requests:</span>
                {detail.requests.map((r) => (
                  <div key={r.user_id} className="flex items-center gap-1 rounded-xl bg-white px-2.5 py-1 shadow-sm dark:bg-neutral-900">
                    <span className="font-semibold text-neutral-900 dark:text-white">{r.display_name}</span>
                    <button type="button" onClick={() => handleRequest(r.user_id, 'approve')} className="text-emerald-600">
                      <Check size={14} />
                    </button>
                    <button type="button" onClick={() => handleRequest(r.user_id, 'reject')} className="text-red-500">
                      <X size={14} />
                    </button>
                  </div>
                ))}
              </div>
            )}

            {pinnedMsg && (
              <div className="flex items-center justify-between border-b border-blue-200 bg-blue-50/90 px-4 py-2 text-xs text-blue-800 dark:border-blue-900/50 dark:bg-blue-950/40 dark:text-blue-200">
                <span className="flex items-center gap-1.5 truncate">
                  <Pin size={12} /> <strong>Pinned:</strong> {pinnedMsg.content}
                </span>
                {isAdmin && (
                  <button type="button" onClick={() => pinMessage(pinnedMsg.id, true)} className="text-[11px] font-semibold hover:underline">
                    Unpin
                  </button>
                )}
              </div>
            )}

            <div className="lc-scroll flex-1 space-y-3 overflow-y-auto bg-neutral-50/50 p-4 dark:bg-neutral-950">
              {detail.messages.map((m) => {
                if (m.is_deleted) return null;
                const mine = m.sender_id === myUserId;
                let pollData: { question: string; options: Array<{ id: string; text: string; votes: string[] }> } | null = null;
                if (m.type === 'poll') {
                  try {
                    pollData = JSON.parse(m.content);
                  } catch {}
                }

                return (
                  <div key={m.id} className={`flex flex-col ${mine ? 'items-end' : 'items-start'}`}>
                    <div className="group max-w-[82%]">
                      <div
                        className={`rounded-2xl px-4 py-2.5 shadow-sm ${
                          m.type === 'safe_checkin'
                            ? 'border border-emerald-200 bg-emerald-50 text-emerald-800 dark:border-emerald-800 dark:bg-emerald-950/60 dark:text-emerald-200'
                            : mine
                              ? 'bg-blue-600 text-white'
                              : 'border border-neutral-200 bg-white text-neutral-900 dark:border-neutral-800 dark:bg-neutral-900 dark:text-white'
                        }`}
                      >
                        {!mine && (
                          <div className="mb-0.5 text-[10px] font-bold text-blue-600 dark:text-blue-400">
                            {m.sender_name} {m.sender_role !== 'member' ? `(${m.sender_role})` : ''}
                          </div>
                        )}
                        {m.type === 'safe_checkin' ? (
                          <div className="flex items-center gap-1.5 text-sm font-semibold">
                            <ShieldCheck size={16} /> {m.content || "I'm Safe!"}
                          </div>
                        ) : pollData ? (
                          <div className="space-y-2">
                            <div className="text-sm font-bold">{pollData.question}</div>
                            {pollData.options.map((opt) => (
                              <button
                                key={opt.id}
                                type="button"
                                onClick={() => votePoll(m.id, opt.id)}
                                className={`flex w-full items-center justify-between rounded-xl px-3 py-1.5 text-xs font-semibold ${
                                  mine
                                    ? 'bg-white/15 hover:bg-white/25'
                                    : 'bg-neutral-100 hover:bg-blue-50 dark:bg-neutral-800 dark:hover:bg-blue-950/50'
                                }`}
                              >
                                <span>{opt.text}</span>
                                <span>{opt.votes?.length || 0}</span>
                              </button>
                            ))}
                          </div>
                        ) : (
                          <p className="whitespace-pre-wrap text-sm">{m.content}</p>
                        )}
                        <div className="mt-1 text-right text-[10px] opacity-65">
                          {new Date(m.created_at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                        </div>
                      </div>

                      <div className={`mt-1 hidden items-center gap-1 group-hover:flex ${mine ? 'justify-end' : 'justify-start'}`}>
                        {isAdmin && (
                          <button type="button" onClick={() => pinMessage(m.id, Boolean(m.is_pinned))} className="rounded-md bg-white p-1 text-neutral-600 shadow dark:bg-neutral-800 dark:text-neutral-300" title="Pin">
                            <Pin size={12} />
                          </button>
                        )}
                        {!mine && (
                          <button type="button" onClick={() => setReportMsgId(m.id)} className="rounded-md bg-white p-1 text-amber-600 shadow dark:bg-neutral-800" title="Report anonymously">
                            <Flag size={12} />
                          </button>
                        )}
                        {(mine || isAdmin) && (
                          <button type="button" onClick={() => deleteMessage(m.id)} className="rounded-md bg-white p-1 text-red-600 shadow dark:bg-neutral-800" title="Delete">
                            <Trash2 size={12} />
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>

            <form onSubmit={(e) => sendMessage(e, false)} className="flex items-center gap-2 border-t border-neutral-200 bg-white px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-900">
              <input
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="Write a message to Family..."
                className="min-w-0 flex-1 rounded-2xl border border-neutral-200 bg-neutral-50 px-4 py-2 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
              <button type="submit" disabled={!draft.trim()} className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white shadow-md shadow-blue-500/20 disabled:opacity-50">
                <Send size={16} />
              </button>
            </form>

            <FamilyInfoDrawer
              open={infoOpen}
              myUserId={myUserId}
              family={detail.family}
              myRole={detail.myMember.role}
              members={detail.members}
              onClose={() => setInfoOpen(false)}
              onRefresh={() => loadDetail(selectedFamilyId)}
              onLeaveFamily={leaveFamily}
            />
          </>
        ) : (
          <div className="flex flex-1 flex-col items-center justify-center bg-neutral-50/50 p-8 text-center dark:bg-neutral-950">
            <div className="flex h-16 w-16 items-center justify-center rounded-3xl bg-blue-100 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
              <Users size={30} />
            </div>
            <h3 className="mt-4 text-lg font-bold text-neutral-900 dark:text-white">Your Family Space</h3>
            <p className="mt-1 max-w-xs text-xs text-neutral-500 dark:text-neutral-400">
              Create or join a Family group for safety check-ins, polls, and private group chat for up to 5,000 members.
            </p>
          </div>
        )}
      </div>

      {/* Poll Modal */}
      {pollModalOpen && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form onSubmit={submitPoll} className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Create Family Poll</h3>
            <input required value={pollQuestion} onChange={(e) => setPollQuestion(e.target.value)} placeholder="Ask a question..." className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white" />
            {pollOptions.map((opt, idx) => (
              <input key={idx} required value={opt} onChange={(e) => setPollOptions((prev) => prev.map((v, i) => (i === idx ? e.target.value : v)))} placeholder={`Option ${idx + 1}`} className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3 py-2 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white" />
            ))}
            {pollOptions.length < 4 && (
              <button type="button" onClick={() => setPollOptions((prev) => [...prev, ''])} className="text-xs font-semibold text-blue-600">+ Add option</button>
            )}
            <div className="flex gap-2">
              <button type="button" onClick={() => setPollModalOpen(false)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">Cancel</button>
              <button type="submit" className="flex-1 rounded-2xl bg-blue-600 py-2 text-xs font-bold text-white">Post Poll</button>
            </div>
          </form>
        </div>
      )}

      {/* Invite Modal */}
      {inviteModalOpen && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <div className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Invite Mutual Friends (max 10)</h3>
            <div className="max-h-52 space-y-1.5 overflow-y-auto">
              {mutualFriends.map((f) => {
                const checked = selectedInviteIds.includes(f.id);
                return (
                  <label key={f.id} className="flex cursor-pointer items-center gap-2 rounded-xl bg-neutral-50 p-2 text-xs dark:bg-neutral-950">
                    <input type="checkbox" checked={checked} onChange={() => setSelectedInviteIds((prev) => (checked ? prev.filter((id) => id !== f.id) : [...prev, f.id]))} className="accent-blue-600" />
                    <span className="font-semibold text-neutral-900 dark:text-white">{f.display_name}</span>
                  </label>
                );
              })}
            </div>
            <div className="flex gap-2">
              <button type="button" onClick={() => setInviteModalOpen(false)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">Cancel</button>
              <button type="button" onClick={sendBatchInvites} className="flex-1 rounded-2xl bg-blue-600 py-2 text-xs font-bold text-white">Send Invites</button>
            </div>
          </div>
        </div>
      )}

      {/* Anonymous Report Modal */}
      {reportMsgId && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form onSubmit={submitAnonymousReport} className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Anonymous Message Report</h3>
            <p className="text-xs text-neutral-500">Your identity will not be shared with the message sender.</p>
            <textarea required rows={3} value={reportDetails} onChange={(e) => setReportDetails(e.target.value)} placeholder="Describe why this message violates Family rules..." className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 p-3 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white" />
            <div className="flex gap-2">
              <button type="button" onClick={() => setReportMsgId(null)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">Cancel</button>
              <button type="submit" className="flex-1 rounded-2xl bg-amber-500 py-2 text-xs font-bold text-neutral-950">Report Anonymously</button>
            </div>
          </form>
        </div>
      )}
    </div>
  );
}
