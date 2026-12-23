import React, { useEffect, useRef, useState } from 'react';
import {
  Send,
  BadgeCheck,
  Palette,
  Languages,
  Reply,
  Trash2,
  Phone,
  Video,
  MessageSquarePlus,
  Megaphone,
  Users,
  Pin,
  Paperclip,
  Mic,
  Square,
  Info,
  Clock,
  X
} from 'lucide-react';
import { apiRequest } from '../../lib/api';
import type { ChatMessage, ChatSummary, OfficialMessage, Profile } from '../../lib/types';
import { CHAT_THEMES, CHAT_THEME_GROUPS, getChatThemePatternSpec } from '../../lib/chatThemes';
import { getLanguageEntry, getSavedLanguageCode } from '../../lib/i18n';
import { StyledBubble } from './StyledBubble';
import { GroupInfoDrawer } from './GroupInfoDrawer';

export function ChatsView({
  myUserId,
  darkMode,
  onOpenOfficialTab,
  onStartCall,
  onFindFriends
}: {
  myUserId: string;
  darkMode: boolean;
  onOpenOfficialTab: () => void;
  onStartCall: (userId: string, type: 'audio' | 'video') => void;
  onFindFriends: () => void;
}) {
  const [chats, setChats] = useState<ChatSummary[]>([]);
  const [officialUnread, setOfficialUnread] = useState(0);
  const [latestOfficial, setLatestOfficial] = useState<OfficialMessage | null>(null);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [messages, setMessages] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [replyTo, setReplyTo] = useState<ChatMessage | null>(null);
  const [translatedMap, setTranslatedMap] = useState<Record<string, string>>({});
  const [showThemes, setShowThemes] = useState(false);
  const [themeGroup, setThemeGroup] = useState<string>('all');
  const [showInfoDrawer, setShowInfoDrawer] = useState(false);
  const [showNewGroup, setShowNewGroup] = useState(false);
  const [groupName, setGroupName] = useState('');
  const [mutualFriends, setMutualFriends] = useState<Profile[]>([]);
  const [selectedMemberIds, setSelectedMemberIds] = useState<string[]>([]);
  const [recording, setRecording] = useState(false);
  const [error, setError] = useState('');
  const [sending, setSending] = useState(false);

  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const audioChunksRef = useRef<Blob[]>([]);

  const selectedChat = chats.find((c) => c.id === selectedId) || null;
  const activeTheme = CHAT_THEMES.find((t) => t.id === (selectedChat?.themeId || 'default')) || CHAT_THEMES[0];
  const themePalette = darkMode || activeTheme.forcesDarkFeed ? activeTheme.dark : activeTheme.light;
  const patternSpec = getChatThemePatternSpec(
    activeTheme.pattern,
    themePalette.patternColor,
    themePalette.patternOpacity,
    themePalette.patternAccent
  );

  const loadChats = async () => {
    try {
      const [chatRes, offRes] = await Promise.all([
        apiRequest<{ chats: ChatSummary[] }>('/api/chats'),
        apiRequest<{ messages: OfficialMessage[]; unreadCount: number }>('/api/official-chat')
      ]);
      setChats(chatRes.chats || []);
      setOfficialUnread(offRes.unreadCount || 0);
      const msgs = offRes.messages || [];
      setLatestOfficial(msgs.length ? msgs[msgs.length - 1] : null);
      if (!selectedId && chatRes.chats?.length) {
        setSelectedId(chatRes.chats[0].id);
      }
    } catch {}
  };

  const loadMessages = async (convId: string) => {
    try {
      const res = await apiRequest<{ messages: ChatMessage[] }>(`/api/chats/${convId}/messages`);
      setMessages(res.messages || []);
      await apiRequest(`/api/chats/${convId}/read`, { method: 'POST' });
    } catch {}
  };

  useEffect(() => {
    loadChats();
    const timer = setInterval(loadChats, 8000);
    return () => clearInterval(timer);
  }, []);

  useEffect(() => {
    if (selectedId) {
      loadMessages(selectedId);
      const timer = setInterval(() => loadMessages(selectedId), 4500);
      return () => clearInterval(timer);
    }
  }, [selectedId]);

  const openGroupCreator = async () => {
    setShowNewGroup(true);
    try {
      const res = await apiRequest<{ users: Profile[] }>('/api/users/search?q=');
      setMutualFriends((res.users || []).filter((u) => u.isMutual));
    } catch {}
  };

  const createGroupChat = async (e: React.FormEvent) => {
    e.preventDefault();
    try {
      const res = await apiRequest<{ conversationId: string }>('/api/chats/group', {
        method: 'POST',
        body: { name: groupName, memberIds: selectedMemberIds }
      });
      setGroupName('');
      setSelectedMemberIds([]);
      setShowNewGroup(false);
      await loadChats();
      setSelectedId(res.conversationId);
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to create group');
    }
  };

  const sendPayload = async (body: { content: string; mediaUrl?: string; mediaType?: string }) => {
    if (!selectedId || sending) return;
    setError('');
    setSending(true);
    try {
      const mentions = Array.from(body.content.matchAll(/@([a-zA-Z0-9_]{2,32})/g)).map((m) => m[1]);
      const res = await apiRequest<{ message: ChatMessage }>(`/api/chats/${selectedId}/messages`, {
        method: 'POST',
        body: {
          content: body.content,
          mediaUrl: body.mediaUrl || null,
          mediaType: body.mediaType || null,
          mentions,
          replyToMessageId: replyTo?.id || null
        }
      });
      setMessages((prev) => [...prev, res.message]);
      setDraft('');
      setReplyTo(null);
      loadChats();
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Unable to send message');
    } finally {
      setSending(false);
    }
  };

  const sendMessage = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!draft.trim()) return;
    await sendPayload({ content: draft.trim() });
  };

  const uploadMediaAndSend = async (file: File | undefined) => {
    if (!file || !selectedId) return;
    const reader = new FileReader();
    reader.onload = async () => {
      try {
        const mediaType = file.type.startsWith('video')
          ? 'video'
          : file.type.startsWith('audio')
            ? 'audio'
            : 'image';
        const up = await apiRequest<{ url: string }>('/api/media/upload', {
          method: 'POST',
          body: { dataBase64: String(reader.result || ''), mimeType: file.type, fileName: file.name }
        });
        await sendPayload({
          content: draft.trim(),
          mediaUrl: up.url,
          mediaType
        });
      } catch (err) {
        setError(err instanceof Error ? err.message : 'Media upload failed');
      }
    };
    reader.readAsDataURL(file);
  };

  const toggleVoiceNote = async () => {
    if (recording && mediaRecorderRef.current) {
      mediaRecorderRef.current.stop();
      setRecording(false);
      return;
    }
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const recorder = new MediaRecorder(stream);
      audioChunksRef.current = [];
      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) audioChunksRef.current.push(ev.data);
      };
      recorder.onstop = () => {
        stream.getTracks().forEach((t) => t.stop());
        const blob = new Blob(audioChunksRef.current, { type: recorder.mimeType || 'audio/webm' });
        const reader = new FileReader();
        reader.onload = async () => {
          try {
            const up = await apiRequest<{ url: string }>('/api/media/upload', {
              method: 'POST',
              body: { dataBase64: String(reader.result || ''), mimeType: blob.type, fileName: 'voice-note.webm' }
            });
            await sendPayload({ content: 'Voice note', mediaUrl: up.url, mediaType: 'audio' });
          } catch (err) {
            setError(err instanceof Error ? err.message : 'Voice note upload failed');
          }
        };
        reader.readAsDataURL(blob);
      };
      mediaRecorderRef.current = recorder;
      recorder.start();
      setRecording(true);
    } catch {
      setError('Microphone permission is required for voice notes.');
    }
  };

  const reactToMessage = async (msgId: string, emoji: string) => {
    if (!selectedId) return;
    const res = await apiRequest<{ reactions: Record<string, string[]> }>(
      `/api/chats/${selectedId}/messages/${msgId}/react`,
      { method: 'POST', body: { emoji } }
    );
    setMessages((prev) => prev.map((m) => (m.id === msgId ? { ...m, reactions: res.reactions } : m)));
  };

  const togglePinMessage = async (msgId: string) => {
    if (!selectedId) return;
    const isAlready = selectedChat?.pinnedMessageId === msgId;
    await apiRequest(`/api/chats/${selectedId}/pin/${isAlready ? 'none' : msgId}`, { method: 'POST' });
    loadChats();
  };

  const deleteMessage = async (msgId: string) => {
    if (!selectedId) return;
    await apiRequest(`/api/chats/${selectedId}/messages/${msgId}`, { method: 'DELETE' });
    setMessages((prev) => prev.filter((m) => m.id !== msgId));
  };

  const translateMessage = async (msg: ChatMessage) => {
    try {
      const lang = getLanguageEntry(getSavedLanguageCode());
      const res = await apiRequest<{ translatedText: string }>('/api/messages/translate', {
        method: 'POST',
        body: { text: msg.content, targetLanguage: lang.code, targetLanguageName: lang.name }
      });
      setTranslatedMap((prev) => ({ ...prev, [msg.id]: res.translatedText }));
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Translation unavailable (configure GEMINI_API_KEY)');
    }
  };

  const applyTheme = async (themeId: string) => {
    if (!selectedId) return;
    await apiRequest(`/api/chats/${selectedId}/theme`, { method: 'PATCH', body: { themeId } });
    setChats((prev) => prev.map((c) => (c.id === selectedId ? { ...c, themeId } : c)));
    setShowThemes(false);
  };

  const pinnedMsg = selectedChat?.pinnedMessageId
    ? messages.find((m) => m.id === selectedChat.pinnedMessageId) || null
    : null;

  const mentionSuggestions =
    selectedChat?.type === 'group' && /@[a-z0-9_]*$/i.test(draft)
      ? (selectedChat.members || []).filter((m) => {
          const needle = (draft.split('@').pop() || '').toLowerCase();
          return m.id !== myUserId && (m.username.toLowerCase().includes(needle) || m.display_name.toLowerCase().includes(needle));
        })
      : [];

  return (
    <div className="grid h-[calc(100vh-8rem)] grid-cols-1 overflow-hidden rounded-2xl border border-slate-800 bg-slate-950 md:grid-cols-[310px_1fr]">
      {/* Left Conversation List */}
      <div className={`border-r border-slate-800 bg-slate-950/90 ${selectedChat ? 'hidden md:flex' : 'flex'} flex-col`}>
        <div className="flex items-center justify-between gap-2 border-b border-slate-800 px-4 py-3.5">
          <h2 className="text-base font-bold text-white">Messages</h2>
          <div className="flex gap-1.5">
            <button
              type="button"
              onClick={openGroupCreator}
              className="flex items-center gap-1 rounded-lg border border-slate-700 bg-slate-900 px-2.5 py-1.5 text-xs font-semibold text-slate-200 hover:bg-slate-800"
            >
              <Users size={13} /> Group
            </button>
            <button
              type="button"
              onClick={onFindFriends}
              className="flex items-center gap-1 rounded-lg bg-blue-600/20 px-2.5 py-1.5 text-xs font-semibold text-blue-300 hover:bg-blue-600/30"
            >
              <MessageSquarePlus size={14} /> New
            </button>
          </div>
        </div>

        <div className="lc-scroll flex-1 divide-y divide-slate-800/70 overflow-y-auto">
          {/* Pinned Official LiveConnect Chat */}
          <button
            type="button"
            onClick={onOpenOfficialTab}
            className="flex w-full items-center gap-3 bg-blue-950/20 px-4 py-3 text-left transition hover:bg-blue-950/35"
          >
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-blue-500 to-indigo-600 text-white">
              <Megaphone size={18} />
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-1.5">
                <span className="truncate text-sm font-bold text-white">LiveConnect Official</span>
                <BadgeCheck size={15} className="shrink-0 text-blue-400" />
              </div>
              <p className="truncate text-xs text-slate-400">
                {latestOfficial ? latestOfficial.text || 'Official announcement' : 'Read-only announcements & updates'}
              </p>
            </div>
            {officialUnread > 0 && (
              <span className="rounded-full bg-blue-600 px-2 py-0.5 text-[11px] font-bold text-white">
                {officialUnread}
              </span>
            )}
          </button>

          {chats.length === 0 ? (
            <div className="p-6 text-center text-xs text-slate-400">
              No active direct or group chats yet. Connect with friends or create a group!
            </div>
          ) : (
            chats.map((chat) => {
              const online = Boolean(chat.otherMember?.is_online);
              const active = chat.id === selectedId;
              return (
                <button
                  key={chat.id}
                  type="button"
                  onClick={() => setSelectedId(chat.id)}
                  className={`flex w-full items-center gap-3 px-4 py-3 text-left transition ${
                    active ? 'bg-slate-800/80' : 'hover:bg-slate-900'
                  }`}
                >
                  <div className="relative flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-slate-800 text-sm font-bold text-white">
                    {chat.type === 'group' ? <Users size={18} className="text-indigo-400" /> : chat.name.slice(0, 2).toUpperCase()}
                    {online && (
                      <span className="absolute bottom-0 right-0 h-3 w-3 rounded-full border-2 border-slate-950 bg-emerald-400" />
                    )}
                  </div>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center justify-between gap-2">
                      <span className="truncate text-sm font-semibold text-white">{chat.name}</span>
                      {chat.unreadCount > 0 && (
                        <span className="rounded-full bg-blue-600 px-2 py-0.5 text-[10px] font-bold text-white">
                          {chat.unreadCount}
                        </span>
                      )}
                    </div>
                    <p className="truncate text-xs text-slate-400">
                      {chat.lastMessage?.content || (chat.type === 'group' ? `${chat.members?.length || 1} members` : 'Say hello!')}
                    </p>
                  </div>
                </button>
              );
            })
          )}
        </div>
      </div>

      {/* Right Chat Window */}
      <div className="flex min-h-0 flex-col">
        {selectedChat ? (
          <>
            <div className="flex items-center justify-between border-b border-slate-800 bg-slate-950 px-4 py-3">
              <div className="flex items-center gap-3">
                <button
                  type="button"
                  onClick={() => setSelectedId(null)}
                  className="rounded-lg border border-slate-700 px-2 py-1 text-xs text-slate-300 md:hidden"
                >
                  Back
                </button>
                <div>
                  <div className="flex items-center gap-1.5 font-bold text-white">
                    <span>{selectedChat.name}</span>
                    {selectedChat.otherMember?.is_verified ? <BadgeCheck size={15} className="text-blue-400" /> : null}
                    {Boolean(selectedChat.disappearingSeconds) && (
                      <span title="Disappearing messages active" className="flex items-center gap-0.5 rounded bg-blue-500/20 px-1.5 py-0.5 text-[10px] text-blue-300">
                        <Clock size={10} /> Auto-expire
                      </span>
                    )}
                  </div>
                  <div className="text-[11px] text-slate-400">
                    {selectedChat.type === 'group'
                      ? `${selectedChat.members?.length || 1} members`
                      : selectedChat.otherMember?.is_online
                        ? 'Online now'
                        : 'Offline'}{' '}
                    · Theme: {activeTheme.name}
                  </div>
                </div>
              </div>
              <div className="flex items-center gap-1.5">
                {selectedChat.otherMember && (
                  <>
                    <button
                      type="button"
                      onClick={() => onStartCall(selectedChat.otherMember!.id, 'audio')}
                      title="Audio call"
                      className="rounded-xl border border-slate-800 bg-slate-900 p-2 text-slate-300 hover:text-white"
                    >
                      <Phone size={16} />
                    </button>
                    <button
                      type="button"
                      onClick={() => onStartCall(selectedChat.otherMember!.id, 'video')}
                      title="Video call"
                      className="rounded-xl border border-slate-800 bg-slate-900 p-2 text-slate-300 hover:text-white"
                    >
                      <Video size={16} />
                    </button>
                  </>
                )}
                <button
                  type="button"
                  onClick={() => setShowThemes(!showThemes)}
                  title="Chat Themes (26)"
                  className="rounded-xl border border-slate-800 bg-slate-900 p-2 text-slate-300 hover:text-white"
                >
                  <Palette size={16} />
                </button>
                <button
                  type="button"
                  onClick={() => setShowInfoDrawer(true)}
                  title="Chat Info & Controls"
                  className="rounded-xl border border-slate-800 bg-slate-900 p-2 text-slate-300 hover:text-white"
                >
                  <Info size={16} />
                </button>
              </div>
            </div>

            {showThemes && (
              <div className="border-b border-slate-800 bg-slate-900/95 p-3">
                <div className="mb-2 flex flex-wrap gap-1.5">
                  <button
                    type="button"
                    onClick={() => setThemeGroup('all')}
                    className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                      themeGroup === 'all' ? 'bg-blue-600 text-white' : 'bg-slate-800 text-slate-300'
                    }`}
                  >
                    All (26)
                  </button>
                  {CHAT_THEME_GROUPS.map((g) => (
                    <button
                      key={g.id}
                      type="button"
                      onClick={() => setThemeGroup(g.id)}
                      className={`rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                        themeGroup === g.id ? 'bg-blue-600 text-white' : 'bg-slate-800 text-slate-300'
                      }`}
                    >
                      {g.defaultLabel}
                    </button>
                  ))}
                </div>
                <div className="flex max-h-36 flex-wrap gap-2 overflow-y-auto">
                  {CHAT_THEMES.filter((t) => themeGroup === 'all' || t.group === themeGroup).map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => applyTheme(t.id)}
                      className={`flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-medium ${
                        activeTheme.id === t.id ? 'border-blue-500 bg-blue-600/20 text-white' : 'border-slate-700 text-slate-300'
                      }`}
                    >
                      <span className="h-3 w-3 rounded-full" style={{ background: t.swatchBackground }} />
                      {t.name}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {pinnedMsg && (
              <div className="flex items-center justify-between border-b border-slate-800 bg-blue-950/30 px-4 py-1.5 text-xs text-blue-200">
                <span className="flex items-center gap-1.5 truncate">
                  <Pin size={12} className="shrink-0 text-blue-400" /> Pinned: {pinnedMsg.content}
                </span>
                <button type="button" onClick={() => togglePinMessage(pinnedMsg.id)} className="text-[11px] text-slate-400 hover:text-white">
                  Unpin
                </button>
              </div>
            )}

            <div
              className="lc-scroll relative flex-1 space-y-3 overflow-y-auto p-4"
              style={{
                backgroundColor: themePalette.feedBg,
                backgroundImage: [themePalette.feedGradient, patternSpec?.image].filter(Boolean).join(', ') || undefined,
                backgroundSize: patternSpec?.size || 'cover'
              }}
            >
              {/* Animated Theme Particles */}
              {activeTheme.animation !== 'none' && (
                <div className="pointer-events-none absolute inset-0 overflow-hidden">
                  {Array.from({ length: 12 }).map((_, idx) => (
                    <span
                      key={idx}
                      className="absolute text-sm opacity-45"
                      style={{
                        left: `${(idx * 8.5 + 4) % 96}%`,
                        top: `${(idx * 17 + 8) % 88}%`,
                        animation:
                          activeTheme.animation === 'twinkling_stars'
                            ? `lc-twinkle ${2 + (idx % 3)}s ease-in-out infinite`
                            : `lc-float ${3 + (idx % 3)}s ease-in-out infinite`,
                        animationDelay: `${idx * 0.25}s`
                      }}
                    >
                      {activeTheme.animation === 'floating_hearts'
                        ? '❤️'
                        : activeTheme.animation === 'falling_snow'
                          ? '❄️'
                          : activeTheme.animation === 'rain'
                            ? '💧'
                            : '✨'}
                    </span>
                  ))}
                </div>
              )}

              {messages.map((msg) => {
                const mine = msg.senderId === myUserId;
                const reactions = Object.entries(msg.reactions || {});
                const replyParent = msg.replyToMessageId ? messages.find((m) => m.id === msg.replyToMessageId) : null;
                return (
                  <div key={msg.id} className={`relative z-[1] flex flex-col ${mine ? 'items-end' : 'items-start'}`}>
                    {selectedChat.type === 'group' && !mine && (
                      <span className="mb-0.5 text-[11px] font-semibold text-slate-300">{msg.senderDisplayName}</span>
                    )}
                    <StyledBubble
                      bubbleStyleId={msg.senderBubbleStyle}
                      mine={mine}
                      fallbackBg={themePalette.sentBubbleBg}
                      content={msg.content}
                      mediaUrl={msg.mediaUrl}
                      mediaType={msg.mediaType}
                      replyPreview={replyParent ? `${replyParent.senderDisplayName}: ${replyParent.content.slice(0, 60)}` : null}
                      translatedText={translatedMap[msg.id] || null}
                      footer={
                        <div className="flex items-center justify-end gap-2 text-[10px] opacity-80">
                          <span>{new Date(msg.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}</span>
                          <button type="button" onClick={() => setReplyTo(msg)} title="Reply">
                            <Reply size={12} />
                          </button>
                          <button type="button" onClick={() => reactToMessage(msg.id, '❤️')} title="React">
                            ❤️
                          </button>
                          <button type="button" onClick={() => togglePinMessage(msg.id)} title="Pin message">
                            <Pin size={12} />
                          </button>
                          <button type="button" onClick={() => translateMessage(msg)} title="Translate">
                            <Languages size={12} />
                          </button>
                          {mine && (
                            <button type="button" onClick={() => deleteMessage(msg.id)} title="Delete">
                              <Trash2 size={12} />
                            </button>
                          )}
                        </div>
                      }
                    />
                    {reactions.length > 0 && (
                      <div className="mt-1 flex gap-1">
                        {reactions.map(([emoji, users]) => (
                          <span key={emoji} className="rounded-full bg-slate-900/90 px-2 py-0.5 text-[11px] text-white">
                            {emoji} {users.length}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>
                );
              })}
            </div>

            {error && <div className="bg-red-950/60 px-4 py-1.5 text-xs text-red-300">{error}</div>}
            {replyTo && (
              <div className="flex items-center justify-between border-t border-slate-800 bg-slate-900 px-4 py-1.5 text-xs text-slate-300">
                <span className="truncate">Replying to: {replyTo.content}</span>
                <button type="button" onClick={() => setReplyTo(null)} className="text-slate-400 hover:text-white">
                  Cancel
                </button>
              </div>
            )}

            {mentionSuggestions.length > 0 && (
              <div className="flex flex-wrap gap-1.5 border-t border-slate-800 bg-slate-900 px-4 py-1.5">
                {mentionSuggestions.map((m) => (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => setDraft((d) => d.replace(/@[a-z0-9_]*$/i, `@${m.username} `))}
                    className="rounded-lg bg-slate-800 px-2 py-1 text-xs text-blue-300 hover:bg-slate-700"
                  >
                    @{m.username} ({m.display_name})
                  </button>
                ))}
              </div>
            )}

            <form onSubmit={sendMessage} className="flex items-center gap-2 border-t border-slate-800 bg-slate-950 p-3">
              <label
                title="Attach Photo or Video"
                className="flex cursor-pointer items-center justify-center rounded-xl border border-slate-800 bg-slate-900 p-2 text-slate-300 hover:text-white"
              >
                <Paperclip size={16} />
                <input
                  type="file"
                  accept="image/*,video/*,audio/*"
                  className="hidden"
                  onChange={(e) => uploadMediaAndSend(e.target.files?.[0])}
                />
              </label>
              <button
                type="button"
                onClick={toggleVoiceNote}
                title={recording ? 'Stop recording' : 'Record voice note'}
                className={`rounded-xl border p-2 ${
                  recording
                    ? 'border-red-500 bg-red-600 text-white animate-pulse'
                    : 'border-slate-800 bg-slate-900 text-slate-300 hover:text-white'
                }`}
              >
                {recording ? <Square size={16} /> : <Mic size={16} />}
              </button>
              <input
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder={selectedChat.type === 'group' ? 'Type a message or @mention...' : 'Type a message...'}
                className="flex-1 rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white outline-none focus:border-blue-500"
              />
              <button
                type="submit"
                disabled={sending || !draft.trim()}
                className="flex items-center gap-1.5 rounded-xl bg-blue-600 px-4 py-2 text-sm font-semibold text-white hover:bg-blue-500 disabled:opacity-50"
              >
                <Send size={15} /> Send
              </button>
            </form>
          </>
        ) : (
          <div className="flex flex-1 flex-col items-center justify-center p-8 text-center text-slate-400">
            <MessageSquarePlus size={36} className="mb-3 text-blue-400" />
            <h3 className="text-base font-bold text-white">Select or Start a Conversation</h3>
            <p className="mt-1 max-w-sm text-xs">
              Direct messaging requires a mutual follow. Open Find Friends to connect, create a Group, or view Official Chat.
            </p>
          </div>
        )}
      </div>

      {selectedChat && (
        <GroupInfoDrawer
          convId={selectedChat.id}
          myUserId={myUserId}
          open={showInfoDrawer}
          onClose={() => setShowInfoDrawer(false)}
          onUpdated={() => {
            loadChats();
            loadMessages(selectedChat.id);
          }}
          onLeftChat={() => {
            setSelectedId(null);
            loadChats();
          }}
        />
      )}

      {showNewGroup && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
          <form onSubmit={createGroupChat} className="w-full max-w-md space-y-3 rounded-2xl border border-slate-800 bg-slate-950 p-5">
            <div className="flex items-center justify-between">
              <h3 className="text-base font-bold text-white">Create Group Chat</h3>
              <button type="button" onClick={() => setShowNewGroup(false)} className="text-slate-400 hover:text-white">
                <X size={18} />
              </button>
            </div>
            <input
              required
              value={groupName}
              onChange={(e) => setGroupName(e.target.value)}
              placeholder="Group name..."
              className="w-full rounded-xl border border-slate-800 bg-slate-900 px-3.5 py-2 text-sm text-white"
            />
            <div className="max-h-48 space-y-1.5 overflow-y-auto">
              <div className="text-xs font-semibold text-slate-400">Select Mutual Friends ({selectedMemberIds.length})</div>
              {mutualFriends.length === 0 ? (
                <p className="text-xs text-slate-500">No mutual friends found yet.</p>
              ) : (
                mutualFriends.map((f) => {
                  const picked = selectedMemberIds.includes(f.id);
                  return (
                    <label key={f.id} className="flex items-center justify-between rounded-xl border border-slate-800 bg-slate-900 px-3 py-2 text-xs">
                      <span>{f.display_name} (@{f.username})</span>
                      <input
                        type="checkbox"
                        checked={picked}
                        onChange={(e) =>
                          setSelectedMemberIds((prev) =>
                            e.target.checked ? [...prev, f.id] : prev.filter((id) => id !== f.id)
                          )
                        }
                      />
                    </label>
                  );
                })
              )}
            </div>
            <button type="submit" className="w-full rounded-xl bg-blue-600 py-2.5 text-xs font-semibold text-white">
              Create Group
            </button>
          </form>
        </div>
      )}
    </div>
  );
}
