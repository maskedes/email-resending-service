type EnvoyBrandLockupProps = {
  className?: string;
};

/**
 * E-NVOY brand lockup (envelope mark + Envoy wordmark + tagline).
 *
 * Renders the exact traced vector artwork from /brand/envoy-lockup.svg
 * instead of live text, so the logo is pixel-identical on every machine
 * regardless of installed fonts.
 */
export default function EnvoyBrandLockup({ className = '' }: EnvoyBrandLockupProps) {
  return (
    <img
      src="/brand/envoy-lockup.svg"
      alt="ENVOY Mail service"
      width={1254}
      height={1254}
      className={`envoy-lockup ${className}`.trim()}
      decoding="async"
    />
  );
}
