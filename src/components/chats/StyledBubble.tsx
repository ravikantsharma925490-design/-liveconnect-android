import type { CSSProperties, ReactNode } from 'react';
import { getBubbleStyle, partCss, partDataUri, stripCss } from '../../lib/chatBubbles';

function renderWithMentions(text: string): ReactNode {
  const parts = text.split(/(@[a-zA-Z0-9_]{2,32})/g);
  return parts.map((part, idx) =>
    part.startsWith('@') ? (
      <span key={idx} className="rounded bg-white/20 px-1 font-semibold underline decoration-white/40">
        {part}
      </span>
    ) : (
      part
    )
  );
}

export function StyledBubble({
  bubbleStyleId,
  mine,
  fallbackBg,
  content,
  mediaUrl,
  mediaType,
  replyPreview,
  translatedText,
  footer
}: {
  bubbleStyleId?: string;
  mine: boolean;
  fallbackBg: string;
  content: string;
  mediaUrl?: string | null;
  mediaType?: string | null;
  replyPreview?: string | null;
  translatedText?: string | null;
  footer: ReactNode;
}) {
  const style = mine ? getBubbleStyle(bubbleStyleId) : getBubbleStyle('default');
  const useCustom = mine && style.id !== 'default';
  const behindParts = useCustom ? style.parts.filter((p) => p.layer === 'behind') : [];
  const frontParts = useCustom ? style.parts.filter((p) => p.layer === 'front') : [];

  const wrapperMargin: CSSProperties = useCustom
    ? {
        marginTop: `${style.overhang.top}px`,
        marginRight: `${style.overhang.right}px`,
        marginBottom: `${style.overhang.bottom}px`,
        marginLeft: `${style.overhang.left}px`
      }
    : {};

  const bodyPadding: CSSProperties = useCustom
    ? {
        paddingTop: `${10 + style.pad.top}px`,
        paddingRight: `${14 + style.pad.right}px`,
        paddingBottom: `${10 + style.pad.bottom}px`,
        paddingLeft: `${14 + style.pad.left}px`
      }
    : {
        padding: '10px 14px'
      };

  return (
    <div className="relative inline-block max-w-[82%]" style={wrapperMargin}>
      {behindParts.map((part, idx) => (
        <img
          key={`b-${idx}`}
          src={partDataUri(part)}
          alt=""
          aria-hidden="true"
          style={{ ...(partCss(part) as CSSProperties), zIndex: 0 }}
        />
      ))}

      <div
        className="relative z-[1] shadow-md"
        style={{
          background: useCustom ? style.body.fill : mine ? fallbackBg : '#1e293b',
          color: useCustom ? style.textColor : '#f8fafc',
          border:
            useCustom && style.body.stroke
              ? `${style.body.strokeWidth}px solid ${style.body.stroke}`
              : undefined,
          borderRadius: useCustom ? `${style.body.radius}px` : '16px',
          ...bodyPadding
        }}
      >
        {useCustom && style.strip && <div style={stripCss(style.strip) as CSSProperties} />}

        {replyPreview && (
          <div className="mb-1.5 border-l-2 border-current/40 pl-2 text-[11px] opacity-80">
            {replyPreview}
          </div>
        )}

        {mediaUrl && mediaType === 'image' && (
          <img
            src={mediaUrl}
            alt="Chat attachment"
            className="mb-2 max-h-64 w-full rounded-xl object-cover"
          />
        )}
        {mediaUrl && mediaType === 'video' && (
          <video
            src={mediaUrl}
            controls
            playsInline
            className="mb-2 max-h-64 w-full rounded-xl bg-black"
          />
        )}
        {mediaUrl && mediaType === 'audio' && (
          <audio src={mediaUrl} controls className="mb-2 h-9 w-56 max-w-full" />
        )}

        {content && (
          <div className="relative z-[1] whitespace-pre-wrap break-words text-sm">
            {renderWithMentions(content)}
          </div>
        )}

        {translatedText && (
          <div className="relative z-[1] mt-1.5 border-t border-current/20 pt-1 text-xs italic opacity-90">
            Translated: {translatedText}
          </div>
        )}

        <div className="relative z-[1] mt-1">{footer}</div>
      </div>

      {frontParts.map((part, idx) => (
        <img
          key={`f-${idx}`}
          src={partDataUri(part)}
          alt=""
          aria-hidden="true"
          style={{ ...(partCss(part) as CSSProperties), zIndex: 2 }}
        />
      ))}
    </div>
  );
}
