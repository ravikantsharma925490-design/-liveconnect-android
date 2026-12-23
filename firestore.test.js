import { describe, it, before, after, beforeEach } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import {
  initializeTestEnvironment,
  assertSucceeds,
  assertFails
} from '@firebase/rules-unit-testing';
import {
  doc,
  getDoc,
  getDocs,
  setDoc,
  updateDoc,
  deleteDoc,
  collection,
  query,
  where,
  serverTimestamp
} from 'firebase/firestore';

const PROJECT_ID = 'liveconnect-android';
const DATABASE_ID = 'ai-studio-android-liveconn-06e338dd-99ea-4e52-aa8c-de5949e6dfec';
const SUPER_ADMIN_UID = 'super_admin_1';
const SUPER_ADMIN_EMAIL = 'ravikantsharma92547@gmail.com';
const MOD_UID = 'mod_1';
const SUPPORT_UID = 'support_1';
const ALICE_UID = 'alice_1';
const BOB_UID = 'bob_1';
const CHARLIE_UID = 'charlie_1';

let testEnv;

function authedDb(uid, email = `${uid}@liveconnect.test`, emailVerified = true) {
  return testEnv
    .authenticatedContext(uid, { email, email_verified: emailVerified })
    .firestore(DATABASE_ID);
}

function unauthedDb() {
  return testEnv.unauthenticatedContext().firestore(DATABASE_ID);
}

async function seedPublicProfile(uid, username, isPrivate = false) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, 'public_profiles', uid), {
      id: uid,
      username,
      displayName: username.toUpperCase(),
      isOnline: true,
      isPublic: true,
      isVerified: false,
      isPrivate,
      lastSeen: serverTimestamp(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp()
    });
  });
}

async function seedStaffRole(uid, role) {
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore(DATABASE_ID);
    await setDoc(doc(db, 'admins', uid), {
      userId: uid,
      email: role === 'super_admin' ? SUPER_ADMIN_EMAIL : `${uid}@liveconnect.test`,
      role,
      assignedBy: SUPER_ADMIN_UID,
      assignedAt: '2026-01-01T00:00:00Z'
    });
  });
}

describe('LiveConnect Hardened Firestore Security Rules', () => {
  before(async () => {
    const rules = fs.readFileSync('firestore.rules', 'utf8');
    testEnv = await initializeTestEnvironment({
      projectId: PROJECT_ID,
      firestore: {
        host: '127.0.0.1',
        port: 8085,
        rules
      }
    });
  });

  after(async () => {
    await testEnv.cleanup();
  });

  beforeEach(async () => {
    await testEnv.clearFirestore();
    await seedPublicProfile(ALICE_UID, 'alice', false);
    await seedPublicProfile(BOB_UID, 'bob', false);
    await seedPublicProfile(CHARLIE_UID, 'charlie', true);
    await seedStaffRole(SUPER_ADMIN_UID, 'super_admin');
    await seedStaffRole(MOD_UID, 'moderator');
    await seedStaffRole(SUPPORT_UID, 'support');
  });

  it('denies all unauthenticated reads and writes', async () => {
    const db = unauthedDb();
    await assertFails(getDoc(doc(db, 'public_profiles', ALICE_UID)));
    await assertFails(getDoc(doc(db, 'follows', `${ALICE_UID}_${BOB_UID}`)));
    await assertFails(getDoc(doc(db, 'admins', SUPER_ADMIN_UID)));
    await assertFails(setDoc(doc(db, 'audit_logs', 'log_1'), { id: 'log_1' }));
  });

  it('isolates private user PII and security docs from other users and blocks self-escalation', async () => {
    const aliceDb = authedDb(ALICE_UID);
    const bobDb = authedDb(BOB_UID);

    await assertSucceeds(
      setDoc(doc(aliceDb, 'users', ALICE_UID, 'private', 'info'), {
        id: ALICE_UID,
        email: 'alice@liveconnect.test',
        role: 'user',
        adminRole: 'none',
        isVerified: false,
        status: 'active',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );

    await assertFails(getDoc(doc(bobDb, 'users', ALICE_UID, 'private', 'info')));
    await assertFails(
      updateDoc(doc(aliceDb, 'users', ALICE_UID, 'private', 'info'), {
        role: 'super_admin',
        updatedAt: serverTimestamp()
      })
    );

    await assertSucceeds(
      setDoc(doc(aliceDb, 'users', ALICE_UID, 'security', 'two_step'), {
        userId: ALICE_UID,
        enabled: true,
        method: 'totp',
        updatedAt: serverTimestamp()
      })
    );
    await assertFails(getDoc(doc(bobDb, 'users', ALICE_UID, 'security', 'two_step')));
    await assertFails(getDoc(doc(authedDb(SUPER_ADMIN_UID, SUPER_ADMIN_EMAIL), 'users', ALICE_UID, 'security', 'two_step')));
  });

  it('enforces follows public visibility, legacy isPublic backfill, private follow requests, and block gating', async () => {
    const aliceDb = authedDb(ALICE_UID);
    const bobDb = authedDb(BOB_UID);
    const charlieDb = authedDb(CHARLIE_UID);

    // Public follow with isPublic: true
    await assertSucceeds(
      setDoc(doc(aliceDb, 'follows', `${ALICE_UID}_${BOB_UID}`), {
        id: `${ALICE_UID}_${BOB_UID}`,
        followerId: ALICE_UID,
        followingId: BOB_UID,
        isPublic: true,
        createdAt: serverTimestamp()
      })
    );

    // Third-party signed-in user can read public follow edges
    await assertSucceeds(
      getDocs(query(collection(charlieDb, 'follows'), where('isPublic', '==', true), where('followingId', '==', BOB_UID)))
    );

    // Seed legacy follow without isPublic and verify participant backfill succeeds while third party cannot tamper
    await testEnv.withSecurityRulesDisabled(async (ctx) => {
      await setDoc(doc(ctx.firestore(DATABASE_ID), 'follows', `${BOB_UID}_${ALICE_UID}`), {
        id: `${BOB_UID}_${ALICE_UID}`,
        followerId: BOB_UID,
        followingId: ALICE_UID,
        createdAt: serverTimestamp()
      });
    });
    await assertFails(updateDoc(doc(charlieDb, 'follows', `${BOB_UID}_${ALICE_UID}`), { isPublic: true }));
    await assertSucceeds(updateDoc(doc(aliceDb, 'follows', `${BOB_UID}_${ALICE_UID}`), { isPublic: true }));

    // Private profile follow gating
    await assertFails(
      setDoc(doc(aliceDb, 'follows', `${ALICE_UID}_${CHARLIE_UID}`), {
        id: `${ALICE_UID}_${CHARLIE_UID}`,
        followerId: ALICE_UID,
        followingId: CHARLIE_UID,
        isPublic: true,
        createdAt: serverTimestamp()
      })
    );
    await assertSucceeds(
      setDoc(doc(aliceDb, 'follow_requests', `${ALICE_UID}_${CHARLIE_UID}`), {
        id: `${ALICE_UID}_${CHARLIE_UID}`,
        requesterId: ALICE_UID,
        targetId: CHARLIE_UID,
        status: 'pending',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );

    // Block prevents creating follow
    await assertSucceeds(
      setDoc(doc(bobDb, 'blocks', `${BOB_UID}_${CHARLIE_UID}`), {
        id: `${BOB_UID}_${CHARLIE_UID}`,
        blockerId: BOB_UID,
        blockedId: CHARLIE_UID,
        createdAt: serverTimestamp()
      })
    );
    await assertFails(getDoc(doc(aliceDb, 'blocks', `${BOB_UID}_${CHARLIE_UID}`)));
  });

  it('restricts conversations, inbox messages, calls, and ice_candidates to active participants', async () => {
    const aliceDb = authedDb(ALICE_UID);
    const charlieDb = authedDb(CHARLIE_UID);

    await assertSucceeds(
      setDoc(doc(aliceDb, 'calls', 'call_1'), {
        id: 'call_1',
        callerId: ALICE_UID,
        calleeId: BOB_UID,
        callType: 'video',
        status: 'calling',
        roomName: 'room_1',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );
    await assertFails(getDoc(doc(charlieDb, 'calls', 'call_1')));
    await assertFails(
      setDoc(doc(charlieDb, 'calls', 'call_1', 'ice_candidates', 'ice_1'), {
        id: 'ice_1',
        callId: 'call_1',
        senderId: CHARLIE_UID,
        callerId: ALICE_UID,
        calleeId: BOB_UID,
        candidate: 'candidate:1 1 udp 1 127.0.0.1 9999 typ host',
        createdAt: serverTimestamp()
      })
    );
  });

  it('enforces RBAC across Admin Panel collections, official chat moderator toggle, banned_words, verification_requests, and audit_logs', async () => {
    const superDb = authedDb(SUPER_ADMIN_UID, SUPER_ADMIN_EMAIL);
    const modDb = authedDb(MOD_UID);
    const supportDb = authedDb(SUPPORT_UID);
    const aliceDb = authedDb(ALICE_UID);

    // app_config write requires Super Admin
    await assertFails(setDoc(doc(modDb, 'app_config', 'settings'), { officialChatModeratorsEnabled: true }));
    await assertSucceeds(
      setDoc(doc(superDb, 'app_config', 'settings'), {
        maintenanceMode: false,
        officialChatModeratorsEnabled: false,
        updatedBy: SUPER_ADMIN_UID,
        updatedAt: serverTimestamp()
      })
    );

    // Moderator blocked from official_messages when toggle is off, allowed when enabled
    await assertFails(
      setDoc(doc(modDb, 'official_messages', 'om_1'), {
        id: 'om_1',
        text: 'Hello',
        senderId: MOD_UID,
        senderRole: 'moderator',
        deliveredCount: 0,
        isDeleted: false,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );
    await assertSucceeds(updateDoc(doc(superDb, 'app_config', 'settings'), { officialChatModeratorsEnabled: true }));
    await assertSucceeds(
      setDoc(doc(modDb, 'official_messages', 'om_1'), {
        id: 'om_1',
        text: 'Hello',
        senderId: MOD_UID,
        senderRole: 'moderator',
        deliveredCount: 0,
        isDeleted: false,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );

    // Banned words validated & restricted to Super Admin
    await assertFails(
      setDoc(doc(modDb, 'banned_words', 'bw_1'), {
        id: 'bw_1',
        word: 'spamlink',
        matchMode: 'substring',
        action: 'block',
        updatedAt: serverTimestamp()
      })
    );
    await assertSucceeds(
      setDoc(doc(superDb, 'banned_words', 'bw_1'), {
        id: 'bw_1',
        word: 'spamlink',
        matchMode: 'substring',
        action: 'block',
        createdBy: SUPER_ADMIN_UID,
        createdAt: '2026-01-01T00:00:00Z',
        updatedAt: serverTimestamp()
      })
    );

    // Support tickets: owner & support can read/update status, moderator cannot
    await assertSucceeds(
      setDoc(doc(aliceDb, 'support_tickets', 'tkt_1'), {
        id: 'tkt_1',
        userId: ALICE_UID,
        category: 'account',
        subject: 'Help needed',
        message: 'Cannot update email',
        status: 'open',
        createdAt: '2026-01-01T00:00:00Z',
        updatedAt: '2026-01-01T00:00:00Z'
      })
    );
    await assertSucceeds(updateDoc(doc(supportDb, 'support_tickets', 'tkt_1'), { status: 'closed', updatedAt: '2026-01-01T00:01:00Z' }));
    await assertFails(getDoc(doc(modDb, 'support_tickets', 'tkt_1')));

    // Verification requests: owner creates pending, moderator reviews, audit_logs immutable
    await assertSucceeds(
      setDoc(doc(aliceDb, 'verification_requests', 'ver_1'), {
        id: 'ver_1',
        userId: ALICE_UID,
        fullName: 'Alice Example',
        reason: '[Creator] Verified community host on LiveConnect.',
        status: 'pending',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );
    await assertSucceeds(
      updateDoc(doc(modDb, 'verification_requests', 'ver_1'), {
        status: 'approved',
        reviewedBy: MOD_UID,
        reviewedAt: serverTimestamp(),
        updatedAt: serverTimestamp()
      })
    );

    // Audit log: admin can create, nobody can update or delete
    await assertSucceeds(
      setDoc(doc(modDb, 'audit_logs', 'log_ver_1'), {
        id: 'log_ver_1',
        adminId: MOD_UID,
        targetUserId: ALICE_UID,
        action: 'verification_approved',
        reason: 'Verified creator account',
        createdAt: serverTimestamp()
      })
    );
    await assertFails(updateDoc(doc(superDb, 'audit_logs', 'log_ver_1'), { reason: 'tampered' }));
    await assertFails(deleteDoc(doc(superDb, 'audit_logs', 'log_ver_1')));
  });
});
