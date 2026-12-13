import EnvoyLogoMark from './EnvoyLogoMark';

type EnvoyBrandLockupProps = {
  className?: string;
  markClassName?: string;
  /** Hide the "Mail service" tagline for compact placements. */
  showTagline?: boolean;
};

/**
 * Vertical E-NVOY brand lockup: envelope mark + "ENVOY" wordmark + tagline.
 * Rebuilt as crisp HTML/SVG (no raster asset) from the official brand artwork.
 * Colours match the source: wordmark #0045D6, tagline #02CF95.
 */
export default function EnvoyBrandLockup({
  className = '',
  markClassName = '',
  showTagline = true,
}: EnvoyBrandLockupProps) {
  return (
    <div className={`envoy-lockup ${className}`.trim()} role="img" aria-label="ENVOY — Mail service">
      <EnvoyLogoMark className={`envoy-lockup-mark ${markClassName}`.trim()} aria-hidden="true" />
      <span className="envoy-lockup-word" aria-hidden="true">
        Envoy
      </span>
      {showTagline && (
        <span className="envoy-lockup-tag" aria-hidden="true">
          Mail service
        </span>
      )}
    </div>
  );
}
