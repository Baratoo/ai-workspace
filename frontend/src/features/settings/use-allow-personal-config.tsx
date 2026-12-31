import { useState } from 'react';
import { ErrorMessage } from '@/components/ui/feedback';

/** Pede o consentimento nativo e avisa quem precisa reler. */
export function useAllowPersonalConfig(onAllowed: () => void, write = false) {
  const [message, setMessage] = useState<string>();
  async function allow() {
    setMessage(undefined);
    const result = await window.desktop.allowPersonalConfig(write);
    if (result.status === 'rejected') setMessage(result.message);
    if (result.status === 'done') onAllowed();
  }
  return {
    allow,
    error: message !== undefined && <ErrorMessage className="mt-2 text-sm">{message}</ErrorMessage>,
  };
}
