import { useMemo, useState } from 'react';
import { Globe, Search, X, Check } from 'lucide-react';
import { ALL_LANGUAGES, LANGUAGE_REGIONS } from '../../lib/i18n';

export function LanguageModal({
  open,
  selectedCode,
  onSelect,
  onClose
}: {
  open: boolean;
  selectedCode: string;
  onSelect: (code: string) => void;
  onClose: () => void;
}) {
  const [query, setQuery] = useState('');
  const [region, setRegion] = useState<string>('All');

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return ALL_LANGUAGES.filter((l) => {
      if (region !== 'All' && l.region !== region) return false;
      if (!q) return true;
      return (
        l.name.toLowerCase().includes(q) ||
        l.nativeName.toLowerCase().includes(q) ||
        l.code.toLowerCase().includes(q)
      );
    });
  }, [query, region]);

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm">
      <div className="flex max-h-[85vh] w-full max-w-lg flex-col rounded-2xl border border-slate-800 bg-slate-950 p-5 shadow-2xl">
        <div className="flex items-center justify-between border-b border-slate-800 pb-3">
          <div className="flex items-center gap-2 text-white">
            <Globe size={18} className="text-blue-400" />
            <h3 className="text-base font-bold">Select Language</h3>
          </div>
          <button type="button" onClick={onClose} aria-label="Close" className="rounded-lg p-1 text-slate-400 hover:text-white">
            <X size={18} />
          </button>
        </div>

        <div className="mt-3 relative">
          <Search size={14} className="absolute left-3 top-2.5 text-slate-500" />
          <input
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Search language or native script..."
            className="w-full rounded-xl border border-slate-800 bg-slate-900 py-2 pl-9 pr-3 text-xs text-white outline-none focus:border-blue-500"
          />
        </div>

        <div className="mt-2.5 flex flex-wrap gap-1.5">
          {['All', ...LANGUAGE_REGIONS].map((reg) => (
            <button
              key={reg}
              type="button"
              onClick={() => setRegion(reg)}
              className={`rounded-full px-2.5 py-1 text-[11px] font-semibold ${
                region === reg ? 'bg-blue-600 text-white' : 'bg-slate-900 text-slate-400 hover:text-white'
              }`}
            >
              {reg}
            </button>
          ))}
        </div>

        <div className="lc-scroll mt-3 flex-1 space-y-1.5 overflow-y-auto pr-1">
          {filtered.map((lang) => {
            const active = lang.code.toLowerCase() === selectedCode.toLowerCase();
            return (
              <button
                key={lang.code}
                type="button"
                onClick={() => {
                  onSelect(lang.code);
                  onClose();
                }}
                className={`flex w-full items-center justify-between rounded-xl border px-3.5 py-2.5 text-left transition ${
                  active ? 'border-blue-500 bg-blue-600/20 text-white' : 'border-slate-800 bg-slate-900/70 text-slate-200 hover:bg-slate-900'
                }`}
              >
                <div>
                  <div className="flex items-center gap-2 text-xs font-bold">
                    <span>{lang.nativeName}</span>
                    {lang.isRtl && <span className="rounded bg-indigo-500/20 px-1.5 py-0.5 text-[10px] text-indigo-300">RTL</span>}
                  </div>
                  <div className="text-[11px] text-slate-400">
                    {lang.name} · {lang.region}
                  </div>
                </div>
                {active && <Check size={16} className="text-blue-400" />}
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}
