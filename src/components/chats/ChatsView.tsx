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
  X,
  ArrowLeft,
  UserPlus,
  MoreVertical,
  BellOff,
  Eraser,
  Ban,
  CheckSquare,
  Forward,
  Smile,
  Flag,
  Search
} from 'lucide-react';
import { collection, limit, onSnapshot, orderBy, query } from 'firebase/firestore';
import { apiRequest } from '../../lib/api';
import { firebaseAuth, firestoreDb } from '../../lib/firebase';
import { playMessageSound, showBrowserNotification } from '../../lib/soundAlerts';
import type { ChatMessage, ChatSummary, OfficialMessage, Profile } from '../../lib/types';
import { CHAT_THEMES, CHAT_THEME_GROUPS, getChatThemePatternSpec } from '../../lib/chatThemes';
import { getLanguageEntry, getSavedLanguageCode } from '../../lib/i18n';
import { StyledBubble } from './StyledBubble';
import { GroupInfoDrawer } from './GroupInfoDrawer';
import { UserAvatar, VerifiedBadge } from '../common/UiPrimitives';

const QUICK_EMOJIS = ['👍', '❤️', '😂', '😮', '😢', '🙏', '🔥', '🎉'];
const QUICK_STICKERS = ['👋 Hello!', '🙏 Thank you!', '✅ Done!', '🎉 Congrats!', '📞 Call me?', '😊 Sounds good!'];
const DISAPPEARING_OPTIONS = [
  { label: 'Off', seconds: 0 },
  { label: '5 min', seconds: 300 },
  { label: '1 hour', seconds: 3600 },
  { label: '24 hours', seconds: 86400 },
  { label: '7 days', seconds: 604800 }
];

function loadPinnedIds(): string[] {
  try {
    const raw = localStorage.getItem('lc_pinned_chats');
    return raw ? JSON.parse(raw) : [];
  } catch {
    return [];
  }
}

export function ChatsView({
  myUserId,
  darkMode,
  onOpenOfficialTab,
  onStartCall,
  onFindFriends,
  onOpenAddFriends,
  onActiveChatChange,
  onUnreadTotalChange,
  onNotify
}: {
  myUserId: string;
  darkMode: boolean;
  onOpenOfficialTab: () => void;
  onStartCall: (userId: string, type: 'audio' | 'video') => void;
  onFindFriends: () => void;
  onOpenAddFriends?: () => void;
  onActiveChatChange?: (active: boolean) => void;
  onUnreadTotalChange?: (total: number) => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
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

  // New redesign states
  const [searchFilter, setSearchFilter] = useState('');
  const [showSearchBar, setShowSearchBar] = useState(false);
  const [pinnedChatIds, setPinnedChatIds] = useState<string[]>(() => loadPinnedIds());
  const [rowMenuId, setRowMenuId] = useState<string | null>(null);
  const [selectMode, setSelectMode] = useState(false);
  const [selectedBulkIds, setSelectedBulkIds] = useState<string[]>([]);
  const [showTimerMenu, setShowTimerMenu] = useState(false);
  const [showEmojiPicker, setShowEmojiPicker] = useState(false);
  const [forwardMsg, setForwardMsg] = useState<ChatMessage | null>(null);
  const [reportMsg, setReportMsg] = useState<ChatMessage | null>(null);
  const [reportReason, setReportReason] = useState('Harassment');

  const mediaRecorderRef = useRef<MediaRecorder | null>(null);
  const audioChunksRef = useRef<Blob[]>([]);
  const seenMsgIdsRef = useRef<Set<string>>(new Set());
  const initialMsgLoadRef = useRef<string | null>(null);
  const bottomRef = useRef<HTMLDivElement | null>(null);

  const selectedChat = chats.find((c) => c.id === selectedId) || null;
  const activeTheme = CHAT_THEMES.find((t) => t.id === (selectedChat?.themeId || 'default')) || CHAT_THEMES[0];
  const themePalette = darkMode || activeTheme.forcesDarkFeed ? activeTheme.dark : activeTheme.light;
  const patternSpec = getChatThemePatternSpec(
    activeTheme.pattern,
    themePalette.patternColor,
    themePalette.patternOpacity,
    themePalette.patternAccent
  );

  useEffect(() => {
    onActiveChatChange?.(Boolean(selectedChat));
  }, [Boolean(selectedChat)]);

  useEffect(() => {
    bottomRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages.length, selectedId]);

  const loadChats = async () => {
    try {
      const [chatRes, offRes] = await Promise.all([
        apiRequest<{ chats: ChatSummary[] }>('/api/chats'),
        apiRequest<{ messages: OfficialMessage[]; unreadCount: number }>('/api/official-chat')
      ]);
      const list = chatRes.chats || [];
      setChats(list);
      const offCount = offRes.unreadCount || 0;
      setOfficialUnread(offCount);
      const totalUnread = list.reduce((sum, c) => sum + Number(c.unreadCount || 0), 0) + offCount;
      onUnreadTotalChange?.(totalUnread);
      const msgs = offRes.messages || [];
      setLatestOfficial(msgs.length ? msgs[msgs.length - 1] : null);
    } catch {}
  };

  const applyMessagesWithAlerts = (convId: string, nextList: ChatMessage[]) => {
    const isInitial = initialMsgLoadRef.current !== convId;
    let newlyArrivedFromOther: ChatMessage | null = null;
    for (const m of nextList) {
      if (!seenMsgIdsRef.current.has(m.id)) {
        seenMsgIdsRef.current.add(m.id);
        if (!isInitial && m.senderId && m.senderId !== myUserId) {
          newlyArrivedFromOther = m;
        }
      }
    }
    initialMsgLoadRef.current = convId;
    setMessages(nextList);
    if (newlyArrivedFromOther) {
      playMessageSound();
      showBrowserNotification(
        newlyArrivedFromOther.senderDisplayName || 'New Message',
        newlyArrivedFromOther.content || 'Sent an attachment',
        `chat-${convId}`
      );
    }
  };

  const loadMessages = async (convId: string) => {
    try {
      const res = await apiRequest<{ messages: ChatMessage[] }>(`/api/chats/${convId}/messages`);
      applyMessagesWithAlerts(convId, res.messages || []);
      await apiRequest(`/api/chats/${convId}/read`, { method: 'POST' });
    } catch {}
  };

  useEffect(() => {
    loadChats();
    let timer = setInterval(loadChats, 10000);
    let unsubInbox: (() => void) | undefined;
    const fbUid = firebaseAuth.currentUser?.uid;
    if (fbUid && fbUid === myUserId) {
      try {
        const q = query(collection(firestoreDb, 'users', fbUid, 'inbox'), limit(50));
        unsubInbox = onSnapshot(
          q,
          (snap) => {
            if (!snap.empty) loadChats();
          },
          () => {
            clearInterval(timer);
            timer = setInterval(loadChats, 6000);
          }
        );
      } catch {}
    }
    return () => {
      clearInterval(timer);
      if (unsubInbox) unsubInbox();
    };
  }, [myUserId]);

  useEffect(() => {
    if (!selectedId) return;
    loadMessages(selectedId);
    let timer = setInterval(() => loadMessages(selectedId), 10000);
    let unsubMsgs: (() => void) | undefined;
    const fbUid = firebaseAuth.currentUser?.uid;
    if (fbUid && fbUid === myUserId) {
      try {
        const q = query(
          collection(firestoreDb, 'conversations', selectedId, 'messages'),
          orderBy('createdAt', 'desc'),
          limit(60)
        );
        unsubMsgs = onSnapshot(
          q,
          (snap) => {
            if (!snap.empty) {
              const fbMsgs: ChatMessage[] = snap.docs
                .map((d) => {
                  const data = d.data() as Record<string, any>;
                  const created =
                    typeof data.createdAt?.toDate === 'function'
                      ? data.createdAt.toDate().toISOString()
                      : String(data.createdAt || new Date().toISOString());
                  return {
                    id: d.id,
                    conversationId: selectedId,
                    senderId: String(data.senderId || data.sender_id || ''),
                    senderDisplayName: String(data.senderDisplayName || data.senderName || data.sender_name || ''),
                    senderUsername: String(data.senderUsername || data.sender_username || ''),
                    senderAvatarUrl: data.senderAvatarUrl || data.sender_avatar_url || null,
                    senderBubbleStyle: String(data.senderBubbleStyle || 'classic'),
                    content: String(data.text || data.content || ''),
                    replyToMessageId: data.replyToMessageId || data.reply_to_message_id || null,
                    reactions: data.reactions || {},
                    mentions: Array.isArray(data.mentions) ? data.mentions : [],
                    mediaUrl: data.mediaUrl || data.media_url || null,
                    mediaType: data.mediaType || data.media_type || null,
                    expiresAt: data.expiresAt || null,
                    createdAt: created
                  };
                })
                .reverse();
              setMessages((prev) => {
                const map = new Map<string, ChatMessage>();
                for (const m of prev) map.set(m.id, m);
                for (const m of fbMsgs) map.set(m.id, { ...map.get(m.id), ...m });
                const merged = Array.from(map.values()).sort(
                  (a, b) => new Date(a.createdAt).getTime() - new Date(b.createdAt).getTime()
                );
                const isInitial = initialMsgLoadRef.current !== selectedId;
                let arrived: ChatMessage | null = null;
                for (const m of merged) {
                  if (!seenMsgIdsRef.current.has(m.id)) {
                    seenMsgIdsRef.current.add(m.id);
                    if (!isInitial && m.senderId && m.senderId !== myUserId) arrived = m;
                  }
                }
                initialMsgLoadRef.current = selectedId;
                if (arrived) {
                  playMessageSound();
                  showBrowserNotification(arrived.senderDisplayName || 'New Message', arrived.content || 'Sent an attachment', `chat-${selectedId}`);
                }
                return merged;
              });
            }
          },
          () => {
            clearInterval(timer);
            timer = setInterval(() => loadMessages(selectedId), 4500);
          }
        );
      } catch {}
    }
    return () => {
      clearInterval(timer);
      if (unsubMsgs) unsubMsgs();
    };
  }, [selectedId, myUserId]);

  const togglePinChat = (chatId: string) => {
    setPinnedChatIds((prev) => {
      const next = prev.includes(chatId) ? prev.filter((id) => id !== chatId) : [chatId, ...prev];
      try {
        localStorage.setItem('lc_pinned_chats', JSON.stringify(next));
      } catch {}
      return next;
    });
    setRowMenuId(null);
  };

  const muteChat = async (chatId: string) => {
    await apiRequest(`/api/chats/${chatId}`, { method: 'PATCH', body: { isMutedAlways: true } }).catch(() => {});
    setRowMenuId(null);
    onNotify?.('Chat muted', 'info');
  };

  const clearChat = async (chatId: string) => {
    await apiRequest(`/api/chats/${chatId}/clear`, { method: 'POST' }).catch(() => {});
    if (selectedId === chatId) setMessages([]);
    setRowMenuId(null);
    loadChats();
    onNotify?.('Chat cleared', 'info');
  };

  const blockPeer = async (peerId?: string | null) => {
    if (!peerId) return;
    await apiRequest(`/api/blocks/${peerId}`, { method: 'POST' }).catch(() => {});
    setRowMenuId(null);
    setSelectedId(null);
    loadChats();
    onNotify?.('User blocked', 'info');
  };

  const bulkClearSelected = async () => {
    await Promise.all(selectedBulkIds.map((id) => apiRequest(`/api/chats/${id}/clear`, { method: 'POST' }).catch(() => {})));
    setSelectedBulkIds([]);
    setSelectMode(false);
    loadChats();
    onNotify?.('Selected chats cleared', 'success');
  };

  const setDisappearingTimer = async (seconds: number) => {
    if (!selectedId) return;
    await apiRequest(`/api/chats/${selectedId}`, { method: 'PATCH', body: { disappearingSeconds: seconds } });
    setChats((prev) => prev.map((c) => (c.id === selectedId ? { ...c, disappearingSeconds: seconds } : c)));
    setShowTimerMenu(false);
    onNotify?.(seconds === 0 ? 'Disappearing messages off' : 'Disappearing timer updated', 'success');
  };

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

  const sendPayload = async (body: { content: string; mediaUrl?: string; mediaType?: string }, targetConvId?: string) => {
    const convId = targetConvId || selectedId;
    if (!convId || sending) return;
    setError('');
    setSending(true);
    try {
      const mentions = Array.from(body.content.matchAll(/@([a-zA-Z0-9_]{2,32})/g)).map((m) => m[1]);
      const res = await apiRequest<{ message: ChatMessage }>(`/api/chats/${convId}/messages`, {
        method: 'POST',
        body: {
          content: body.content,
          mediaUrl: body.mediaUrl || null,
          mediaType: body.mediaType || null,
          mentions,
          replyToMessageId: !targetConvId ? replyTo?.id || null : null
        }
      });
      if (!targetConvId) {
        setMessages((prev) => [...prev, res.message]);
        setDraft('');
        setReplyTo(null);
      }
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
    setError('');
    try {
      const isVideo = file.type.startsWith('video/');
      const isAudio = file.type.startsWith('audio/');
      const category = isVideo ? 'chat_video' : isAudio ? 'chat_voice_note' : 'chat_photo';
      const mediaType = isVideo ? 'video' : isAudio ? 'audio' : 'image';
      const { uploadMediaFile } = await import('../../lib/mediaUpload');
      const up = await uploadMediaFile({ file, fileName: file.name, category });
      await sendPayload({ content: draft.trim(), mediaUrl: up.url, mediaType });
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Media upload failed');
    }
  };

  const toggleVoiceNote = async () => {
    if (recording && mediaRecorderRef.current) {
      mediaRecorderRef.current.stop();
      setRecording(false);
      return;
    }
    setError('');
    try {
      const stream = await navigator.mediaDevices.getUserMedia({ audio: true });
      const recorder = new MediaRecorder(stream);
      audioChunksRef.current = [];
      recorder.ondataavailable = (ev) => {
        if (ev.data.size > 0) audioChunksRef.current.push(ev.data);
      };
      recorder.onstop = async () => {
        stream.getTracks().forEach((t) => t.stop());
        const blob = new Blob(audioChunksRef.current, { type: recorder.mimeType || 'audio/webm' });
        try {
          const { uploadMediaFile } = await import('../../lib/mediaUpload');
          const up = await uploadMediaFile({ file: blob, fileName: 'voice-note.webm', category: 'chat_voice_note' });
          await sendPayload({ content: 'Voice note', mediaUrl: up.url, mediaType: 'audio' });
        } catch (err) {
          setError(err instanceof Error ? err.message : 'Voice note upload failed');
        }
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
      setError(err instanceof Error ? err.message : 'Translation unavailable');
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

  const filteredChats = chats
    .filter((c) => {
      if (!searchFilter.trim()) return true;
      const needle = searchFilter.toLowerCase();
      return (
        (c.name || '').toLowerCase().includes(needle) ||
        (c.otherMember?.display_name || '').toLowerCase().includes(needle) ||
        (c.otherMember?.username || '').toLowerCase().includes(needle)
      );
    })
    .sort((a, b) => {
      const ap = pinnedChatIds.includes(a.id) ? 1 : 0;
      const bp = pinnedChatIds.includes(b.id) ? 1 : 0;
      if (ap !== bp) return bp - ap;
      return new Date(b.updatedAt || 0).getTime() - new Date(a.updatedAt || 0).getTime();
    });

  const mentionSuggestions =
    selectedChat?.type === 'group' && /@[a-z0-9_]*$/i.test(draft)
      ? (selectedChat.members || []).filter((m) => {
          const needle = (draft.split('@').pop() || '').toLowerCase();
          return m.id !== myUserId && (m.username.toLowerCase().includes(needle) || m.display_name.toLowerCase().includes(needle));
        })
      : [];

  return (
    <div
      className={`grid overflow-hidden rounded-none border-0 bg-white dark:bg-neutral-900 md:h-[calc(100vh-2.5rem)] md:grid-cols-[330px_1fr] md:rounded-3xl md:border md:border-neutral-200 md:shadow-sm dark:md:border-neutral-800 ${
        selectedChat ? 'h-[100dvh]' : 'min-h-[calc(100dvh-8.5rem)]'
      }`}
    >
      {/* Left Conversation List */}
      <div className={`flex-col border-neutral-200 bg-white dark:border-neutral-800 dark:bg-neutral-900 md:flex md:border-r ${selectedChat ? 'hidden' : 'flex'}`}>
        <div className="flex items-center justify-between gap-2 border-b border-neutral-200 px-4 py-3.5 dark:border-neutral-800">
          <h1 className="text-lg font-bold text-neutral-900 dark:text-white">Messages</h1>
          <div className="flex items-center gap-1">
            <button
              type="button"
              onClick={() => onOpenAddFriends?.()}
              title="Add Friends"
              className="flex items-center gap-1 rounded-xl bg-blue-50 px-2.5 py-1.5 text-xs font-bold text-blue-600 hover:bg-blue-100 dark:bg-blue-950/60 dark:text-blue-400"
            >
              <UserPlus size={14} /> <span className="hidden sm:inline">Add Friends</span>
            </button>
            <button
              type="button"
              onClick={() => setShowSearchBar((v) => !v)}
              title="Search chats"
              aria-label="Search chats"
              className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
            >
              <Search size={16} />
            </button>
            <button
              type="button"
              onClick={openGroupCreator}
              title="New Group"
              aria-label="New Group"
              className="flex h-8 w-8 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
            >
              <Users size={16} />
            </button>
            <button
              type="button"
              onClick={() => {
                setSelectMode((v) => !v);
                setSelectedBulkIds([]);
              }}
              title="Multi-select"
              aria-label="Multi-select chats"
              className={`flex h-8 w-8 items-center justify-center rounded-xl ${
                selectMode ? 'bg-blue-600 text-white' : 'text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800'
              }`}
            >
              <CheckSquare size={16} />
            </button>
          </div>
        </div>

        {showSearchBar && (
          <div className="flex items-center gap-2 border-b border-neutral-200 px-3 py-2 dark:border-neutral-800">
            <input
              value={searchFilter}
              onChange={(e) => setSearchFilter(e.target.value)}
              placeholder="Filter conversations..."
              className="flex-1 rounded-xl border border-neutral-200 bg-neutral-50 px-3 py-1.5 text-xs text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
            <button
              type="button"
              onClick={onFindFriends}
              className="flex items-center gap-1 rounded-xl bg-blue-600 px-2.5 py-1.5 text-xs font-bold text-white"
            >
              <MessageSquarePlus size={13} /> New
            </button>
          </div>
        )}

        {selectMode && selectedBulkIds.length > 0 && (
          <div className="flex items-center justify-between border-b border-neutral-200 bg-blue-50 px-4 py-2 text-xs dark:border-neutral-800 dark:bg-blue-950/40">
            <span className="font-semibold text-blue-700 dark:text-blue-300">{selectedBulkIds.length} selected</span>
            <button
              type="button"
              onClick={bulkClearSelected}
              className="flex items-center gap-1 rounded-xl bg-red-600 px-3 py-1 text-xs font-bold text-white"
            >
              <Trash2 size={12} /> Clear Selected
            </button>
          </div>
        )}

        <div className="lc-scroll flex-1 divide-y divide-neutral-100 overflow-y-auto dark:divide-neutral-800/70">
          {/* Pinned Official Chat */}
          <button
            type="button"
            onClick={onOpenOfficialTab}
            className="flex w-full items-center gap-3 bg-blue-50/60 px-4 py-3 text-left transition hover:bg-blue-50 dark:bg-blue-950/25 dark:hover:bg-blue-950/40"
          >
            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-full bg-blue-600 text-white shadow-md shadow-blue-500/20">
              <Megaphone size={18} />
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-1">
                <span className="truncate text-sm font-bold text-neutral-900 dark:text-white">LiveConnect Official</span>
                <VerifiedBadge size={14} />
                <Pin size={11} className="ml-1 text-blue-600 dark:text-blue-400" />
              </div>
              <p className="truncate text-xs text-neutral-500 dark:text-neutral-400">
                {latestOfficial ? latestOfficial.text || 'Official broadcast' : 'Read-only official broadcasts'}
              </p>
            </div>
            {officialUnread > 0 && (
              <span className="flex h-5 min-w-5 items-center justify-center rounded-full bg-red-500 px-1.5 text-[10px] font-bold text-white">
                {officialUnread}
              </span>
            )}
          </button>

          {filteredChats.length === 0 ? (
            <div className="p-8 text-center">
              <p className="text-sm font-semibold text-neutral-700 dark:text-neutral-300">No conversations yet</p>
              <p className="mt-1 text-xs text-neutral-500 dark:text-neutral-400">
                Tap Add Friends or New Chat to start messaging.
              </p>
              <button
                type="button"
                onClick={onFindFriends}
                className="mt-4 inline-flex items-center gap-1.5 rounded-2xl bg-blue-600 px-4 py-2 text-xs font-bold text-white shadow-md shadow-blue-500/20"
              >
                <MessageSquarePlus size={14} /> Start a Chat
              </button>
            </div>
          ) : (
            filteredChats.map((chat) => {
              const online = Boolean(chat.otherMember?.is_online);
              const active = chat.id === selectedId;
              const isPinned = pinnedChatIds.includes(chat.id);
              const title = chat.type === 'group' ? chat.name : chat.otherMember?.display_name || chat.name;
              const avatar = chat.type === 'group' ? chat.avatarUrl : chat.otherMember?.avatar_url;
              const checked = selectedBulkIds.includes(chat.id);

              return (
                <div
                  key={chat.id}
                  className={`relative flex items-center gap-2 px-3 py-2.5 transition ${
                    active ? 'bg-blue-50 dark:bg-blue-950/30' : 'hover:bg-neutral-50 dark:hover:bg-neutral-800/40'
                  }`}
                >
                  {selectMode && (
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() =>
                        setSelectedBulkIds((prev) =>
                          prev.includes(chat.id) ? prev.filter((id) => id !== chat.id) : [...prev, chat.id]
                        )
                      }
                      className="h-4 w-4 accent-blue-600"
                    />
                  )}
                  <button
                    type="button"
                    onClick={() => setSelectedId(chat.id)}
                    className="flex min-w-0 flex-1 items-center gap-3 text-left"
                  >
                    <UserAvatar src={avatar} name={title} size="md" online={chat.type === 'direct' && online} />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-center gap-1">
                        <span className="truncate text-sm font-bold text-neutral-900 dark:text-white">{title}</span>
                        {Boolean(chat.otherMember?.is_verified) && <VerifiedBadge size={13} />}
                        {isPinned && <Pin size={11} className="text-blue-600 dark:text-blue-400" />}
                      </div>
                      <p className="truncate text-xs text-neutral-500 dark:text-neutral-400">
                        {chat.lastMessage?.content || 'Tap to start chatting'}
                      </p>
                    </div>
                  </button>

                  <div className="flex shrink-0 flex-col items-end gap-1">
                    {chat.unreadCount > 0 && (
                      <span className="flex h-5 min-w-5 items-center justify-center rounded-full bg-red-500 px-1.5 text-[10px] font-bold text-white">
                        {chat.unreadCount}
                      </span>
                    )}
                    <button
                      type="button"
                      onClick={() => setRowMenuId(rowMenuId === chat.id ? null : chat.id)}
                      aria-label="Chat options"
                      className="rounded-lg p-1 text-neutral-400 hover:bg-neutral-200/70 hover:text-neutral-700 dark:hover:bg-neutral-700"
                    >
                      <MoreVertical size={14} />
                    </button>
                  </div>

                  {rowMenuId === chat.id && (
                    <div className="absolute right-3 top-12 z-30 w-40 overflow-hidden rounded-2xl border border-neutral-200 bg-white py-1 text-xs shadow-xl dark:border-neutral-700 dark:bg-neutral-900">
                      <button
                        type="button"
                        onClick={() => togglePinChat(chat.id)}
                        className="flex w-full items-center gap-2 px-3 py-2 text-left text-neutral-700 hover:bg-neutral-100 dark:text-neutral-200 dark:hover:bg-neutral-800"
                      >
                        <Pin size={13} /> {isPinned ? 'Unpin' : 'Pin Chat'}
                      </button>
                      <button
                        type="button"
                        onClick={() => muteChat(chat.id)}
                        className="flex w-full items-center gap-2 px-3 py-2 text-left text-neutral-700 hover:bg-neutral-100 dark:text-neutral-200 dark:hover:bg-neutral-800"
                      >
                        <BellOff size={13} /> Mute
                      </button>
                      <button
                        type="button"
                        onClick={() => clearChat(chat.id)}
                        className="flex w-full items-center gap-2 px-3 py-2 text-left text-neutral-700 hover:bg-neutral-100 dark:text-neutral-200 dark:hover:bg-neutral-800"
                      >
                        <Eraser size={13} /> Clear Messages
                      </button>
                      {chat.type === 'direct' && chat.otherMember?.id && (
                        <button
                          type="button"
                          onClick={() => blockPeer(chat.otherMember?.id)}
                          className="flex w-full items-center gap-2 px-3 py-2 text-left text-red-600 hover:bg-red-50 dark:text-red-400 dark:hover:bg-red-950/40"
                        >
                          <Ban size={13} /> Block User
                        </button>
                      )}
                    </div>
                  )}
                </div>
              );
            })
          )}
        </div>
      </div>

      {/* Right Conversation View */}
      <div className={`relative flex-col ${selectedChat ? 'flex' : 'hidden md:flex'} h-full overflow-hidden`}>
        {selectedChat ? (
          <>
            {/* Chat Header */}
            <div className="flex items-center justify-between gap-2 border-b border-neutral-200 bg-white px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-900">
              <div className="flex min-w-0 items-center gap-2.5">
                <button
                  type="button"
                  onClick={() => setSelectedId(null)}
                  aria-label="Back to chats"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800 md:hidden"
                >
                  <ArrowLeft size={18} />
                </button>
                <UserAvatar
                  src={selectedChat.type === 'group' ? selectedChat.avatarUrl : selectedChat.otherMember?.avatar_url}
                  name={selectedChat.type === 'group' ? selectedChat.name : selectedChat.otherMember?.display_name || selectedChat.name}
                  size="sm"
                  online={selectedChat.type === 'direct' && Boolean(selectedChat.otherMember?.is_online)}
                />
                <div className="min-w-0">
                  <div className="flex items-center gap-1 truncate text-sm font-bold text-neutral-900 dark:text-white">
                    <span className="truncate">
                      {selectedChat.type === 'group' ? selectedChat.name : selectedChat.otherMember?.display_name || selectedChat.name}
                    </span>
                    {Boolean(selectedChat.otherMember?.is_verified) && <VerifiedBadge size={13} />}
                  </div>
                  <div className="truncate text-[11px] text-neutral-500 dark:text-neutral-400">
                    {selectedChat.type === 'group'
                      ? `${selectedChat.members?.length || 0} members`
                      : selectedChat.otherMember?.is_online
                        ? 'Online now'
                        : 'Offline'}
                    {selectedChat.disappearingSeconds ? ` · Disappearing (${Math.round(selectedChat.disappearingSeconds / 60)}m)` : ''}
                  </div>
                </div>
              </div>

              <div className="flex shrink-0 items-center gap-1">
                {selectedChat.type === 'direct' && selectedChat.otherMember?.id && (
                  <>
                    <button
                      type="button"
                      onClick={() => onStartCall(selectedChat.otherMember!.id, 'audio')}
                      title="Audio call"
                      className="flex h-9 w-9 items-center justify-center rounded-xl text-blue-600 hover:bg-blue-50 dark:text-blue-400 dark:hover:bg-blue-950/50"
                    >
                      <Phone size={17} />
                    </button>
                    <button
                      type="button"
                      onClick={() => onStartCall(selectedChat.otherMember!.id, 'video')}
                      title="Video call"
                      className="flex h-9 w-9 items-center justify-center rounded-xl text-blue-600 hover:bg-blue-50 dark:text-blue-400 dark:hover:bg-blue-950/50"
                    >
                      <Video size={17} />
                    </button>
                  </>
                )}
                <button
                  type="button"
                  onClick={() => setShowTimerMenu((v) => !v)}
                  title="Disappearing messages timer"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <Clock size={17} />
                </button>
                <button
                  type="button"
                  onClick={() => setShowThemes((v) => !v)}
                  title="Chat Theme"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <Palette size={17} />
                </button>
                <button
                  type="button"
                  onClick={() => setShowInfoDrawer(true)}
                  title="Chat Info"
                  className="flex h-9 w-9 items-center justify-center rounded-xl text-neutral-600 hover:bg-neutral-100 dark:text-neutral-300 dark:hover:bg-neutral-800"
                >
                  <Info size={17} />
                </button>
              </div>
            </div>

            {showTimerMenu && (
              <div className="flex flex-wrap items-center gap-1.5 border-b border-neutral-200 bg-neutral-50 px-4 py-2 text-xs dark:border-neutral-800 dark:bg-neutral-950">
                <span className="mr-1 font-semibold text-neutral-600 dark:text-neutral-300">Disappearing:</span>
                {DISAPPEARING_OPTIONS.map((opt) => (
                  <button
                    key={opt.seconds}
                    type="button"
                    onClick={() => setDisappearingTimer(opt.seconds)}
                    className={`rounded-lg px-2.5 py-1 font-semibold ${
                      (selectedChat.disappearingSeconds || 0) === opt.seconds
                        ? 'bg-blue-600 text-white'
                        : 'bg-white text-neutral-600 ring-1 ring-neutral-200 dark:bg-neutral-800 dark:text-neutral-300 dark:ring-neutral-700'
                    }`}
                  >
                    {opt.label}
                  </button>
                ))}
              </div>
            )}

            {showThemes && (
              <div className="border-b border-neutral-200 bg-white p-3 dark:border-neutral-800 dark:bg-neutral-900">
                <div className="mb-2 flex items-center gap-1.5 overflow-x-auto">
                  <button
                    type="button"
                    onClick={() => setThemeGroup('all')}
                    className={`rounded-lg px-2.5 py-1 text-[11px] font-semibold ${themeGroup === 'all' ? 'bg-blue-600 text-white' : 'bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300'}`}
                  >
                    All
                  </button>
                  {CHAT_THEME_GROUPS.map((g) => (
                    <button
                      key={g.id}
                      type="button"
                      onClick={() => setThemeGroup(g.id)}
                      className={`shrink-0 rounded-lg px-2.5 py-1 text-[11px] font-semibold ${themeGroup === g.id ? 'bg-blue-600 text-white' : 'bg-neutral-100 text-neutral-600 dark:bg-neutral-800 dark:text-neutral-300'}`}
                    >
                      {g.defaultLabel}
                    </button>
                  ))}
                </div>
                <div className="flex gap-2 overflow-x-auto pb-1">
                  {CHAT_THEMES.filter((t) => themeGroup === 'all' || t.group === themeGroup).map((t) => (
                    <button
                      key={t.id}
                      type="button"
                      onClick={() => applyTheme(t.id)}
                      className={`shrink-0 rounded-xl border px-3 py-1.5 text-[11px] font-semibold ${
                        selectedChat.themeId === t.id
                          ? 'border-blue-600 bg-blue-50 text-blue-700 dark:bg-blue-950/60 dark:text-blue-300'
                          : 'border-neutral-200 text-neutral-600 dark:border-neutral-700 dark:text-neutral-300'
                      }`}
                    >
                      {t.name}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {pinnedMsg && (
              <div className="flex items-center justify-between gap-2 border-b border-blue-200 bg-blue-50/90 px-4 py-2 text-xs text-blue-800 dark:border-blue-900/50 dark:bg-blue-950/40 dark:text-blue-200">
                <span className="flex items-center gap-1.5 truncate">
                  <Pin size={12} /> <strong>Pinned:</strong> {pinnedMsg.content}
                </span>
                <button type="button" onClick={() => togglePinMessage(pinnedMsg.id)} className="text-[11px] font-semibold hover:underline">
                  Unpin
                </button>
              </div>
            )}

            {/* Message Feed */}
            <div
              className="lc-scroll flex-1 space-y-3 overflow-y-auto px-4 py-4"
              style={{
                background: themePalette.feedGradient || themePalette.feedBg,
                backgroundImage: patternSpec?.image,
                backgroundSize: patternSpec?.size
              }}
            >
              {messages.map((m) => {
                const mine = m.senderId === myUserId;
                return (
                  <div key={m.id} className={`flex flex-col ${mine ? 'items-end' : 'items-start'}`}>
                    <div className="group max-w-[82%]">
                      <StyledBubble
                        bubbleStyleId={m.senderBubbleStyle || 'default'}
                        mine={mine}
                        fallbackBg={mine ? themePalette.sentBubbleBg : darkMode ? '#1e293b' : '#ffffff'}
                        content={
                          !mine && selectedChat.type === 'group' && m.senderDisplayName
                            ? `${m.senderDisplayName}: ${m.content}`
                            : m.content
                        }
                        mediaUrl={m.mediaUrl}
                        mediaType={m.mediaType}
                        translatedText={translatedMap[m.id] || null}
                        footer={
                          <span className="text-[10px] opacity-65">
                            {new Date(m.createdAt).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })}
                          </span>
                        }
                      />

                      {Object.keys(m.reactions || {}).length > 0 && (
                        <div className={`mt-1 flex flex-wrap gap-1 ${mine ? 'justify-end' : 'justify-start'}`}>
                          {Object.entries(m.reactions).map(([em, users]) => (
                            <button
                              key={em}
                              type="button"
                              onClick={() => reactToMessage(m.id, em)}
                              className="rounded-full border border-neutral-200 bg-white px-2 py-0.5 text-[11px] shadow-sm dark:border-neutral-700 dark:bg-neutral-800"
                            >
                              {em} {users.length}
                            </button>
                          ))}
                        </div>
                      )}

                      <div className={`mt-1 hidden items-center gap-1 group-hover:flex ${mine ? 'justify-end' : 'justify-start'}`}>
                        {['👍', '❤️', '😂'].map((em) => (
                          <button
                            key={em}
                            type="button"
                            onClick={() => reactToMessage(m.id, em)}
                            className="rounded-md bg-white/90 px-1.5 py-0.5 text-[11px] shadow dark:bg-neutral-800"
                          >
                            {em}
                          </button>
                        ))}
                        <button type="button" onClick={() => setReplyTo(m)} title="Reply" className="rounded-md bg-white/90 p-1 text-neutral-600 shadow dark:bg-neutral-800 dark:text-neutral-300">
                          <Reply size={12} />
                        </button>
                        <button type="button" onClick={() => togglePinMessage(m.id)} title="Pin" className="rounded-md bg-white/90 p-1 text-neutral-600 shadow dark:bg-neutral-800 dark:text-neutral-300">
                          <Pin size={12} />
                        </button>
                        <button type="button" onClick={() => setForwardMsg(m)} title="Forward" className="rounded-md bg-white/90 p-1 text-neutral-600 shadow dark:bg-neutral-800 dark:text-neutral-300">
                          <Forward size={12} />
                        </button>
                        {m.content && (
                          <button type="button" onClick={() => translateMessage(m)} title="Translate" className="rounded-md bg-white/90 p-1 text-blue-600 shadow dark:bg-neutral-800 dark:text-blue-400">
                            <Languages size={12} />
                          </button>
                        )}
                        {!mine && (
                          <button type="button" onClick={() => setReportMsg(m)} title="Report" className="rounded-md bg-white/90 p-1 text-amber-600 shadow dark:bg-neutral-800">
                            <Flag size={12} />
                          </button>
                        )}
                        {mine && (
                          <button type="button" onClick={() => deleteMessage(m.id)} title="Delete" className="rounded-md bg-white/90 p-1 text-red-600 shadow dark:bg-neutral-800">
                            <Trash2 size={12} />
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
              <div ref={bottomRef} />
            </div>

            {error && <div className="bg-red-50 px-4 py-1.5 text-xs text-red-600 dark:bg-red-950/60 dark:text-red-300">{error}</div>}

            {replyTo && (
              <div className="flex items-center justify-between border-t border-neutral-200 bg-neutral-50 px-4 py-2 text-xs text-neutral-600 dark:border-neutral-800 dark:bg-neutral-950 dark:text-neutral-300">
                <span className="truncate">
                  Replying to <strong>{replyTo.senderDisplayName}</strong>: {replyTo.content}
                </span>
                <button type="button" onClick={() => setReplyTo(null)} aria-label="Cancel reply">
                  <X size={14} />
                </button>
              </div>
            )}

            {mentionSuggestions.length > 0 && (
              <div className="flex gap-1.5 overflow-x-auto border-t border-neutral-200 bg-neutral-50 px-3 py-1.5 dark:border-neutral-800 dark:bg-neutral-950">
                {mentionSuggestions.map((m) => (
                  <button
                    key={m.id}
                    type="button"
                    onClick={() => setDraft((prev) => prev.replace(/@[a-z0-9_]*$/i, `@${m.username} `))}
                    className="rounded-lg bg-blue-100 px-2.5 py-1 text-xs font-semibold text-blue-700 dark:bg-blue-950 dark:text-blue-300"
                  >
                    @{m.username}
                  </button>
                ))}
              </div>
            )}

            {showEmojiPicker && (
              <div className="space-y-2 border-t border-neutral-200 bg-neutral-50 px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-950">
                <div className="flex flex-wrap gap-1.5">
                  {QUICK_EMOJIS.map((em) => (
                    <button
                      key={em}
                      type="button"
                      onClick={() => setDraft((prev) => prev + em)}
                      className="rounded-xl bg-white px-2.5 py-1 text-base shadow-sm hover:scale-105 dark:bg-neutral-800"
                    >
                      {em}
                    </button>
                  ))}
                </div>
                <div className="flex flex-wrap gap-1.5">
                  {QUICK_STICKERS.map((st) => (
                    <button
                      key={st}
                      type="button"
                      onClick={() => {
                        setShowEmojiPicker(false);
                        void sendPayload({ content: st });
                      }}
                      className="rounded-xl border border-neutral-200 bg-white px-2.5 py-1 text-xs font-semibold text-neutral-700 hover:border-blue-400 dark:border-neutral-700 dark:bg-neutral-800 dark:text-neutral-200"
                    >
                      {st}
                    </button>
                  ))}
                </div>
              </div>
            )}

            {/* Composer */}
            <form
              onSubmit={sendMessage}
              className="flex items-center gap-2 border-t border-neutral-200 bg-white px-3 py-2.5 dark:border-neutral-800 dark:bg-neutral-900"
            >
              <button
                type="button"
                onClick={() => setShowEmojiPicker((v) => !v)}
                aria-label="Emoji and stickers"
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 dark:text-neutral-400 dark:hover:bg-neutral-800"
              >
                <Smile size={18} />
              </button>
              <label className="flex h-9 w-9 shrink-0 cursor-pointer items-center justify-center rounded-xl text-neutral-500 hover:bg-neutral-100 dark:text-neutral-400 dark:hover:bg-neutral-800">
                <Paperclip size={18} />
                <input
                  type="file"
                  accept="image/*,video/*,audio/*"
                  className="hidden"
                  onChange={(e) => {
                    void uploadMediaAndSend(e.target.files?.[0]);
                    e.target.value = '';
                  }}
                />
              </label>
              <input
                value={draft}
                onChange={(e) => setDraft(e.target.value)}
                placeholder="Type a message..."
                className="min-w-0 flex-1 rounded-2xl border border-neutral-200 bg-neutral-50 px-4 py-2 text-sm text-neutral-900 focus:border-blue-500 focus:outline-none dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
              />
              <button
                type="button"
                onClick={toggleVoiceNote}
                aria-label={recording ? 'Stop recording' : 'Record voice note'}
                className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl ${
                  recording
                    ? 'animate-pulse bg-red-600 text-white'
                    : 'text-neutral-500 hover:bg-neutral-100 dark:text-neutral-400 dark:hover:bg-neutral-800'
                }`}
              >
                {recording ? <Square size={15} /> : <Mic size={18} />}
              </button>
              <button
                type="submit"
                disabled={sending || !draft.trim()}
                aria-label="Send message"
                className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl bg-blue-600 text-white shadow-md shadow-blue-500/20 hover:bg-blue-500 disabled:opacity-50"
              >
                <Send size={16} />
              </button>
            </form>

            <GroupInfoDrawer
              convId={selectedChat.id}
              myUserId={myUserId}
              open={showInfoDrawer}
              onClose={() => setShowInfoDrawer(false)}
              onUpdated={loadChats}
              onLeftChat={() => {
                setShowInfoDrawer(false);
                setSelectedId(null);
                loadChats();
              }}
            />
          </>
        ) : (
          <div className="flex flex-1 flex-col items-center justify-center bg-neutral-50/50 p-8 text-center dark:bg-neutral-950">
            <div className="flex h-16 w-16 items-center justify-center rounded-3xl bg-blue-100 text-blue-600 dark:bg-blue-950/60 dark:text-blue-400">
              <MessageSquarePlus size={30} />
            </div>
            <h3 className="mt-4 text-lg font-bold text-neutral-900 dark:text-white">Select a Conversation</h3>
            <p className="mt-1 max-w-xs text-xs text-neutral-500 dark:text-neutral-400">
              Choose a direct message, group chat, or LiveConnect Official broadcasts to start reading and messaging.
            </p>
          </div>
        )}
      </div>

      {/* Create Group Modal */}
      {showNewGroup && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form onSubmit={createGroupChat} className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-base font-bold text-neutral-900 dark:text-white">New Group Chat</h3>
            <input
              required
              value={groupName}
              onChange={(e) => setGroupName(e.target.value)}
              placeholder="Group name..."
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3.5 py-2.5 text-sm text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            />
            <div className="max-h-48 space-y-1.5 overflow-y-auto">
              {mutualFriends.map((f) => {
                const checked = selectedMemberIds.includes(f.id);
                return (
                  <label key={f.id} className="flex cursor-pointer items-center gap-2.5 rounded-xl bg-neutral-50 p-2 text-xs dark:bg-neutral-950">
                    <input
                      type="checkbox"
                      checked={checked}
                      onChange={() =>
                        setSelectedMemberIds((prev) => (checked ? prev.filter((id) => id !== f.id) : [...prev, f.id]))
                      }
                      className="accent-blue-600"
                    />
                    <span className="font-semibold text-neutral-900 dark:text-white">{f.display_name}</span>
                    <span className="text-neutral-500">@{f.username}</span>
                  </label>
                );
              })}
            </div>
            <div className="flex gap-2">
              <button type="button" onClick={() => setShowNewGroup(false)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">
                Cancel
              </button>
              <button type="submit" className="flex-1 rounded-2xl bg-blue-600 py-2 text-xs font-bold text-white">
                Create Group
              </button>
            </div>
          </form>
        </div>
      )}

      {/* Forward Message Modal */}
      {forwardMsg && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <div className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900">
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Forward Message To</h3>
            <div className="max-h-60 space-y-1.5 overflow-y-auto">
              {chats.map((c) => (
                <button
                  key={c.id}
                  type="button"
                  onClick={async () => {
                    await sendPayload({ content: `Forwarded: ${forwardMsg.content}` }, c.id);
                    setForwardMsg(null);
                    onNotify?.('Message forwarded', 'success');
                  }}
                  className="flex w-full items-center gap-2.5 rounded-2xl border border-neutral-200 p-2.5 text-left text-xs font-semibold text-neutral-900 hover:bg-blue-50 dark:border-neutral-800 dark:text-white dark:hover:bg-blue-950/40"
                >
                  <UserAvatar
                    src={c.type === 'group' ? c.avatarUrl : c.otherMember?.avatar_url}
                    name={c.type === 'group' ? c.name : c.otherMember?.display_name || c.name}
                    size="xs"
                  />
                  <span className="truncate">{c.type === 'group' ? c.name : c.otherMember?.display_name || c.name}</span>
                </button>
              ))}
            </div>
            <button type="button" onClick={() => setForwardMsg(null)} className="w-full rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">
              Cancel
            </button>
          </div>
        </div>
      )}

      {/* Report Message Modal */}
      {reportMsg && (
        <div className="fixed inset-0 z-[70] flex items-center justify-center bg-black/60 p-4 backdrop-blur-sm">
          <form
            onSubmit={async (e) => {
              e.preventDefault();
              await apiRequest('/api/reports/user', {
                method: 'POST',
                body: { reportedUserId: reportMsg.senderId, reason: reportReason, description: reportMsg.content }
              });
              setReportMsg(null);
              onNotify?.('Message reported for moderation', 'success');
            }}
            className="w-full max-w-sm space-y-3 rounded-3xl border border-neutral-200 bg-white p-5 shadow-2xl dark:border-neutral-800 dark:bg-neutral-900"
          >
            <h3 className="text-sm font-bold text-neutral-900 dark:text-white">Report Message</h3>
            <select
              value={reportReason}
              onChange={(e) => setReportReason(e.target.value)}
              className="w-full rounded-2xl border border-neutral-200 bg-neutral-50 px-3 py-2.5 text-xs text-neutral-900 dark:border-neutral-700 dark:bg-neutral-950 dark:text-white"
            >
              <option value="Harassment">Harassment</option>
              <option value="Spam">Spam / Scam</option>
              <option value="Abuse">Abusive content</option>
            </select>
            <div className="flex gap-2">
              <button type="button" onClick={() => setReportMsg(null)} className="flex-1 rounded-2xl border border-neutral-200 py-2 text-xs font-semibold text-neutral-600 dark:border-neutral-700 dark:text-neutral-300">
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
