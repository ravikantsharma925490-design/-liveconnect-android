import { useEffect, useState } from 'react';
import { ShieldCheck, Globe, Smartphone, Server, FileText, Lock } from 'lucide-react';
import { apiUrl, externalWebUrl, getApiBaseUrl, isNativeAndroid } from './lib/apiConfig';

interface HealthState {
  loading: boolean;
  ok: boolean;
  detail: string;
}

export default function App() {
  const [health, setHealth] = useState<HealthState>({
    loading: true,
    ok: false,
    detail: 'Checking backend connectivity...'
  });
  const [routePath, setRoutePath] = useState<string>(() =>
    typeof window !== 'undefined' ? window.location.pathname : '/'
  );

  useEffect(() => {
    let active = true;
    fetch(apiUrl('/api/health'))
      .then(async (res) => {
        const json = await res.json().catch(() => ({}));
        if (!active) return;
        setHealth({
          loading: false,
          ok: res.ok && Boolean(json?.ok),
          detail: res.ok ? `Connected (${json?.database || 'sqlite'})` : `HTTP ${res.status}`
        });
      })
      .catch(() => {
        if (!active) return;
        setHealth({ loading: false, ok: false, detail: 'Offline or waiting for server' });
      });
    return () => {
      active = false;
    };
  }, []);

  const navigate = (nextPath: string) => {
    if (typeof window !== 'undefined') {
      window.history.pushState({}, '', nextPath);
      setRoutePath(nextPath);
    }
  };

  const isLegalView = routePath === '/terms' || routePath === '/privacy';

  return (
    <div
      style={{
        minHeight: '100vh',
        background: 'radial-gradient(circle at top, #131c35 0%, #03050c 60%)',
        color: '#f8fafc',
        padding: '24px',
        boxSizing: 'border-box'
      }}
    >
      <div style={{ maxWidth: 820, margin: '0 auto', display: 'grid', gap: 18 }}>
        <header
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            gap: 12,
            flexWrap: 'wrap',
            padding: '14px 18px',
            borderRadius: 18,
            background: 'rgba(15, 23, 42, 0.78)',
            border: '1px solid rgba(148, 163, 184, 0.2)'
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <ShieldCheck size={24} color="#60a5fa" />
            <div>
              <div style={{ fontWeight: 700, fontSize: 18 }}>LiveConnect</div>
              <div style={{ fontSize: 12, color: '#94a3b8' }}>
                {isNativeAndroid() ? 'Native Android Runtime' : 'Web & Render Express Runtime'}
              </div>
            </div>
          </div>
          <div style={{ display: 'flex', gap: 8 }}>
            <button
              onClick={() => navigate('/')}
              style={navButtonStyle(routePath === '/')}
            >
              Overview
            </button>
            <button
              onClick={() => navigate('/terms')}
              style={navButtonStyle(routePath === '/terms')}
            >
              Terms
            </button>
            <button
              onClick={() => navigate('/privacy')}
              style={navButtonStyle(routePath === '/privacy')}
            >
              Privacy
            </button>
          </div>
        </header>

        {isLegalView ? (
          <section style={cardStyle}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 10 }}>
              {routePath === '/terms' ? <FileText size={20} color="#60a5fa" /> : <Lock size={20} color="#34d399" />}
              <h1 style={{ margin: 0, fontSize: 22 }}>
                {routePath === '/terms' ? 'LiveConnect Terms of Use' : 'LiveConnect Privacy Policy'}
              </h1>
            </div>
            <p style={{ color: '#cbd5e1', lineHeight: 1.6, marginTop: 0 }}>
              {routePath === '/terms'
                ? 'LiveConnect is an 18+ communication platform offering mutual-follow direct messaging, P2P audio/video calls, and Family Groups up to 5,000 members. Zero tolerance applies to abuse, CSAM, scams, and impersonation.'
                : 'LiveConnect never sells personal data, phone numbers, or chat history. Live WebRTC calls use DTLS/SRTP and are never recorded. Contact support@liveconnect.app or use Settings -> Delete Account for deletion.'}
            </p>
            <a
              href={externalWebUrl(routePath)}
              target="_blank"
              rel="noreferrer"
              style={{ color: '#60a5fa', fontSize: 14, fontWeight: 600 }}
            >
              Open canonical {routePath} URL
            </a>
          </section>
        ) : (
          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(230px, 1fr))', gap: 14 }}>
            <div style={cardStyle}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                <Server size={18} color={health.ok ? '#34d399' : '#f59e0b'} />
                <strong>Backend API</strong>
              </div>
              <div style={{ fontSize: 14, color: '#cbd5e1' }}>
                {health.loading ? 'Checking...' : health.detail}
              </div>
              <div style={{ fontSize: 12, color: '#64748b', marginTop: 6, wordBreak: 'break-all' }}>
                {getApiBaseUrl()}
              </div>
            </div>

            <div style={cardStyle}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                <Globe size={18} color="#60a5fa" />
                <strong>Web + Render Service</strong>
              </div>
              <div style={{ fontSize: 14, color: '#cbd5e1' }}>
                Vite + React + Express bundled into production `dist/server.cjs`.
              </div>
            </div>

            <div style={cardStyle}>
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 8 }}>
                <Smartphone size={18} color="#a78bfa" />
                <strong>Android Targets</strong>
              </div>
              <div style={{ fontSize: 14, color: '#cbd5e1' }}>
                Capacitor config + native Kotlin Jetpack Compose client (`com.liveconnect.app`).
              </div>
            </div>
          </div>
        )}
      </div>
    </div>
  );
}

const cardStyle = {
  padding: 18,
  borderRadius: 18,
  background: 'rgba(15, 23, 42, 0.72)',
  border: '1px solid rgba(148, 163, 184, 0.2)'
} as const;

function navButtonStyle(active: boolean) {
  return {
    padding: '8px 14px',
    borderRadius: 10,
    border: '1px solid rgba(148, 163, 184, 0.25)',
    background: active ? '#2563eb' : 'transparent',
    color: '#f8fafc',
    cursor: 'pointer',
    fontWeight: 600,
    fontSize: 13
  } as const;
}
