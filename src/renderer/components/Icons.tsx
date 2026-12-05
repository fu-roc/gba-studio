import React from 'react';

type IconProps = { size?: number; className?: string };

const S = ({ children, size = 18, className, fill, stroke }: IconProps & {
  children: React.ReactNode; fill?: string; stroke?: string;
}) => (
  <svg viewBox="0 0 24 24" width={size} height={size} fill={fill ?? 'none'} stroke={stroke ?? 'currentColor'}
    strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" className={className} aria-hidden="true">{children}</svg>
);

export const IconLibrary = (p: IconProps) => <S {...p}><rect x="3.5" y="4" width="4" height="16" rx="1"/><rect x="10" y="4" width="4" height="16" rx="1"/><path d="m16 5 3-1 4 15-4 1z"/></S>;
export const IconSearch = (p: IconProps) => <S {...p}><circle cx="10.5" cy="10.5" r="5.5"/><path d="m15 15 4.5 4.5"/></S>;
export const IconCartridge = (p: IconProps) => <S {...p}><path d="M5 3h12l3 3v14a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V4a1 1 0 0 1 1-1Z"/><rect x="8" y="7" width="8" height="6" rx="1"/><path d="M8 17h8"/></S>;
export const IconGame = (p: IconProps) => <S {...p}><rect x="3" y="6" width="18" height="12" rx="2"/><path d="M7 18v2m10-2v2"/><circle cx="8.5" cy="12" r="0.6" fill="currentColor"/><circle cx="15.5" cy="12" r="0.6" fill="currentColor"/></S>;
export const IconControl = (p: IconProps) => <S {...p}><path d="M4 7h16M4 12h16M4 17h16"/></S>;
export const IconSave = (p: IconProps) => <S {...p}><path d="M5 4h11l3 3v13H5z"/><path d="M8 4v5h8V4M8 20v-6h8v6"/></S>;
export const IconCheat = (p: IconProps) => <S {...p}><path d="M13 2 4 14h7l-1 8 9-12h-7l1-8Z"/></S>;
export const IconDebug = (p: IconProps) => <S {...p}><path d="m9 7-5 5 5 5m6-10 5 5-5 5"/></S>;
export const IconSettings = (p: IconProps) => <S {...p}><circle cx="12" cy="12" r="3"/><path d="M12 2v2m0 16v2M2 12h2m16 0h2M4.9 4.9l1.4 1.4m11.4 11.4 1.4 1.4M4.9 19.1l1.4-1.4M17.7 6.3l1.4-1.4"/></S>;
export const IconFolder = (p: IconProps) => <S {...p}><path d="M3 7h6l2 2h10v10H3z"/></S>;
export const IconStar = ({ filled, ...p }: IconProps & { filled?: boolean }) => <S {...p}><path d="m12 3 2.9 5.9 6.5.9-4.7 4.6 1.1 6.5-5.8-3-5.8 3 1.1-6.5L2.6 9.8l6.5-.9L12 3Z" fill={filled ? 'currentColor' : 'none'}/></S>;
export const IconPlay = (p: IconProps) => <S {...p} fill="currentColor" stroke="none"><path d="M7 5v14l12-7L7 5Z"/></S>;
export const IconPause = (p: IconProps) => <S {...p} fill="currentColor" stroke="none"><path d="M7 5h4v14H7zm6 0h4v14h-4z"/></S>;
export const IconStep = (p: IconProps) => <S {...p} fill="currentColor" stroke="none"><path d="M6 5v14l10-7L6 5zm11 0h2v14h-2z"/></S>;
export const IconCamera = (p: IconProps) => <S {...p}><path d="M4 8h3l2-2h6l2 2h3v11H4z"/><circle cx="12" cy="13" r="3.5"/></S>;
export const IconVolume = ({ muted, ...p }: IconProps & { muted?: boolean }) => <S {...p}><path d="M4 9v6h4l5 4V5L8 9H4Z"/>{muted ? <path d="m17 9 4 6m0-6-4 6"/> : <path d="M17 9a4 4 0 0 1 0 6"/>}</S>;
export const IconReset = (p: IconProps) => <S {...p}><path d="M4 12a8 8 0 1 1 2.3 5.7M4 12V6m0 6h6"/></S>;
export const IconChevron = ({ up, ...p }: IconProps & { up?: boolean }) => <S {...p}><path d={up ? 'm6 15 6-6 6 6' : 'm6 9 6 6 6-6'}/></S>;
export const IconDownload = (p: IconProps) => <S {...p}><path d="M12 3v12m0 0 4-4m-4 4-4-4M4 19h16"/></S>;
export const IconExpand = (p: IconProps) => <S {...p}><path d="M4 9V4h5M20 15v5h-5M15 4h5v5M9 20H4v-5"/></S>;
export const IconShrink = (p: IconProps) => <S {...p}><path d="M9 4v5H4M15 20v-5h5M20 9h-5V4M4 15h5v5"/></S>;
