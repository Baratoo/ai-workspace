import { useState } from 'react';
import { ErrorMessage } from '@/components/ui/feedback';
import { Field, inputClass, Select } from '@/components/ui/field';
import { api, type HeaderValue } from '@/lib/api';
import { cn } from '@/lib/utils';
import type { FieldSchema } from './kinds';

interface Props {
  text: string;
  /** Campos lidos do texto atual. */
  fields: Record<string, unknown>;
  schema: FieldSchema[];
  disabled: boolean;
  onChange: (text: string, fields: Record<string, unknown>) => void;
}

/**
 * Formulário sobre o cabeçalho YAML. O texto continua sendo a fonte: cada campo altera só o próprio
 * trecho, e o que o formulário não conhece fica como está.
 */
export function HeaderFields({ text, fields, schema, disabled, onChange }: Props) {
  const [error, setError] = useState<string>();

  async function change(key: string, value: HeaderValue) {
    setError(undefined);
    try {
      const edited = await api.editHeader(text, { [key]: value });
      onChange(edited.text, edited.fields);
    } catch (failure) {
      setError((failure as Error).message);
    }
  }

  const unknown = Object.keys(fields).filter(
    (key) => key !== 'name' && !schema.some((field) => field.key === key),
  );

  return (
    <div className="grid max-w-[760px] grid-cols-1 gap-x-6 gap-y-4 px-5 py-4 @xl:grid-cols-2">
      {error !== undefined && <ErrorMessage className="col-span-full">{error}</ErrorMessage>}
      {schema.map((field) => (
        <div
          key={field.key}
          className={cn(field.type === 'text' && field.required && 'col-span-full')}
        >
          <Field label={field.label + (field.required ? ' (obrigatório)' : '')} hint={field.hint}>
            {(ids) => (
              <Control
                // O valor do texto manda: ao trocar por fora, o campo recomeça dele.
                key={JSON.stringify(fields[field.key])}
                ids={ids}
                field={field}
                value={fields[field.key]}
                disabled={disabled}
                onCommit={(value) => void change(field.key, value)}
              />
            )}
          </Field>
        </div>
      ))}
      {unknown.length > 0 && (
        <p className="col-span-full text-sm text-muted-foreground">
          Outros campos, preservados e editáveis pelo texto: {unknown.join(', ')}.
        </p>
      )}
    </div>
  );
}

function Control({
  ids,
  field,
  value,
  disabled,
  onCommit,
}: {
  ids: { id: string; 'aria-describedby': string | undefined };
  field: FieldSchema;
  value: unknown;
  disabled: boolean;
  onCommit: (value: HeaderValue) => void;
}) {
  switch (field.type) {
    case 'boolean':
      return (
        <input
          {...ids}
          type="checkbox"
          className="size-4 accent-primary"
          disabled={disabled}
          checked={value === true}
          onChange={(event) => onCommit(event.target.checked ? true : null)}
        />
      );
    case 'select': {
      const current = typeof value === 'string' ? value : '';
      return (
        <Select
          {...ids}
          disabled={disabled}
          value={current}
          onChange={(event) => onCommit(event.target.value || null)}
        >
          <option value="">Padrão</option>
          {[...new Set([...field.options, ...(current ? [current] : [])])].map((option) => (
            <option key={option}>{option}</option>
          ))}
        </Select>
      );
    }
    case 'list': {
      const initial = toList(value, field.separator).join('\n');
      return (
        <textarea
          {...ids}
          rows={3}
          spellCheck={false}
          disabled={disabled}
          defaultValue={initial}
          onBlur={(event) => {
            if (event.target.value === initial) return;
            const items = event.target.value
              .split('\n')
              .map((line) => line.trim())
              .filter(Boolean);
            onCommit(items.length > 0 ? items : null);
          }}
          className={cn(inputClass, 'h-auto py-1.5 font-mono text-xs')}
        />
      );
    }
    default: {
      const initial = value === undefined || value === null ? '' : String(value);
      return (
        <input
          {...ids}
          type={field.type === 'number' ? 'number' : 'text'}
          disabled={disabled}
          defaultValue={initial}
          onBlur={(event) => {
            const next = event.target.value.trim();
            if (next === initial) return;
            onCommit(next === '' ? null : field.type === 'number' ? Number(next) : next);
          }}
          className={inputClass}
        />
      );
    }
  }
}

function toList(value: unknown, separator: RegExp): string[] {
  if (Array.isArray(value)) return value.map(String);
  if (typeof value !== 'string') return [];
  return value.split(separator).filter(Boolean);
}
