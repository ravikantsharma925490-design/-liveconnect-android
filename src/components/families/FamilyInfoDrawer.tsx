import React, { useState } from 'react';
import { X, RefreshCw, Shield, Lock, Users, Eraser, LogOut, Crown, UserMinus, Tag } from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { FamilySummary } from '../../lib/types';

export function FamilyInfoDrawer({
  open,
  myUserId,
  family,
  myRole,
  members,
  onClose,
  onRefresh,
  onLeaveFamily
}: {
  open: boolean;
  myUserId: string;
  family: FamilySummary;
  myRole: string;
  members: Array<{
    user_id: string;
    display_name: string;
    username: string;
    role: string;
    relation_tag?: string | null;
  }>;
  onClose: () => void;
  onRefresh: () => void;
  onLeaveFamily: () => void;
}) {
  const [editingRelationFor, setEditingRelationFor] = useState<string | null>(null);
  const [relationDraft, setRelationDraft] = useState('');
  const [busy, setBusy] = useState(false);

  if (!open) return null;

  const isAdmin = myRole === 'owner' || myRole === 'admin';
  const isOwner = myRole === 'owner';
  const largeGroupHidden = Number(family.member_count || members.length) > 50 && !isAdmin;
  const visibleMembers = largeGroupHidden
    ? members.filter((m) => m.role === 'owner' || m.role === 'admin' || m.user_id === myUserId)
    : members;

  const updateSetting = async (payload: Record<string, unknown>) => {
    setBusy(true);
    try {
      await apiRequest(`/api/families/${family.id}/settings`, { method: 'PATCH', body: payload });
      onRefresh();
    } finally {
      setBusy(false);
    }
  };

  const memberAction = async (targetId: string, action: string, relationTag?: string) => {
    setBusy(true);
    try {
      await apiRequest(`/api/families/${family.id}/members/${targetId}/action`, {
        method: 'POST',
        body: { action, relationTag }
      });
      setEditingRelationFor(null);
      onRefresh();
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex justify-end bg-black/70 backdrop-blur-sm">
      <div className="flex h-full w-full max-w-md flex-col border-l border-slate-800 bg-slate-950 p-5 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div>
            <h3 className="text-base font-bold text-white">{family.name} Settings</h3>
            <p className="text-xs text-slate-400">
              {family.member_count} / {family.max_members} members · Your role: {myRole}
            </p>
          </div>
          <button type="button" onClick={onClose} aria-label="Close" className="rounded-lg p-1 text-slate-400 hover:text-white">
            <X size={18} />
          </button>
        </div>

        <div className="lc-scroll mt-4 flex-1 space-y-4 overflow-y-auto pr-1">
          <div className="rounded-xl border border-slate-800 bg-slate-900/70 p-3.5 text-xs">
            <div className="flex items-center justify-between">
              <span className="text-slate-400">Invite Code</span>
              <span className="font-mono font-bold text-blue-300">{family.invite_code}</span>
            </div>
            {isAdmin && (
              <button
                type="button"
                disabled={busy}
                onClick={() => updateSetting({ regenerateInviteCode: true })}
                className="mt-2.5 flex items-center gap-1.5 text-[11px] font-semibold text-blue-400 hover:underline"
              >
                <RefreshCw size={12} /> Regenerate Invite Code
              </button>
            )}
          </div>

          {isAdmin && (
            <div className="space-y-2 rounded-xl border border-slate-800 bg-slate-900/70 p-3.5 text-xs">
              <div className="font-bold text-white">Group Governance</div>
              <label className="flex items-center justify-between">
                <span className="flex items-center gap-2 text-slate-300">
                  <Lock size={13} /> Only Admins Can Send
                </span>
                <input
                  type="checkbox"
                  checked={Boolean(family.only_admins_can_send)}
                  onChange={(e) => updateSetting({ onlyAdminsCanSend: e.target.checked })}
                />
              </label>
              <label className="flex items-center justify-between">
                <span className="flex items-center gap-2 text-slate-300">
                  <Shield size={13} /> Require Join Approval
                </span>
                <input
                  type="checkbox"
                  checked={Boolean(family.join_approval_required)}
                  onChange={(e) => updateSetting({ joinApprovalRequired: e.target.checked })}
                />
              </label>
            </div>
          )}

          <div>
            <div className="mb-2 flex items-center justify-between text-xs font-bold text-white">
              <span className="flex items-center gap-1.5">
                <Users size={14} /> Members ({family.member_count})
              </span>
              {largeGroupHidden && (
                <span className="rounded bg-amber-500/15 px-2 py-0.5 text-[10px] text-amber-300">
                  Large Group (&gt;50) Privacy Mode
                </span>
              )}
            </div>
            {largeGroupHidden && (
              <p className="mb-2 text-[11px] text-slate-400">
                To protect member privacy in groups over 50 members, only admins and yourself are listed.
              </p>
            )}
            <div className="space-y-2">
              {visibleMembers.map((m) => {
                const isSelf = m.user_id === myUserId;
                return (
                  <div key={m.user_id} className="rounded-xl border border-slate-800 bg-slate-900 p-2.5 text-xs">
                    <div className="flex items-center justify-between gap-2">
                      <div>
                        <div className="flex items-center gap-1.5 font-semibold text-white">
                          <span>{m.display_name}</span>
                          {m.role === 'owner' && <Crown size={12} className="text-amber-400" />}
                          {m.relation_tag && (
                            <span className="rounded bg-indigo-500/20 px-1.5 py-0.5 text-[10px] text-indigo-300">
                              {m.relation_tag}
                            </span>
                          )}
                        </div>
                        <div className="text-[11px] text-slate-400">
                          @{m.username} · {m.role}
                        </div>
                      </div>

                      <div className="flex items-center gap-1">
                        {(isSelf || isAdmin) && (
                          <button
                            type="button"
                            onClick={() => {
                              setEditingRelationFor(m.user_id);
                              setRelationDraft(m.relation_tag || '');
                            }}
                            title="Set relation label"
                            className="rounded bg-slate-800 p-1.5 text-slate-300 hover:text-white"
                          >
                            <Tag size={12} />
                          </button>
                        )}
                        {isOwner && !isSelf && m.role !== 'owner' && (
                          <button
                            type="button"
                            onClick={() => memberAction(m.user_id, m.role === 'admin' ? 'demote' : 'promote')}
                            className="rounded bg-slate-800 px-2 py-1 text-[10px] font-semibold text-blue-300"
                          >
                            {m.role === 'admin' ? 'Demote' : 'Make Admin'}
                          </button>
                        )}
                        {isAdmin && !isSelf && m.role !== 'owner' && (
                          <button
                            type="button"
                            onClick={() => memberAction(m.user_id, 'remove')}
                            title="Remove member"
                            className="rounded bg-red-600/20 p-1.5 text-red-400"
                          >
                            <UserMinus size={12} />
                          </button>
                        )}
                      </div>
                    </div>

                    {editingRelationFor === m.user_id && (
                      <form
                        onSubmit={(e) => {
                          e.preventDefault();
                          memberAction(m.user_id, 'set_relation', relationDraft);
                        }}
                        className="mt-2 flex gap-1.5"
                      >
                        <input
                          value={relationDraft}
                          onChange={(e) => setRelationDraft(e.target.value)}
                          placeholder="e.g. Sister, Uncle, Coach"
                          className="flex-1 rounded-lg border border-slate-700 bg-slate-950 px-2.5 py-1 text-[11px] text-white"
                        />
                        <button type="submit" className="rounded-lg bg-blue-600 px-2.5 py-1 text-[11px] font-semibold text-white">
                          Save
                        </button>
                      </form>
                    )}
                  </div>
                );
              })}
            </div>
          </div>
        </div>

        <div className="mt-4 flex gap-2 border-t border-slate-800 pt-3">
          <button
            type="button"
            onClick={async () => {
              await apiRequest(`/api/families/${family.id}/clear`, { method: 'POST' });
              onRefresh();
              onClose();
            }}
            className="flex flex-1 items-center justify-center gap-1.5 rounded-xl border border-slate-700 py-2 text-xs font-semibold text-slate-300"
          >
            <Eraser size={14} /> Clear For Me
          </button>
          <button
            type="button"
            onClick={onLeaveFamily}
            className="flex flex-1 items-center justify-center gap-1.5 rounded-xl bg-red-600/20 py-2 text-xs font-semibold text-red-300"
          >
            <LogOut size={14} /> Leave Group
          </button>
        </div>
      </div>
    </div>
  );
}
