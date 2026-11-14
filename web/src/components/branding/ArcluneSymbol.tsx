import React from 'react';

interface ArcluneSymbolProps {
  size?: number;
  className?: string;
  variant?: 'crimson' | 'monochrome';
}

export const ArcluneSymbol: React.FC<ArcluneSymbolProps> = ({
  size = 32,
  className = '',
  variant = 'crimson'
}) => {
  const isCrimson = variant === 'crimson';

  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="0 0 200 200"
      width={size}
      height={size}
      className={`shrink-0 ${className}`}
      aria-label="Arclune emblem"
    >
      <defs>
        {isCrimson ? (
          <>
            <linearGradient id="symArcGrad" x1="50" y1="25" x2="190" y2="137" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="#FF4D6D" />
              <stop offset="35%" stopColor="#FF2A55" />
              <stop offset="70%" stopColor="#C2183A" />
              <stop offset="100%" stopColor="#3A0A12" />
            </linearGradient>
            <linearGradient id="symBodyGrad" x1="94" y1="62" x2="50" y2="173" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="#FF4D6D" />
              <stop offset="50%" stopColor="#C2183A" />
              <stop offset="100%" stopColor="#22060B" />
            </linearGradient>
            <linearGradient id="symHighlightGrad" x1="94" y1="62" x2="40" y2="160" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="#F5EDE9" stopOpacity="0.85" />
              <stop offset="50%" stopColor="#FF4D6D" stopOpacity="0.95" />
              <stop offset="100%" stopColor="#C2183A" stopOpacity="0.5" />
            </linearGradient>
            <filter id="symGlow" x="-30%" y="-30%" width="160%" height="160%">
              <feGaussianBlur stdDeviation="6" result="blur" />
              <feComposite in="SourceGraphic" in2="blur" operator="over" />
            </filter>
          </>
        ) : (
          <>
            <linearGradient id="symMonoGrad" x1="50" y1="25" x2="190" y2="173" gradientUnits="userSpaceOnUse">
              <stop offset="0%" stopColor="#FFFFFF" />
              <stop offset="100%" stopColor="#BDB2B4" />
            </linearGradient>
          </>
        )}
      </defs>

      {/* 1. Orbital Arc */}
      <path
        d="M 51 58 C 70 36 96 25 117 25 C 158 25 190 60 190 97 C 190 113 185 127 178 137 C 182 125 184 111 184 97 C 184 66 156 33 117 33 C 94 33 70 44 51 58 Z"
        fill={isCrimson ? 'url(#symArcGrad)' : 'url(#symMonoGrad)'}
      />

      {/* 2. Stylized 'A' Body */}
      <path
        d="M 94 62 C 90 82 72 118 52 146 C 36 168 22 171 10 173 C 22 170 32 166 42 161 C 60 137 78 110 92 88 C 94 85 96 85 97 88 C 103 98 118 130 138 161 C 146 166 153 170 161 173 C 149 166 132 138 116 108 C 103 84 96 68 94 62 Z"
        fill={isCrimson ? 'url(#symBodyGrad)' : 'url(#symMonoGrad)'}
      />

      {/* 2b. Luminous Left Highlight Facet */}
      {isCrimson && (
        <path
          d="M 94 62 C 88 86 72 120 44 158 C 50 148 62 130 74 112 C 86 88 92 72 94 62 Z"
          fill="url(#symHighlightGrad)"
        />
      )}

      {/* 3. Celestial Star / Spark */}
      {isCrimson && (
        <circle cx="128" cy="91" r="10" fill="#FF2A55" opacity="0.45" filter="url(#symGlow)" />
      )}
      <path
        d="M 128 73 C 128 79.3 122.75 91 113 91 C 122.75 91 128 102.7 128 109 C 128 102.7 133.25 91 143 91 C 133.25 91 128 79.3 128 73 Z"
        fill="#F5EDE9"
      />
      <circle cx="128" cy="91" r="1.5" fill="#FFFFFF" />
    </svg>
  );
};
