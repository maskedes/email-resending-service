import type { SVGProps } from 'react';

type EnvoyLogoMarkProps = SVGProps<SVGSVGElement>;

/** E-NVOY brand mark rendered directly as SVG markup (no image asset). */
export default function EnvoyLogoMark(props: EnvoyLogoMarkProps) {
  return (
    <svg
      xmlns="http://www.w3.org/2000/svg"
      viewBox="70 230 950 370"
      role="img"
      aria-label="E-NVOY"
      fill="none"
      {...props}
    >
      <rect x="304" y="310" width="136" height="33" rx="16.5" fill="#FC0257" />
      <rect x="212" y="369" width="260" height="33" rx="16.5" fill="#FDD002" />
      <rect x="86" y="428" width="400" height="41" rx="20.5" fill="#0045D6" />
      <rect x="440" y="402" width="140" height="26" rx="13" fill="#0045D6" />
      <rect x="288" y="506" width="152" height="38" rx="19" fill="#01CD93" />
      <rect x="456" y="247" width="552" height="349" rx="42" fill="#0045D6" />
      <path d="M498 247H966Q1008 247 1008 289L730 487L456 289Q456 247 498 247Z" fill="#01CD93" />
      <g stroke="#FFFFFF" strokeWidth="11" strokeLinecap="round" strokeLinejoin="round">
        <path d="M474 283L730 489L987 283" />
        <path d="M474 568L638 428" />
        <path d="M988 568L822 424" />
      </g>
    </svg>
  );
}
