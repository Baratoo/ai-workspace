import { useState, type ReactNode } from 'react';
import { ErrorMessage } from '@/components/ui/feedback';
import { ChangeReview } from '@/features/resources/ChangeReview';
import type { ChangePreview } from '@/lib/api';

/** Prepara uma mudança e mostra a revisão no lugar da tela até confirmar ou cancelar. */
export function useReview(onApplied: () => void): {
  review: ReactNode;
  error: ReactNode;
  prepare: (step: () => Promise<ChangePreview>) => Promise<void>;
  clear: () => void;
} {
  const [preview, setPreview] = useState<ChangePreview>();
  const [message, setMessage] = useState<string>();
  return {
    review: preview && (
      <ChangeReview
        preview={preview}
        onCancel={() => setPreview(undefined)}
        onApplied={() => {
          setPreview(undefined);
          onApplied();
        }}
      />
    ),
    error: message !== undefined && (
      <ErrorMessage className="border-b px-5 py-2.5">{message}</ErrorMessage>
    ),
    prepare: async (step) => {
      setMessage(undefined);
      try {
        setPreview(await step());
      } catch (failure) {
        setMessage((failure as Error).message);
      }
    },
    clear: () => setMessage(undefined),
  };
}
