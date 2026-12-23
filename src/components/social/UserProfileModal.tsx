import React from 'react';
import { ProfileModal } from '../profile/ProfileModal';
import type { Profile } from '../../lib/types';

export function UserProfileModal({
  userId,
  initialProfile,
  onClose,
  onChat,
  onCall,
  onNotify
}: {
  userId: string;
  initialProfile?: Partial<Profile> | null;
  onClose: () => void;
  onChat: (userId: string) => void;
  onCall: (userId: string, type: 'audio' | 'video') => void;
  onNotify?: (msg: string, type?: 'success' | 'error' | 'info') => void;
}) {
  return (
    <ProfileModal
      mode="view_user"
      targetUserId={userId}
      initialProfile={initialProfile}
      onClose={onClose}
      onChat={onChat}
      onCall={onCall}
      onNotify={onNotify}
    />
  );
}
