export type AdminRole = 'none' | 'super_admin' | 'moderator' | 'support';

export interface AuthUser {
  id: string;
  email: string;
  phone?: string;
  status: 'active' | 'restricted' | 'suspended' | 'disabled' | 'deactivated';
  strike_count: number;
  ban_reason?: string | null;
  rule_broken?: string | null;
  banned_until?: string | null;
  role: 'user' | 'moderator' | 'admin';
  admin_role: AdminRole;
  is_verified: boolean;
  created_at: string;
}

export interface Profile {
  id: string;
  username: string;
  display_name: string;
  avatar_url: string | null;
  bio: string | null;
  gender: string | null;
  country: string | null;
  status: string;
  is_verified: boolean;
  is_private: boolean;
  is_online: boolean;
  bubble_style: string;
  cloudinary_public_id?: string | null;
  last_seen: string;
  findFriendsEnabled?: boolean;
  useMyLocation?: boolean;
  city?: string | null;
  followersCount?: number;
  followingCount?: number;
  isFollowing?: boolean;
  followsYou?: boolean;
  isMutual?: boolean;
  requestPending?: boolean;
  blockedByMe?: boolean;
  created_at?: string;
}

export interface SelfMeta {
  email?: string;
  phoneNumber: string | null;
  age: number | null;
  cloudinaryPublicId?: string | null;
  needsProfileCompletion?: boolean;
}

export interface ChatSummary {
  id: string;
  type: 'direct' | 'group';
  name: string;
  avatarUrl: string | null;
  otherMember: {
    id: string;
    username: string;
    display_name: string;
    avatar_url: string | null;
    is_online: number | boolean;
    last_seen: string;
    is_verified: number | boolean;
  } | null;
  members?: Array<{
    id: string;
    username: string;
    display_name: string;
    avatar_url: string | null;
    is_online: number | boolean;
    role: string;
  }>;
  disappearingSeconds?: number;
  pinnedMessageId?: string | null;
  themeId: string;
  unreadCount: number;
  lastMessage: {
    id: string;
    content: string;
    senderId: string;
    createdAt: string;
  } | null;
  updatedAt: string;
}

export interface ChatMessage {
  id: string;
  conversationId: string;
  senderId: string;
  senderDisplayName: string;
  senderUsername: string;
  senderAvatarUrl: string | null;
  senderBubbleStyle: string;
  content: string;
  replyToMessageId: string | null;
  reactions: Record<string, string[]>;
  mentions?: string[];
  mediaUrl?: string | null;
  mediaType?: string | null;
  expiresAt?: string | null;
  createdAt: string;
}

export interface OfficialMessage {
  id: string;
  text: string;
  image_url: string | null;
  sender_id: string;
  sender_role: string;
  delivered_count: number;
  created_at: string;
}

export interface CallRecord {
  id: string;
  caller_id: string;
  callee_id: string;
  call_type: 'audio' | 'video';
  status: string;
  room_name: string;
  caller_display_name?: string;
  caller_username?: string;
  caller_avatar_url?: string | null;
  callee_display_name?: string;
  callee_username?: string;
  callee_avatar_url?: string | null;
  started_at: string;
  answered_at?: string | null;
  ended_at?: string | null;
  created_at: string;
}

export interface FamilySummary {
  id: string;
  name: string;
  photo_url?: string | null;
  owner_id: string;
  member_count: number;
  max_members: number;
  join_approval_required: number;
  only_admins_can_send: number;
  invite_code?: string;
  last_message_text?: string | null;
  last_message_sender_name?: string | null;
  last_message_at?: string | null;
  my_role?: string;
}

export interface NotificationItem {
  id: string;
  userId: string;
  actorId: string;
  actorDisplayName: string | null;
  actorUsername: string | null;
  actorAvatarUrl: string | null;
  type: string;
  title: string;
  message: string;
  referenceId: string | null;
  isRead: boolean;
  createdAt: string;
}

export interface SupportTicket {
  id: string;
  category: string;
  subject: string;
  message: string;
  status: string;
  created_at: string;
  updated_at: string;
  replies?: Array<{
    id: string;
    sender_role: string;
    sender_name: string;
    message: string;
    created_at: string;
  }>;
}
