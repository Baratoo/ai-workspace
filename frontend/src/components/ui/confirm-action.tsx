import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Button } from './button';
import { ErrorMessage } from './feedback';

/** Confirmação no próprio lugar, dizendo a consequência antes de agir. */
export function ConfirmAction({
  label,
  confirmLabel,
  consequence,
  onConfirm,
}: {
  label: string;
  confirmLabel: string;
  consequence: ReactNode;
  onConfirm: () => Promise<void>;
}) {
  const [asking, setAsking] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string>();
  const cancel = useRef<HTMLButtonElement>(null);
  const trigger = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    if (asking) cancel.current?.focus();
  }, [asking]);

  function close() {
    setAsking(false);
    setError(undefined);
    requestAnimationFrame(() => trigger.current?.focus());
  }

  async function confirm() {
    setBusy(true);
    setError(undefined);
    try {
      await onConfirm();
      setAsking(false);
    } catch (failure) {
      setError((failure as Error).message);
    } finally {
      setBusy(false);
    }
  }

  if (!asking) {
    return (
      <Button ref={trigger} onClick={() => setAsking(true)}>
        {label}
      </Button>
    );
  }
  return (
    <div role="group" aria-label={label} className="max-w-[60ch]">
      <p>{consequence}</p>
      {error !== undefined && <ErrorMessage className="mt-1">{error}</ErrorMessage>}
      <div className="mt-2.5 flex gap-2">
        <Button ref={cancel} disabled={busy} onClick={close}>
          Cancelar
        </Button>
        <Button variant="destructive" disabled={busy} onClick={() => void confirm()}>
          {confirmLabel}
        </Button>
      </div>
    </div>
  );
}
