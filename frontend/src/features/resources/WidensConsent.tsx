import { cn } from '@/lib/utils';

/** Aceite próprio de quem amplia permissões; sem ele, o botão de confirmar não funciona. */
export function WidensConsent({
  accepted,
  onChange,
  className,
}: {
  accepted: boolean;
  onChange: (accepted: boolean) => void;
  className?: string;
}) {
  return (
    <label className={cn('flex items-start gap-2.5', className)}>
      <input
        type="checkbox"
        className="mt-0.5 size-4 accent-primary"
        checked={accepted}
        onChange={(event) => onChange(event.target.checked)}
      />
      Entendo que esta mudança permite ao Claude fazer mais coisas sem perguntar.
    </label>
  );
}
